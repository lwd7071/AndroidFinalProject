const uuidV4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const optionalMedia = ['mediaUrl', 'fileName', 'fileSize', 'mimeType', 'durationMs', 'latitude', 'longitude'];
const fields = new Set(['clientId', 'conversationId', 'peerUserId', 'type', 'text', ...optionalMedia]);
const invalidTokenCodes = new Set([
  'auth/argument-error', 'auth/invalid-argument', 'auth/invalid-id-token', 'auth/id-token-expired',
  'auth/id-token-revoked', 'auth/user-disabled', 'auth/user-not-found',
]);
const errors = {
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a valid TEXT message payload.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  forbidden: [403, 'NOT_PARTICIPANT', 'You cannot send messages to this conversation.'],
  conflict: [409, 'CLIENT_ID_CONFLICT', 'This clientId already belongs to a different message.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'Message service is temporarily unavailable.'],
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST to send messages.'],
};

function isDocumentId(value) {
  return typeof value === 'string' && value.length > 0 && Buffer.byteLength(value) <= 1500
    && !value.includes('/') && !value.includes('\0') && value !== '.' && value !== '..'
    && !(value.startsWith('__') && value.endsWith('__'));
}

function textPayload(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)
      || Object.keys(body).some(key => !fields.has(key)) || body.type !== 'TEXT'
      || typeof body.clientId !== 'string' || !uuidV4.test(body.clientId)
      || !isDocumentId(body.conversationId) || typeof body.text !== 'string'
      || (body.peerUserId != null && (!isDocumentId(body.peerUserId) || body.peerUserId.length > 128))
      || optionalMedia.some(field => body[field] != null)) return null;

  const text = body.text.trim();
  if (!text || text.length > 4000) return null;
  return { clientId: body.clientId, conversationId: body.conversationId, peerUserId: body.peerUserId, text };
}

async function readPayload(request) {
  const contentType = request.headers['content-type'];
  if (typeof contentType !== 'string' || contentType.split(';')[0].trim().toLowerCase() !== 'application/json') {
    return null;
  }
  const limit = 32 * 1024;
  if (Number(request.headers['content-length']) > limit) return null;

  try {
    let body = request.body;
    if (body === undefined) {
      const chunks = [];
      let size = 0;
      for await (const chunk of request.iterator({ destroyOnReturn: false })) {
        size += chunk.length;
        if (size > limit) return null;
        chunks.push(chunk);
      }
      body = Buffer.concat(chunks);
    }
    if (Buffer.isBuffer(body) || typeof body === 'string') {
      if (Buffer.byteLength(body) > limit) return null;
      body = JSON.parse(body.toString());
    }
    return textPayload(body);
  } catch {
    return null;
  }
}

function writeJson(response, status, body) {
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
  response.end(JSON.stringify(body));
}

function fail(response, [status, code, message]) {
  writeJson(response, status, { code, message });
}

function profileName(snapshot) {
  const name = snapshot.get('displayName');
  return typeof name === 'string' && name.trim() ? name : null;
}

async function persist({ db, serverTimestamp }, senderId, payload) {
  const { conversationId, clientId, peerUserId, text } = payload;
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
      if (!currentRoom.exists || existing.get('senderId') !== senderId || existing.get('type') !== 'TEXT'
          || existing.get('text') !== text) return { error: errors.conflict };
      return { created: false, timestamp: existing.get('createdAt') };
    }

    const senderName = profileName(await tx.get(users.doc(senderId)));
    if (!senderName) return { error: errors.forbidden };

    const stamp = serverTimestamp();
    const preview = { lastMessageText: text, lastMessageType: 'TEXT', lastMessageSenderId: senderId, lastMessageAt: stamp };
    const peerName = peerUserId == null ? null : profileName(await tx.get(users.doc(peerUserId)));
    if (peerUserId != null && !peerName) return { error: errors.forbidden };

    if (currentRoom.exists) {
      tx.update(room, preview);
    } else {
      tx.create(room, { id: conversationId, type: 'DIRECT', participantIds, adminIds: [],
        memberNames: { [senderId]: senderName, [peerUserId]: peerName }, createdAt: stamp, ...preview });
    }
    tx.create(message, { clientId, conversationId, senderId, senderName, type: 'TEXT', text, createdAt: stamp });
    return { created: true, recipientIds: [...new Set(participantIds.filter(id => id !== senderId && isDocumentId(id)))] };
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
      let senderId;
      try {
        ({ uid: senderId } = await firebase.auth.verifyIdToken(bearer[1], true));
      } catch (error) {
        if (invalidTokenCodes.has(error?.code)) return fail(response, errors.unauthorized);
        throw error;
      }
      if (!isDocumentId(senderId)) return fail(response, errors.unauthorized);

      const payload = await readPayload(request);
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
