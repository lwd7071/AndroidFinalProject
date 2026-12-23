import { randomBytes, randomUUID } from 'node:crypto';
import { groupCallRevocation, liveKit } from './group-calls.js';
import { authenticatedUid, fail, isDocumentId, readJson, writeJson } from './http.js';

const MAX_MEMBERS = 50;
const revocationLeaseMs = 60_000;
const INVITE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const generateInviteCode = () => Array.from(randomBytes(8), b => INVITE_ALPHABET[b % INVITE_ALPHABET.length]).join('');
const nameOf = profile => typeof profile.get('displayName') === 'string'
  ? profile.get('displayName').trim() : '';

function requestBody(body) {
  if (!body || typeof body !== 'object') return null;
  if (body.action === 'join') {
    const code = typeof body.code === 'string' ? body.code.trim().toUpperCase() : '';
    return /^[A-Z2-9]{8}$/.test(code) ? { action: 'join', code } : null;
  }
  if (!isDocumentId(body.id) || !body.id.startsWith('group_') && body.action === 'create') return null;
  const { id, action } = body;
  if (action === 'get' || action === 'leave' || action === 'invite' || action === 'revokeInvite') return { id, action };
  if (action === 'remove' && isDocumentId(body.member)) return { id, action, member: body.member };
  if (action === 'promote' && isDocumentId(body.member)) return { id, action, member: body.member };
  const title = typeof body.title === 'string' ? body.title.trim() : '';
  const titleValid = title.length > 0 && title.length <= 100;
  if (action === 'rename') return titleValid ? { id, action, title } : null;
  if (action !== 'add' && action !== 'create') return null;
  if (!Array.isArray(body.members) || body.members.length < (action === 'create' ? 2 : 1)
      || body.members.length >= MAX_MEMBERS || !body.members.every(isDocumentId)
      || new Set(body.members).size !== body.members.length || action === 'create' && !titleValid) return null;
  return { id, action, title, members: body.members };
}

const errors = {
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST for group operations.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a valid group request payload.'],
  forbidden: [403, 'GROUP_FORBIDDEN', 'You do not have permission for this group action.'],
  blocked: [403, 'USER_BLOCKED', 'Cannot add a user when a block exists between you.'],
  privacyRestricted: [403, 'PRIVACY_RESTRICTED', 'This user only allows contacts to add them to groups.'],
  conflict: [409, 'GROUP_ID_CONFLICT', 'This group ID already exists.'],
  capacity: [409, 'GROUP_CAPACITY', 'Group member limit reached.'],
  needsAdmin: [409, 'GROUP_NEEDS_ADMIN', 'Assign another admin before leaving the group.'],
  rateLimited: [429, 'RATE_LIMITED', 'Too many group join attempts. Please try again later.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'Group service is temporarily unavailable.'],
};

async function changeGroup({ db, serverTimestamp }, uid, input, completed) {
  if (input.action === 'join') {
    const inviteRef = db.collection('groupInvites').doc(input.code);
    return db.runTransaction(async tx => {
      const inviteDoc = await tx.get(inviteRef);
      const groupId = inviteDoc.exists ? inviteDoc.get('conversationId') : null;
      if (!isDocumentId(groupId)) return { error: errors.forbidden };
      const room = db.collection('conversations').doc(groupId);
      const snapshot = await tx.get(room);
      const stored = snapshot.data();
      const participants = Array.isArray(stored?.participantIds) ? stored.participantIds : [];
      if (stored?.type !== 'GROUP' || stored?.inviteCode !== input.code) return { error: errors.forbidden };
      if (participants.includes(uid)) return { id: groupId };
      if (participants.length >= MAX_MEMBERS) return { error: errors.capacity };
      const self = await tx.get(db.collection('users').doc(uid));
      const selfName = nameOf(self);
      if (!selfName) return { error: errors.forbidden };
      const avatar = typeof self.get('avatarUrl') === 'string' ? self.get('avatarUrl') : '';
      tx.update(room, {
        participantIds: [...participants, uid],
        memberNames: { ...stored.memberNames, [uid]: selfName },
        ...(avatar ? { memberAvatars: { ...stored.memberAvatars, [uid]: avatar } } : {}),
      });
      return { id: groupId };
    });
  }
  const room = db.collection('conversations').doc(input.id);
  const call = db.collection('groupCalls').doc(input.id);
  return db.runTransaction(async tx => {
    const snapshot = await tx.get(room);
    const stored = snapshot.data();
    if (input.action === 'create') {
      if (stored) {
        const existingParticipants = Array.isArray(stored.participantIds) ? stored.participantIds : [];
        return stored.type === 'GROUP' && stored.createdBy === uid && existingParticipants.includes(uid)
          ? { id: input.id } : { error: errors.conflict };
      }
      if (input.members.includes(uid)) return { error: errors.forbidden };
      const peopleResult = await readPeople(db, tx, uid, input.members);
      if (peopleResult.error) return peopleResult;
      const people = peopleResult.profiles;
      const self = await tx.get(db.collection('users').doc(uid));
      if (!nameOf(self)) return { error: errors.forbidden };
      const [memberNames, memberAvatars] = memberFields([self, ...people]);
      tx.create(room, {
        id: input.id, type: 'GROUP', title: input.title, participantIds: [uid, ...input.members],
        adminIds: [uid], memberNames, memberAvatars, createdAt: serverTimestamp(), createdBy: uid,
      });
      return { id: input.id };
    }
    // Chuẩn hóa schema nhóm cũ có thể thiếu adminIds.
    const participants = Array.isArray(stored?.participantIds) ? stored.participantIds : [];
    const admins = Array.isArray(stored?.adminIds) ? stored.adminIds : [];
    if (stored?.type !== 'GROUP') return { error: errors.forbidden };
    if (!participants.includes(uid)) {
      if (input.action === 'leave') {
        return removeGroupMember(db, tx, room, call, stored, participants, admins, uid, completed, true);
      }
      return { error: errors.forbidden };
    }
    if (input.action === 'get') {
      const members = participants.map(id => ({
        id, name: stored.memberNames?.[id] ?? '', admin: admins.includes(id), self: id === uid,
      }));
      return { id: input.id, name: typeof stored.title === 'string' ? stored.title : '', members, admin: admins.includes(uid) };
    }
    if (input.action !== 'leave' && !admins.includes(uid)) return { error: errors.forbidden };
    if (input.action === 'invite' || input.action === 'revokeInvite') {
      const currentCode = typeof stored.inviteCode === 'string' && stored.inviteCode ? stored.inviteCode : null;
      if (input.action === 'invite' && currentCode) return { id: input.id, inviteCode: currentCode };
      const nextCode = generateInviteCode();
      if (currentCode) tx.delete(db.collection('groupInvites').doc(currentCode));
      tx.set(db.collection('groupInvites').doc(nextCode), { conversationId: input.id, createdAt: serverTimestamp() });
      tx.update(room, { inviteCode: nextCode });
      return { id: input.id, inviteCode: nextCode };
    }
    if (input.action === 'rename') {
      tx.update(room, { title: input.title });
    } else if (input.action === 'add') {
      const newIds = input.members.filter(id => !participants.includes(id));
      if (participants.length + newIds.length > MAX_MEMBERS) {
        return { error: errors.capacity };
      }
      const profilesResult = await readPeople(db, tx, uid, newIds);
      if (profilesResult.error) return profilesResult;
      const profiles = profilesResult.profiles;
      const [names, avatars] = memberFields(profiles);
      tx.update(room, {
        participantIds: [...participants, ...newIds],
        memberNames: { ...stored.memberNames, ...names },
        memberAvatars: { ...stored.memberAvatars, ...avatars },
      });
    } else if (input.action === 'promote') {
      if (!participants.includes(input.member)) return { error: errors.forbidden };
      if (!admins.includes(input.member)) tx.update(room, { adminIds: [...admins, input.member] });
    } else {
      const removed = input.action === 'leave' ? uid : input.member;
      if (input.action === 'remove' && removed === uid) return { error: errors.forbidden };
      return removeGroupMember(db, tx, room, call, stored, participants, admins, removed, completed);
    }
    return { id: input.id };
  });
}

async function removeGroupMember(db, tx, room, call, stored, participants, admins, uid, completed, selfRetry = false) {
  const id = room.id;
  const revocationRef = groupCallRevocation(call, uid);
  const pending = await tx.get(revocationRef);
  const isMember = participants.includes(uid);
  if (!isMember && !pending.exists) return selfRetry && !completed ? { error: errors.forbidden } : { id };

  const participantIds = participants.filter(person => person !== uid);
  const adminIds = admins.filter(person => person !== uid);
  if (isMember && participantIds.length && !adminIds.length) return { error: errors.needsAdmin };

  const activeCall = db.collection('activeCalls').doc(uid);
  if (completed) {
    if (pending.get('claimId') !== completed.claimId) return { error: errors.unavailable };
    const lock = await tx.get(activeCall);
    if (lock.get('callId') === pending.get('callId')) tx.delete(activeCall);
    tx.delete(revocationRef);
  } else {
    if (pending.get('attemptUntil')?.toMillis() > Date.now()) return { error: errors.unavailable };
    const [session, lock] = await Promise.all([tx.get(call), tx.get(activeCall)]);
    const trackedInRoom = session.get('participants')?.some(member => member.uid === uid);
    const sessionId = trackedInRoom ? session.get('id') : null;
    const trackedCallId = lock.get('conversationId') === id ? lock.get('callId') : sessionId;
    const callId = pending.get('callId') ?? trackedCallId;
    if (callId) {
      const claimId = randomUUID();
      tx.set(revocationRef, { callId, claimId, attemptUntil: new Date(Date.now() + revocationLeaseMs) });
      return { id, revocation: { ref: revocationRef, callId, claimId } };
    }
  }

  if (isMember) {
    const memberNames = { ...stored.memberNames };
    const memberAvatars = { ...stored.memberAvatars };
    delete memberNames[uid];
    delete memberAvatars[uid];
    tx.update(room, { participantIds, adminIds, memberNames, memberAvatars });
  }
  return { id };
}

async function readPeople(db, tx, uid, ids) {
  const users = db.collection('users');
  const contacts = users.doc(uid).collection('contacts');
  const blocked = users.doc(uid).collection('blocked');
  const blockedBy = users.doc(uid).collection('blockedBy');

  const [saved, iBlocked, otherBlocked, privacyDocs, reverseContacts, profiles] = await Promise.all([
    Promise.all(ids.map(id => tx.get(contacts.doc(id)))),
    Promise.all(ids.map(id => tx.get(blocked.doc(id)))),
    Promise.all(ids.map(id => tx.get(blockedBy.doc(id)))),
    Promise.all(ids.map(id => tx.get(users.doc(id).collection('settings').doc('privacy')))),
    Promise.all(ids.map(id => tx.get(users.doc(id).collection('contacts').doc(uid)))),
    Promise.all(ids.map(id => tx.get(users.doc(id)))),
  ]);

  if (saved.some(contact => !contact.exists)) return { error: errors.forbidden };
  if (iBlocked.some(doc => doc.exists) || otherBlocked.some(doc => doc.exists)) {
    return { error: errors.blocked };
  }
  for (let i = 0; i < ids.length; i++) {
    if (privacyDocs[i].exists && privacyDocs[i].get('groupInvitePolicy') === 'CONTACTS_ONLY'
        && !reverseContacts[i].exists) {
      return { error: errors.privacyRestricted };
    }
  }
  return profiles.every(nameOf) ? { profiles } : { error: errors.forbidden };
}

function memberFields(profiles) {
  const names = Object.fromEntries(profiles.map(profile => [profile.id, nameOf(profile)]));
  const avatars = Object.fromEntries(profiles.filter(profile => typeof profile.get('avatarUrl') === 'string')
    .map(profile => [profile.id, profile.get('avatarUrl')]));
  return [names, avatars];
}

export function createGroupsHandler(getFirebase, { rateLimiter = null, groupProvider = null } = {}) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, errors.method);
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return fail(response, errors.unauthorized);
      const input = requestBody(await readJson(request));
      if (!input) return fail(response, errors.invalid);
      if (input.action === 'join' && rateLimiter) {
        const limit = await rateLimiter(firebase, { uid, bucket: 'group_join', limit: 10, windowMs: 600_000 });
        if (!limit.allowed) {
          response.setHeader('Retry-After', String(limit.retryAfterSeconds));
          return fail(response, errors.rateLimited);
        }
      }
      let result = await changeGroup(firebase, uid, input);
      if (result.revocation) {
        const revocation = result.revocation;
        try {
          const provider = groupProvider ?? liveKit();
          if (!provider) return fail(response, errors.unavailable);
          await provider.disconnect(revocation.callId, revocation.ref.id);
          result = await changeGroup(firebase, uid, input, revocation);
        } finally {
          if (result.revocation || result.error) {
            await firebase.db.runTransaction(async tx => {
              const pending = await tx.get(revocation.ref);
              if (pending.get('claimId') === revocation.claimId) {
                tx.update(revocation.ref, { attemptUntil: new Date(0) });
              }
            });
          }
        }
      }
      if (result.error) return fail(response, result.error);
      return writeJson(response, 200, result);
    } catch {
      return fail(response, errors.unavailable);
    }
  };
}
