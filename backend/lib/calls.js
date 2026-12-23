import { createHmac, randomUUID } from 'node:crypto';
import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';
import { groupCall, isGroupCallAction } from './group-calls.js';

const lifetimeMs = 45_000;
const terminal = new Set(['DECLINED', 'ENDED', 'MISSED']);

function meteredDomain() {
  const domain = process.env.METERED_DOMAIN;
  return domain && /^[a-z0-9-]+\.metered\.live$/i.test(domain) ? domain : null;
}

async function meteredIce(firebase, fetcher = fetch) {
  const domain = meteredDomain();
  const secret = process.env.METERED_SECRET_KEY;
  const fixedApiKey = process.env.METERED_TURN_API_KEY;
  if (!domain || (!secret && !fixedApiKey)) return null;
  let apiKey = fixedApiKey;
  if (secret) {
  const ref = firebase.db.collection('system').doc('turnCredential');
  const now = Date.now();
  const snapshot = await ref.get();
  const stored = snapshot.exists ? snapshot.data() : {};
  let current = stored.current;
  let pending = stored.pending;
  if (pending && pending.readyAt.toMillis() <= now) {
    current = pending;
    pending = null;
    await ref.set({ current, pending: null });
  }
  if (!pending && (!current || current.expiresAt.toMillis() < now + 4 * 60 * 60_000)) {
    const endpoint = new URL(`https://${domain}/api/v1/turn/credential`);
    endpoint.searchParams.set('secretKey', secret);
    const created = await fetcher(endpoint, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ expiryInSeconds: 24 * 60 * 60, label: 'convo-calls' }),
    });
    if (!created.ok) throw new Error('METERED_CREATE_FAILED');
    const credential = await created.json();
    if (!credential.apiKey) throw new Error('METERED_INVALID_RESPONSE');
    pending = {
      apiKey: credential.apiKey,
      readyAt: new Date(now + 2 * 60_000),
      expiresAt: new Date(now + 24 * 60 * 60_000),
    };
    await ref.set({ current: current ?? null, pending });
  }
  if ((!current || current.expiresAt.toMillis() <= now) && !apiKey) {
    return { pending: true, retryAfterSeconds: Math.ceil((pending.readyAt.toMillis() - now) / 1000) };
  }
  if (current && current.expiresAt.toMillis() > now) apiKey = current.apiKey;
  }
  const endpoint = new URL(`https://${domain}/api/v1/turn/credentials`);
  endpoint.searchParams.set('apiKey', apiKey);
  const response = await fetcher(endpoint);
  if (!response.ok) throw new Error('METERED_ICE_FAILED');
  const iceServers = await response.json();
  if (!Array.isArray(iceServers) || !iceServers.some(item => item?.urls && item?.username && item?.credential)) {
    throw new Error('METERED_INVALID_ICE');
  }
  return { iceServers };
}

export function createCallsHandler(getFirebase, options = {}) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use POST for calls.' });
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const body = await readJson(request, 4096);
      if (!body || typeof body !== 'object' || Array.isArray(body)) {
        return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      }
      if (isGroupCallAction(body.action)) return await groupCall(firebase, uid, body, response, options);
      if (body.action === 'ice') {
        const metered = await meteredIce(firebase, options.fetcher);
        if (metered?.pending) return writeJson(response, 503, { code: 'TURN_WARMING_UP', retryAfterSeconds: metered.retryAfterSeconds });
        if (metered) return writeJson(response, 200, metered);
        const url = process.env.TURN_URL;
        const secret = process.env.TURN_SECRET;
        if (!url || !secret || !/^turns?:[^/]+/.test(url)) {
          return writeJson(response, 200, { urls: ['stun:stun.l.google.com:19302'] });
        }
        const username = `${Math.floor(Date.now() / 1000) + 3600}:${uid}`;
        const credential = createHmac('sha1', secret).update(username).digest('base64');
        return writeJson(response, 200, { urls: [url], username, credential });
      }
      if (body.action === 'start') {
        if (!isDocumentId(body.conversationId) || !isDocumentId(body.recipientUid)
            || body.recipientUid === uid || !['AUDIO', 'VIDEO'].includes(body.kind)) {
          return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
        }
        const id = randomUUID();
        const expiresAt = new Date(Date.now() + lifetimeMs);
        const result = await firebase.db.runTransaction(async tx => {
          const room = await tx.get(firebase.db.collection('conversations').doc(body.conversationId));
          if (room.exists) {
            if (room.get('type') !== 'DIRECT' || !Array.isArray(room.get('participantIds'))
                || room.get('participantIds').length !== 2
                || !room.get('participantIds').includes(uid)
                || !room.get('participantIds').includes(body.recipientUid)) return 'NOT_PARTICIPANT';
          } else if (body.conversationId !== `direct_${[uid, body.recipientUid].sort().join('_')}`) {
            return 'NOT_PARTICIPANT';
          }
          const [senderProfile, recipientProfile] = await Promise.all([
            tx.get(firebase.db.collection('users').doc(uid)),
            tx.get(firebase.db.collection('users').doc(body.recipientUid)),
          ]);
          if (!senderProfile.exists || !recipientProfile.exists) return 'PROFILE_REQUIRED';
          const [blockedByCaller, blockedByRecipient] = await Promise.all([
            tx.get(firebase.db.collection('users').doc(uid).collection('blocked').doc(body.recipientUid)),
            tx.get(firebase.db.collection('users').doc(body.recipientUid).collection('blocked').doc(uid)),
          ]);
          if (blockedByCaller.exists || blockedByRecipient.exists) return 'USER_BLOCKED';
          const caller = firebase.db.collection('activeCalls').doc(uid);
          const callee = firebase.db.collection('activeCalls').doc(body.recipientUid);
          const [callerLock, calleeLock] = await Promise.all([tx.get(caller), tx.get(callee)]);
          const now = Date.now();
          if ([callerLock, calleeLock].some(lock => lock.exists && lock.get('expiresAt').toMillis() > now)) return 'BUSY';
          tx.set(caller, { callId: id, expiresAt });
          tx.set(callee, { callId: id, expiresAt });
          tx.create(firebase.db.collection('calls').doc(id), {
            callerUid: uid, recipientUid: body.recipientUid, conversationId: body.conversationId,
            kind: body.kind, state: 'RINGING', createdAt: new Date(now), expiresAt,
          });
          return null;
        });
        if (result) return writeJson(response, result === 'BUSY' ? 409 : 403, { code: result });
        const devices = await firebase.db.collection('users').doc(body.recipientUid).collection('devices').get();
        const tokens = devices.docs.map(doc => doc.get('fcmToken')).filter(token => typeof token === 'string');
        if (tokens.length) {
          try {
            await firebase.messaging().sendEachForMulticast({ tokens, data: { type: 'CALL', callId: id, kind: body.kind },
              android: { priority: 'high' } });
          } catch (error) {
            (options.logger ?? console).warn('Call push failed', { callId: id, error: error?.code });
          }
        }
        return writeJson(response, 200, { callId: id, expiresAt: expiresAt.toISOString() });
      }
      if (['answer', 'decline', 'end', 'heartbeat'].includes(body.action) && isDocumentId(body.callId)) {
        const call = firebase.db.collection('calls').doc(body.callId);
        const result = await firebase.db.runTransaction(async tx => {
          const snapshot = await tx.get(call);
          if (!snapshot.exists || ![snapshot.get('callerUid'), snapshot.get('recipientUid')].includes(uid)) return 'NOT_FOUND';
          const state = snapshot.get('state');
          if (body.action === 'heartbeat') {
            if (state !== 'ACTIVE') return 'INVALID_STATE';
            const callerLock = firebase.db.collection('activeCalls').doc(snapshot.get('callerUid'));
            const recipientLock = firebase.db.collection('activeCalls').doc(snapshot.get('recipientUid'));
            const [a, b] = await Promise.all([tx.get(callerLock), tx.get(recipientLock)]);
            if (!a.exists || !b.exists || a.get('callId') !== body.callId
                || b.get('callId') !== body.callId) return 'INVALID_STATE';
            const until = new Date(Date.now() + 90_000);
            tx.set(callerLock, { callId: body.callId, expiresAt: until });
            tx.set(recipientLock, { callId: body.callId, expiresAt: until });
            return null;
          }
          if (terminal.has(state)) return null;
          if (body.action === 'answer' && (uid !== snapshot.get('recipientUid')
              || state !== 'RINGING' || snapshot.get('expiresAt').toMillis() <= Date.now())) return 'EXPIRED';
          if (body.action === 'answer') {
            const callerUid = snapshot.get('callerUid');
            const recipientUid = snapshot.get('recipientUid');
            const room = await tx.get(firebase.db.collection('conversations').doc(snapshot.get('conversationId')));
            if (room.exists && (room.get('type') !== 'DIRECT'
                || !room.get('participantIds')?.includes(callerUid)
                || !room.get('participantIds')?.includes(recipientUid))) return 'NOT_PARTICIPANT';
            if (!room.exists && snapshot.get('conversationId')
                !== `direct_${[callerUid, recipientUid].sort().join('_')}`) return 'NOT_PARTICIPANT';
            const [a, b] = await Promise.all([
              tx.get(firebase.db.collection('users').doc(callerUid).collection('blocked').doc(recipientUid)),
              tx.get(firebase.db.collection('users').doc(recipientUid).collection('blocked').doc(callerUid)),
            ]);
            if (a.exists || b.exists) return 'USER_BLOCKED';
          }
          if (body.action === 'decline' && (uid !== snapshot.get('recipientUid') || state !== 'RINGING')) return 'INVALID_STATE';
          const next = body.action === 'answer' ? 'ACTIVE' : body.action === 'decline' ? 'DECLINED' : 'ENDED';
          const first = firebase.db.collection('activeCalls').doc(snapshot.get('callerUid'));
          const second = firebase.db.collection('activeCalls').doc(snapshot.get('recipientUid'));
          const locks = next === 'ACTIVE' ? null : await Promise.all([tx.get(first), tx.get(second)]);
          tx.update(call, { state: next, updatedAt: new Date() });
          if (next === 'ACTIVE') {
            const activeUntil = new Date(Date.now() + 90_000);
            tx.set(first, { callId: body.callId, expiresAt: activeUntil });
            tx.set(second, { callId: body.callId, expiresAt: activeUntil });
          } else {
            const [a, b] = locks;
            if (a.get('callId') === body.callId) tx.delete(first);
            if (b.get('callId') === body.callId) tx.delete(second);
          }
          return null;
        });
        return writeJson(response, result ? 409 : 200, result ? { code: result } : { ok: true });
      }
      return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
    } catch (error) {
      (options.logger ?? console).error('Call request failed', { error: error?.code ?? error?.message });
      return writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
    }
  };
}
