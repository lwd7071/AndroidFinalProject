import { conversationPreference, mutedAt } from './conversation-preferences.js';
import { locationPayload, originalPayload } from './message-payload.js';
import { authenticatedUid, fail, isDocumentId, readJson, writeJson } from './http.js';
import { mediaAssetId, parseMedia, uuidV4 } from './chat-media.js';

import { cloudinaryDirectMedia, maxMediaBytes, mediaTarget } from './signed-media.js';
import { checkRateLimit, prepareRateLimit } from './rate-limit.js';

const optionalMedia = ['mediaUrl', 'fileName', 'fileSize', 'mimeType', 'durationMs', 'latitude', 'longitude'];
const fields = new Set(['clientId', 'conversationId', 'peerUserId', 'type', 'text', 'replyToId', 'forwardedFrom', 'poll', 'content', ...optionalMedia]);
const errors = {
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a valid message payload.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  forbidden: [403, 'NOT_PARTICIPANT', 'You cannot send messages to this conversation.'],
  blocked: [403, 'USER_BLOCKED', 'You cannot send messages because one of you has blocked the other.'],
  profileRequired: [403, 'PROFILE_REQUIRED', 'Complete your profile before sending messages.'],
  conflict: [409, 'CLIENT_ID_CONFLICT', 'This clientId already belongs to a different message.'],
  mediaThrottle: [429, 'ATTACHMENT_RATE_LIMITED', 'Please wait before sending another attachment.'],
  rateLimited: [429, 'RATE_LIMITED', 'Too many messages sent. Please wait before trying again.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'Message service is temporarily unavailable.'],
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST to send messages.'],
};

function messagePayload(body, allowMedia) {
  if (!body || typeof body !== 'object' || Array.isArray(body)
      || Object.keys(body).some(key => !fields.has(key))
      || typeof body.clientId !== 'string' || !uuidV4.test(body.clientId)
      || !isDocumentId(body.conversationId)
      || (body.peerUserId != null && (!isDocumentId(body.peerUserId) || body.peerUserId.length > 128))
      || (body.replyToId != null && (!isDocumentId(body.replyToId) || body.replyToId === body.clientId))) return null;

  let forwardedFrom = null;
  if (body.forwardedFrom != null) {
    if (typeof body.forwardedFrom !== 'string') return null;
    forwardedFrom = body.forwardedFrom.trim();
    if (!forwardedFrom || forwardedFrom.length > 80) return null;
  }

  const common = { clientId: body.clientId, conversationId: body.conversationId, peerUserId: body.peerUserId,
    type: body.type, replyToId: body.replyToId ?? null, forwardedFrom };
  if (body.type === 'TEXT') {
    if (body.content != null || body.poll != null || typeof body.text !== 'string' || optionalMedia.some(field => body[field] != null)) return null;
    const text = body.text.trim();
    if (!text || text.length > 4000) return null;
    const fpInput = forwardedFrom == null ? text : [text, forwardedFrom];
    return { ...common, text, fingerprint: originalPayload(fpInput, common.replyToId) };
  }
  if (body.type === 'POLL') {
    if (body.content != null || body.text != null || optionalMedia.some(field => body[field] != null)) return null;
    const raw = body.poll;
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
    const question = typeof raw.question === 'string' ? raw.question.trim() : '';
    if (!question || question.length > 200 || !Array.isArray(raw.options)) return null;
    const options = raw.options.map(item => (typeof item === 'string' ? item.trim() : '')).filter(Boolean);
    if (options.length < 2 || options.length > 5 || options.length !== raw.options.length
        || options.some(o => o.length > 80) || new Set(options).size !== options.length) return null;
    const poll = { question, options, votes: {} };
    return { ...common, text: question, poll,
      fingerprint: originalPayload(['POLL', question, options], common.replyToId) };
  }
  if (body.type === 'LOCATION') {
    const { latitude, longitude } = body;
    if (body.content != null || body.poll != null || body.text != null
        || optionalMedia.some(field => field !== 'latitude' && field !== 'longitude' && body[field] != null)
        || !Number.isFinite(latitude) || Math.abs(latitude) > 90
        || !Number.isFinite(longitude) || Math.abs(longitude) > 180) return null;
    return { ...common, latitude, longitude, text: '',
      fingerprint: locationPayload(latitude, longitude, forwardedFrom, common.replyToId) };
  }
  if (['AUDIO', 'VIDEO'].includes(body.type) && body.content == null) {
    const { fileName, fileSize } = body;
    if (body.text != null || body.content != null || body.poll != null
        || optionalMedia.some(field => !['fileName', 'fileSize'].includes(field) && body[field] != null)
        || !Number.isSafeInteger(fileSize) || fileSize <= 0 || fileSize > maxMediaBytes
        || typeof fileName !== 'string' || !fileName.trim() || fileName.length > 255
        || /[\x00-\x1f\x7f/\\]/u.test(fileName)) return null;
    return { ...common, text: fileName.trim(), inspectUpload: true, fileSize,
      fingerprint: originalPayload([body.type, fileName.trim(), fileSize, forwardedFrom], common.replyToId) };
  }
  if (!allowMedia || body.text != null || body.poll != null || optionalMedia.some(field => field !== 'fileName' && body[field] != null)) return null;
  const media = parseMedia(body);
  return media ? { ...common, text: media.fileName, media,
    fingerprint: originalPayload([body.type, media.fileName, media.digest, forwardedFrom], common.replyToId) } : null;
}

function profileName(snapshot) {
  const name = snapshot.get('displayName');
  return typeof name === 'string' && name.trim() ? name : null;
}

async function persist({ db, serverTimestamp }, senderId, payload, reserveUpload = false, rateGate = null, timing = null) {
  const { conversationId, clientId, peerUserId, type, text, replyToId, forwardedFrom, poll, media,
    latitude, longitude, fingerprint } = payload;
  const details = payload.details;
  const conversations = db.collection('conversations');
  const users = db.collection('users');
  const room = conversations.doc(conversationId);
  const message = room.collection('messages').doc(clientId);
  const request = room.collection('messageRequests').doc(clientId);

  async function store(tx, currentRoom, existing) {
    let participantIds;
    if (currentRoom.exists) {
      participantIds = currentRoom.get('participantIds');
      if (!Array.isArray(participantIds) || !participantIds.includes(senderId)) return { error: errors.forbidden };
      if (type === 'POLL' && currentRoom.get('type') !== 'GROUP') return { error: errors.invalid };
      if (peerUserId != null && (currentRoom.get('type') !== 'DIRECT' || !participantIds.includes(peerUserId))) {
        return { error: errors.invalid };
      }
    } else {
      if (type === 'POLL') return { error: errors.invalid };
      if (!peerUserId) return { error: errors.forbidden };
      const sortedPair = [senderId, peerUserId].sort();
      if (conversationId !== `direct_${sortedPair.join('_')}`) return { error: errors.invalid };
      participantIds = peerUserId === senderId ? [senderId] : sortedPair;
    }

    if (existing.exists) {
      if (!currentRoom.exists || existing.get('senderId') !== senderId || existing.get('type') !== type) {
        return { error: errors.conflict };
      }
      const original = await tx.get(request);
      const existingFwd = existing.get('forwardedFrom') ?? null;
      const originalFingerprint = original.exists ? original.get('fingerprint')
        : type === 'LOCATION'
          ? locationPayload(existing.get('latitude'), existing.get('longitude'), existingFwd, existing.get('replyToId'))
          : originalPayload(existingFwd == null ? existing.get('text') : [existing.get('text'), existingFwd], existing.get('replyToId'));
      if (originalFingerprint !== fingerprint) return { error: errors.conflict };
      return { created: false, timestamp: existing.get('createdAt') };
    }

    if (replyToId != null && !currentRoom.exists) return { error: errors.invalid };
    const isDirect = currentRoom.exists ? currentRoom.get('type') === 'DIRECT' : true;
    const otherUid = isDirect ? participantIds.find(id => id !== senderId) : null;
    const senderRef = users.doc(senderId);
    const peerRef = peerUserId == null ? null : users.doc(peerUserId);
    const replyRef = replyToId == null ? null : room.collection('messages').doc(replyToId);
    const blocked = otherUid ? senderRef.collection('blocked').doc(otherUid) : null;
    const blockedBy = otherUid ? senderRef.collection('blockedBy').doc(otherUid) : null;
    const inspectFirst = payload.inspectUpload && !details;
    const recipients = [...new Set(participantIds.filter(id => id !== senderId && isDocumentId(id)))];
    const preferences = reserveUpload || inspectFirst ? [] : recipients.map(uid => ({
      uid, ref: conversationPreference(db, uid, conversationId),
    }));
    const refs = [senderRef, peerRef, replyRef, blocked, blockedBy, inspectFirst ? null : request,
      ...preferences.map(({ ref }) => ref)].filter(Boolean);
    const uniqueRefs = [...new Map(refs.map(ref => [ref.path, ref])).values()];
    const readStarted = performance.now();
    const rows = await tx.getAll(...uniqueRefs);
    if (timing) timing.detailsMs += performance.now() - readStarted;
    const byPath = new Map(uniqueRefs.map((ref, index) => [ref.path, rows[index]]));
    const read = ref => byPath.get(ref.path);

    if (replyRef) {
      const target = read(replyRef);
      if (!target.exists || target.get('unsentAt') || target.get('type') === 'SYSTEM') return { error: errors.invalid };
    }
    const senderName = profileName(read(senderRef));
    if (!senderName) return { error: errors.profileRequired };
    if (otherUid && (read(blocked).exists || read(blockedBy).exists)) return { error: errors.blocked };
    const peerName = peerRef ? profileName(read(peerRef)) : null;
    if (peerRef && !peerName) return { error: errors.forbidden };
    if (inspectFirst) return { inspectUpload: true };

    const reservation = read(request);
    const stamp = serverTimestamp();
    const preview = { lastMessageText: text, lastMessageType: type, lastMessageSenderId: senderId, lastMessageAt: stamp, lastMessageId: clientId };
    if (media) {
      if (reservation.exists && (reservation.get('uid') !== senderId || reservation.get('fingerprint') !== fingerprint)) {
        return { error: errors.conflict };
      }
      if (reserveUpload) {
        const assetId = mediaAssetId(conversationId, clientId, senderId, fingerprint, media);
        if (!reservation.exists) {
          const throttle = users.doc(senderId).collection('serverLimits').doc('attachment');
          const now = Date.now();
          if ((await tx.get(throttle)).get('nextUploadMs') > now) return { error: errors.mediaThrottle };
          tx.set(throttle, { nextUploadMs: now + 3_000 });
          tx.create(request, { uid: senderId, fingerprint, assetId, format: media.format });
        } else if (reservation.get('assetId') !== assetId) {
          // Upgrade a pending reservation from the original raw .bin naming.
          tx.update(request, { assetId });
        }
        return { assetId };
      }
      if (!reservation.exists) return { error: errors.conflict };
    } else if (reservation.exists) return { error: errors.conflict };


    const now = Date.now();
    const notify = preferences.map(entry => ({ ...entry, row: read(entry.ref) }))
      .filter(({ row }) => !mutedAt(row, now));

    if (type === 'LOCATION' || payload.inspectUpload) {
      tx.create(request, { uid: senderId, fingerprint, ...(payload.asset ?? {}) });
    }
    if (currentRoom.exists) {
      tx.update(room, preview);
    } else {
      const memberNames = peerUserId === senderId
        ? { [senderId]: senderName }
        : { [senderId]: senderName, [peerUserId]: peerName };
      tx.create(room, { id: conversationId, type: 'DIRECT', participantIds, adminIds: [],
        memberNames, createdAt: stamp, ...preview });
    }
    tx.create(message, { clientId, conversationId, senderId, senderName, type, text, createdAt: stamp, version: 0, recipientIds: recipients,
      ...(media ? { fileName: media.fileName, fileSize: media.bytes.length,
        ...(media.mimeType ? { mimeType: media.mimeType } : {}) } : {}),
      ...(type === 'LOCATION' ? { latitude, longitude } : {}),
      ...details,
      ...(replyToId == null ? {} : { replyToId }),
      ...(forwardedFrom == null ? {} : { forwardedFrom }),
      ...(poll == null ? {} : { poll }) });
    for (const { ref, row } of notify) {
      if (row.get('archived') === true) tx.update(ref, { archived: false });
    }
    return { created: true, recipientIds: notify.map(entry => entry.uid) };
  }
  const transactionStarted = performance.now();
  let lastCallbackFinished = transactionStarted;
  const result = await db.runTransaction(async tx => {
    if (timing) timing.attempts++;
    const refs = rateGate ? [room, message, rateGate.ref] : [room, message];
    const readStarted = performance.now();
    const [currentRoom, existing, counter] = await tx.getAll(...refs);
    if (timing) timing.initialReadMs += performance.now() - readStarted;
    const quota = rateGate?.evaluate(counter);
    if (quota && !quota.result.allowed) return { rateLimit: quota.result };
    const result = await store(tx, currentRoom, existing);
    quota?.record(tx);
    lastCallbackFinished = performance.now();
    return result;
  });
  if (timing) {
    timing.transactionMs = performance.now() - transactionStarted;
    timing.commitMs = performance.now() - lastCallbackFinished;
  }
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

export function createMessageHandler(getFirebase, logger = console, getCloud = () => null, schedule = () => {},
  enforceRateLimit = false, getDirectCloud = cloudinaryDirectMedia) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, errors.method);
    }
    const authorization = request.headers.authorization;
    const bearer = typeof authorization === 'string' && /^Bearer ([^\s,]+)$/i.exec(authorization);
    if (!bearer) return fail(response, errors.unauthorized);

    try {
      const started = performance.now();
      const firebase = getFirebase();
      const authStarted = performance.now();
      const senderId = await authenticatedUid(request, firebase.auth);
      const authFinished = performance.now();
      if (!senderId) return fail(response, errors.unauthorized);

      const allowMedia = request.headers['x-convo-media'] === '1';
      const payload = messagePayload(await readJson(request, allowMedia ? 4_220_000 : undefined), allowMedia);
      const valid = payload && (payload.peerUserId !== senderId
        || payload.conversationId === `direct_${senderId}_${senderId}`);
      const quota = { uid: senderId, bucket: 'messages_send', limit: 30, windowMs: 60_000 };
      const rateGate = enforceRateLimit && valid && payload.type === 'TEXT' ? prepareRateLimit(firebase, quota) : null;
      const timing = rateGate && process.env.VERCEL ? {
        initMs: authStarted - started, authMs: authFinished - authStarted,
        payloadMs: performance.now() - authFinished, initialReadMs: 0, detailsMs: 0, attempts: 0,
      } : null;
      if (enforceRateLimit && !rateGate) {
        const limit = await checkRateLimit(firebase, quota);
        if (!limit.allowed) {
          response.setHeader('Retry-After', String(limit.retryAfterSeconds));
          return fail(response, errors.rateLimited);
        }
      }

      if (!valid) return fail(response, errors.invalid);

      let result;
      if (payload.media) {
        const cloud = getCloud();
        if (!cloud) return fail(response, errors.unavailable);
        result = await persist(firebase, senderId, payload, true);
        if (result.assetId) {
          await cloud.put(result.assetId, payload.media);
          result = await persist(firebase, senderId, payload);
        }
      } else result = await persist(firebase, senderId, payload, false, rateGate, timing);
      if (result.inspectUpload) {
        const cloud = getDirectCloud();
        if (!cloud) return fail(response, errors.unavailable);
        const target = mediaTarget(senderId, payload);
        const asset = await cloud.inspect(target);
        const durationMs = Math.round(asset?.duration * 1000);
        if (!asset || asset.bytes !== payload.fileSize || !Number.isSafeInteger(durationMs)
            || durationMs < (payload.type === 'AUDIO' ? 1000 : 1)) return fail(response, errors.invalid);
        result = await persist(firebase, senderId, { ...payload,
          asset: { assetId: target.id, format: asset.format },
          details: { fileName: payload.text, fileSize: asset.bytes, durationMs,
            mimeType: payload.type === 'AUDIO' ? 'audio/mp4' : 'video/mp4' } });
      }
      if (result.rateLimit) {
        response.setHeader('Retry-After', String(result.rateLimit.retryAfterSeconds));
        return fail(response, errors.rateLimited);
      }
      if (result.error) return fail(response, result.error);
      const data = { conversationId: payload.conversationId, clientId: payload.clientId };
      let timestamp = result.timestamp;
      if (result.created) {
        const receiptStarted = performance.now();
        const saved = await result.message.get();
        if (timing) timing.receiptMs = performance.now() - receiptStarted;
        timestamp = saved.get('createdAt');
        if (result.recipientIds.length) {
          // Đẩy FCM nền qua waitUntil trên Vercel, không chặn HTTP 200 sau khi Firestore đã commit.
          schedule(notifyRecipients(firebase, result.recipientIds, data, logger)
            .catch(() => logger.warn('Message push failed')));
        }
      }
      if (timing) {
        timing.totalMs = performance.now() - started;
        logger.info('Message send timing', Object.fromEntries(
          Object.entries(timing).map(([step, value]) => [step, Math.round(value)])));
      }
      writeJson(response, 200, { ...data, createdAtEpochMs: Math.floor(timestamp.toMillis()), created: result.created });
    } catch (error) {
      logger.error('Message API unavailable', { code: error?.code ?? 'internal' });
      fail(response, errors.unavailable);
    }
  };
}
