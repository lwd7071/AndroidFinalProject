import { randomUUID } from 'node:crypto';
import { AccessToken, RoomServiceClient } from 'livekit-server-sdk';
import { isDocumentId, writeJson } from './http.js';

const capacity = 8;
const leaseMs = 90_000;
const ringMs = 45_000;
const actions = new Set(['groupJoin', 'groupInvite', 'groupDecline', 'groupLeave', 'groupHeartbeat']);

export function isGroupCallAction(action) {
  return actions.has(action);
}

export function liveKit() {
  const { LIVEKIT_URL: url, LIVEKIT_API_KEY: key, LIVEKIT_API_SECRET: secret } = process.env;
  if (!url || !key || !secret || new URL(url).protocol !== 'wss:') return null;
  const rooms = new RoomServiceClient(url.replace(/^wss:/, 'https:'), key, secret, { requestTimeout: 15 });
  return {
    url,
    async admit(name, uid, displayName) {
      await rooms.createRoom({ name, maxParticipants: capacity, emptyTimeout: 60, departureTimeout: 20 });
      const token = new AccessToken(key, secret, { identity: uid, name: displayName, ttl: '60s' });
      token.addGrant({ roomJoin: true, room: name, canPublish: true, canSubscribe: true, canPublishData: false });
      return token.toJwt();
    },
    async disconnect(name, uid) {
      // Include tokens issued in the same second as removal.
      const revokeTokenTs = BigInt(Math.floor(Date.now() / 1000) + 1);
      try {
        await rooms.removeParticipant(name, uid, { revokeTokenTs });
      } catch (error) {
        if (error?.code !== 'not_found') throw error;
      }
    },
  };
}

async function invite(firebase, members, conversationId, callId) {
  const devices = await Promise.all(members.map(uid =>
    firebase.db.collection('users').doc(uid).collection('devices').get()));
  const tokens = [...new Set(devices.flatMap(device => device.docs.map(doc => doc.get('fcmToken')))
    .filter(token => typeof token === 'string' && token.length))];
  for (let offset = 0; offset < tokens.length; offset += 500) {
    await firebase.messaging().sendEachForMulticast({ tokens: tokens.slice(offset, offset + 500),
      data: { type: 'GROUP_CALL', conversationId, callId }, android: { priority: 'high', ttl: ringMs } });
  }
}

export function groupCallRevocation(session, uid) {
  return session.collection('revocations').doc(uid);
}

export async function groupCall(firebase, uid, body, response, options) {
  const { action, conversationId, callId } = body;
  if (!isDocumentId(conversationId) || (callId !== undefined && !isDocumentId(callId))
      || (action !== 'groupJoin' && !callId)) {
    return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
  }
  const provider = action === 'groupJoin' ? (options.groupProvider ?? liveKit()) : null;
  if (action === 'groupJoin' && !provider) return writeJson(response, 503, { code: 'GROUP_CALL_UNAVAILABLE' });
  const conversation = firebase.db.collection('conversations').doc(conversationId);
  const session = firebase.db.collection('groupCalls').doc(conversationId);
  const lock = firebase.db.collection('activeCalls').doc(uid);
  const revocation = groupCallRevocation(session, uid);
  const result = await firebase.db.runTransaction(async tx => {
    const [group, current, busy] = await Promise.all([tx.get(conversation), tx.get(session), tx.get(lock)]);
    const members = group.get('participantIds');
    const isMember = group.get('type') === 'GROUP' && Array.isArray(members) && members.includes(uid);
    const now = Date.now();
    const stored = current.data();
    const active = (stored?.participants ?? []).filter(member => member.until.toMillis() > now && members?.includes(member.uid));
    const existing = active.length > 0;
    const mine = active.find(member => member.uid === uid);
    const ownsLock = stored && busy.get('callId') === stored.id;
    if (action === 'groupLeave') {
      if (stored?.id !== callId || !ownsLock) return {};
      const remaining = active.filter(member => member.uid !== uid);
      if (remaining.length) tx.update(session, { participants: remaining });
      else tx.delete(session);
      tx.delete(lock);
      return {};
    }
    if (!isMember) return { error: 'NOT_PARTICIPANT' };
    if (action === 'groupJoin' && (await tx.get(revocation)).exists) return { error: 'REVOCATION_PENDING' };
    if (callId && (!existing || stored.id !== callId)) return { error: 'EXPIRED' };
    if (action === 'groupInvite' || action === 'groupDecline') {
      const until = stored.ringUntil.toMillis();
      if (uid === stored.callerUid || mine || now >= until || stored.declined.includes(uid)) return { error: 'EXPIRED' };
      if (action === 'groupDecline') tx.update(session, { declined: [...stored.declined, uid] });
      return { title: group.get('title') ?? '', remainingMs: until - now };
    }
    if (action === 'groupHeartbeat' && (!mine || !ownsLock)) return { error: 'EXPIRED' };
    if (busy.exists && busy.get('expiresAt').toMillis() > now && !(existing && ownsLock)) return { error: 'BUSY' };
    if (!mine && active.length >= capacity) return { error: 'GROUP_CALL_FULL' };
    const id = existing ? stored.id : randomUUID();
    const until = new Date(now + leaseMs);
    const participants = [...active.filter(member => member.uid !== uid), { uid, until }];
    if (existing) tx.update(session, { participants });
    else tx.set(session, { id, callerUid: uid, ringUntil: new Date(now + ringMs), declined: [], participants });
    tx.set(lock, { callId: id, conversationId, expiresAt: until });
    return { id, created: !existing, reservedUntil: mine ? null : until.getTime(), title: group.get('title') ?? '',
      displayName: group.get('memberNames')?.[uid] ?? '' };
  });
  if (result.error) return writeJson(response, result.error === 'NOT_PARTICIPANT' ? 403 : 409, { code: result.error });
  if (action === 'groupInvite') return writeJson(response, 200, { title: result.title, remainingMs: result.remainingMs });
  if (action !== 'groupJoin') return writeJson(response, 200, { ok: true });
  let token;
  try {
    token = await provider.admit(result.id, uid, result.displayName);
  } catch (error) {
    if (result.reservedUntil) await firebase.db.runTransaction(async tx => {
      const [current, busy] = await Promise.all([tx.get(session), tx.get(lock)]);
      if (current.get('id') !== result.id || busy.get('callId') !== result.id
          || busy.get('expiresAt').toMillis() !== result.reservedUntil) return;
      const remaining = current.get('participants').filter(member => member.uid !== uid);
      if (remaining.length) tx.update(session, { participants: remaining });
      else tx.delete(session);
      tx.delete(lock);
    });
    throw error;
  }
  // The provider call runs outside the transaction. Recheck the reservation
  // and membership before returning any token minted during that interval.
  const access = await firebase.db.runTransaction(async tx => {
    const [group, current, busy, pending] = await Promise.all([
      tx.get(conversation), tx.get(session), tx.get(lock), tx.get(revocation),
    ]);
    const members = group.get('participantIds') ?? [];
    if (!members.includes(uid)) return { error: 'NOT_PARTICIPANT' };
    if (pending.exists) return { error: 'REVOCATION_PENDING' };
    if (current.get('id') !== result.id || busy.get('callId') !== result.id
        || !current.get('participants')?.some(member => member.uid === uid && member.until.toMillis() > Date.now())) {
      return { error: 'EXPIRED' };
    }
    return { invitees: members.filter(member => member !== uid) };
  });
  if (access.error) return writeJson(response, access.error === 'NOT_PARTICIPANT' ? 403 : 409, { code: access.error });
  if (result.created) {
    try { await invite(firebase, access.invitees, conversationId, result.id); }
    catch (error) { (options.logger ?? console).warn('Group call push failed', { callId: result.id, error: error?.code }); }
  }
  return writeJson(response, 200, { callId: result.id, title: result.title, url: provider.url, token });
}
