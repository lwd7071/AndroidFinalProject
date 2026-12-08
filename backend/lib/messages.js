import { conversationPreference, mutedAt } from './conversation-preferences.js';
import { originalPayload } from './message-payload.js';
import { authenticatedUid, fail, isDocumentId, readJson, writeJson } from './http.js';

const uuidV4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const optionalMedia = ['mediaUrl', 'fileName', 'fileSize', 'mimeType', 'durationMs', 'latitude', 'longitude'];
const fields = new Set(['clientId', 'conversationId', 'peerUserId', 'type', 'text', 'replyToId', ...optionalMedia]);
const errors = {
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a valid TEXT message payload.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  forbidden: [403, 'NOT_PARTICIPANT', 'You cannot send messages to this conversation.'],
  conflict: [409, 'CLIENT_ID_CONFLICT', 'This clientId already belongs to a different message.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'Message service is temporarily unavailable.'],
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST to send messages.'],
};

function textPayload(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)
      || Object.keys(body).some(key => !fields.has(key)) || body.type !== 'TEXT'
      || typeof body.clientId !== 'string' || !uuidV4.test(body.clientId)
      || !isDocumentId(body.conversationId) || typeof body.text !== 'string'
      || (body.peerUserId != null && (!isDocumentId(body.peerUserId) || body.peerUserId.length > 128))
      || (body.replyToId != null && (!isDocumentId(body.replyToId) || body.replyToId === body.clientId))
      || optionalMedia.some(field => body[field] != null)) return null;

  const text = body.text.trim();
  if (!text || text.length > 4000) return null;
  return { clientId: body.clientId, conversationId: body.conversationId, peerUserId: body.peerUserId, text, replyToId: body.replyToId ?? null };
}

function profileName(snapshot) {
  const name = snapshot.get('displayName');
  return typeof name === 'string' && name.trim() ? name : null;
}

async function persist({ db, serverTimestamp }, senderId, payload) {
  const { conversationId, clientId, peerUserId, text, replyToId } = payload;
  const conversations = db.collection('conversations');
  const users = db.collection('users');
  const room = conversations.doc(conversationId);
  const message = room.collection('messages').doc(clientId);

  const result = await db.runTransaction(async tx => {
    const currentRoom = await tx.get(room);
    let participantIds;
    if (currentRoom.exists) {
      participantIds = currentRoom.get('participantIds');
      if (!Array.isArray(participantIds) || !participantIds.includes(senderId)) return { error: errors.forbidden };
      if (peerUserId != null && (currentRoom.get('type') !== 'DIRECT' || !participantIds.includes(peerUserId))) {
        return { error: errors.invalid };
      }
    } else {
      if (!peerUserId) return { error: errors.forbidden };
      participantIds = [senderId, peerUserId].sort();
      if (conversationId !== `direct_${participantIds.join('_')}`) return { error: errors.invalid };
    }

    const existing = await tx.get(message);
    if (existing.exists) {
      if (!currentRoom.exists || existing.get('senderId') !== senderId || existing.get('type') !== 'TEXT') {
        return { error: errors.conflict };
      }
      const original = await tx.get(room.collection('messageRequests').doc(clientId));
      const fingerprint = original.exists ? original.get('fingerprint')
        : originalPayload(existing.get('text'), existing.get('replyToId'));
      if (fingerprint !== originalPayload(text, replyToId)) return { error: errors.conflict };
      return { created: false, timestamp: existing.get('createdAt') };
    }

    if (replyToId != null) {
      if (!currentRoom.exists) return { error: errors.invalid };
      const target = await tx.get(room.collection('messages').doc(replyToId));
      if (!target.exists || target.get('unsentAt') || target.get('type') === 'SYSTEM') return { error: errors.invalid };
    }
    const senderName = profileName(await tx.get(users.doc(senderId)));
    if (!senderName) return { error: errors.forbidden };

    const stamp = serverTimestamp();
    const preview = { lastMessageText: text, lastMessageType: 'TEXT', lastMessageSenderId: senderId, lastMessageAt: stamp, lastMessageId: clientId };
    const peerName = peerUserId == null ? null : profileName(await tx.get(users.doc(peerUserId)));
    if (peerUserId != null && !peerName) return { error: errors.forbidden };

    const now = Date.now();
    const recipients = [...new Set(participantIds.filter(id => id !== senderId && isDocumentId(id)))];
    const preferences = await Promise.all(recipients.map(async uid => {
      const ref = conversationPreference(db, uid, conversationId);
      return { uid, ref, row: await tx.get(ref) };
    }));
    const notify = preferences.filter(({ row }) => !mutedAt(row, now));

    if (currentRoom.exists) {
      tx.update(room, preview);
    } else {
      tx.create(room, { id: conversationId, type: 'DIRECT', participantIds, adminIds: [],
        memberNames: { [senderId]: senderName, [peerUserId]: peerName }, createdAt: stamp, ...preview });
    }
    tx.create(message, { clientId, conversationId, senderId, senderName, type: 'TEXT', text, createdAt: stamp, version: 0, recipientIds: recipients,
      ...(replyToId == null ? {} : { replyToId }) });
    for (const { ref, row } of notify) {
      if (row.get('archived') === true) tx.update(ref, { archived: false });
    }
    return { created: true, recipientIds: notify.map(entry => entry.uid) };
  });
  return { ...result, message };
}

const staleTokenCodes = new Set([
  'messaging/registration-token-not-registered', 'messaging/invalid-registration-token',
]);

async function deleteStaleDevice(db, ref, token) {
  await db.runTransaction(async transaction => {
    const current = await transaction.get(ref);
    // The app may have registered a replacement token while the push was in flight.
    if (current.exists && current.get('fcmToken') === token) transaction.delete(ref);
  });
}

async function notifyRecipients({ db, messaging }, recipientIds, data, logger) {
  let failed = 0;
  const users = db.collection('users');
  const deviceLists = await Promise.allSettled(recipientIds.map(id => users.doc(id).collection('devices').get()));
  const devicesByToken = new Map();
  for (const list of deviceLists) {
    if (list.status === 'rejected') {
      failed++;
      continue;
    }
    for (const device of list.value.docs) {
      const token = device.get('fcmToken');
      if (typeof token !== 'string' || !token.trim()) continue;
      const key = token.trim();
      const devices = devicesByToken.get(key) ?? [];
      devices.push({ ref: device.ref, token });
      devicesByToken.set(key, devices);
    }
  }

  const uniqueTokens = [...devicesByToken.keys()];
  for (let i = 0; i < uniqueTokens.length; i += 500) {
    const batch = uniqueTokens.slice(i, i + 500);
    try {
      const result = await messaging().sendEachForMulticast({ tokens: batch, data, android: { priority: 'high' } });
      failed += result.failureCount;
      const stale = batch.flatMap((token, index) => staleTokenCodes.has(result.responses[index]?.error?.code)
        ? devicesByToken.get(token) : []);
      const cleanup = await Promise.allSettled(stale.map(({ ref, token }) => deleteStaleDevice(db, ref, token)));
      const cleanupFailures = cleanup.filter(entry => entry.status === 'rejected').length;
      if (cleanupFailures) logger.warn('FCM device cleanup failed', { failed: cleanupFailures });
    } catch {
      failed += batch.length;
    }
  }
  if (failed) logger.warn('Message push partially or fully failed', { failed });
}

export function createMessageHandler(getFirebase, logger = console) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, errors.method);
    }
    const authorization = request.headers.authorization;
    const bearer = typeof authorization === 'string' && /^Bearer ([^\s,]+)$/i.exec(authorization);
    if (!bearer) return fail(response, errors.unauthorized);

    try {
      const firebase = getFirebase();
      const senderId = await authenticatedUid(request, firebase.auth);
      if (!senderId) return fail(response, errors.unauthorized);

      const payload = textPayload(await readJson(request));
      if (!payload || payload.peerUserId === senderId) return fail(response, errors.invalid);

      const result = await persist(firebase, senderId, payload);
      if (result.error) return fail(response, result.error);
      const data = { conversationId: payload.conversationId, clientId: payload.clientId };
      let timestamp = result.timestamp;
      if (result.created) {
        const [saved] = await Promise.all([
          result.message.get(),
          notifyRecipients(firebase, result.recipientIds, data, logger).catch(() => logger.warn('Message push failed')),
        ]);
        timestamp = saved.get('createdAt');
      }
      writeJson(response, 200, { ...data, createdAtEpochMs: Math.floor(timestamp.toMillis()), created: result.created });
    } catch (error) {
      logger.error('Message API unavailable', { code: error?.code ?? 'internal' });
      fail(response, errors.unavailable);
    }
  };
}
