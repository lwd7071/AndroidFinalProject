import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';

const MAX_MEMBERS = 50;
const nameOf = profile => typeof profile.get('displayName') === 'string'
  ? profile.get('displayName').trim() : '';

function requestBody(body) {
  if (!body || !isDocumentId(body.id) || !body.id.startsWith('group_') && body.action === 'create') return null;
  const { id, action } = body;
  if (action === 'get' || action === 'leave') return { id, action };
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

const forbidden = { status: 403, code: 'GROUP_FORBIDDEN' };

async function changeGroup({ db, serverTimestamp }, uid, input) {
  const room = db.collection('conversations').doc(input.id);
  return db.runTransaction(async tx => {
    const snapshot = await tx.get(room);
    const stored = snapshot.data();
    if (input.action === 'create') {
      if (stored) {
        return stored.type === 'GROUP' && stored.createdBy === uid && stored.participantIds.includes(uid)
          ? { id: input.id } : { status: 409, code: 'GROUP_ID_CONFLICT' };
      }
      if (input.members.includes(uid)) return forbidden;
      const people = await readPeople(db, tx, uid, input.members);
      if (!people) return forbidden;
      const self = await tx.get(db.collection('users').doc(uid));
      if (!nameOf(self)) return forbidden;
      const [memberNames, memberAvatars] = memberFields([self, ...people]);
      tx.create(room, {
        id: input.id, type: 'GROUP', title: input.title, participantIds: [uid, ...input.members],
        adminIds: [uid], memberNames, memberAvatars, createdAt: serverTimestamp(), createdBy: uid,
      });
      return { id: input.id };
    }
    if (stored?.type !== 'GROUP' || !stored.participantIds.includes(uid)) return forbidden;
    if (input.action === 'get') {
      const members = stored.participantIds.map(id => ({
        id, name: stored.memberNames?.[id] ?? '', admin: stored.adminIds.includes(id), self: id === uid,
      }));
      return { id: input.id, name: stored.title, members, admin: stored.adminIds.includes(uid) };
    }
    if (input.action !== 'leave' && !stored.adminIds.includes(uid)) return forbidden;
    if (input.action === 'rename') {
      tx.update(room, { title: input.title });
    } else if (input.action === 'add') {
      const newIds = input.members.filter(id => !stored.participantIds.includes(id));
      if (stored.participantIds.length + newIds.length > MAX_MEMBERS) {
        return { status: 409, code: 'GROUP_CAPACITY' };
      }
      const profiles = await readPeople(db, tx, uid, newIds);
      if (!profiles) return forbidden;
      const [names, avatars] = memberFields(profiles);
      tx.update(room, {
        participantIds: [...stored.participantIds, ...newIds],
        memberNames: { ...stored.memberNames, ...names },
        memberAvatars: { ...stored.memberAvatars, ...avatars },
      });
    } else if (input.action === 'promote') {
      if (!stored.participantIds.includes(input.member)) return forbidden;
      if (!stored.adminIds.includes(input.member)) tx.update(room, { adminIds: [...stored.adminIds, input.member] });
    } else {
      const removed = input.action === 'leave' ? uid : input.member;
      if (input.action === 'remove' && removed === uid) return forbidden;
      const participantIds = stored.participantIds.filter(id => id !== removed);
      const adminIds = stored.adminIds.filter(id => id !== removed);
      if (participantIds.length && !adminIds.length) return { status: 409, code: 'GROUP_NEEDS_ADMIN' };
      const memberNames = { ...stored.memberNames };
      const memberAvatars = { ...stored.memberAvatars };
      delete memberNames[removed];
      delete memberAvatars[removed];
      tx.update(room, { participantIds, adminIds, memberNames, memberAvatars });
    }
    return { id: input.id };
  });
}

async function readPeople(db, tx, uid, ids) {
  const users = db.collection('users');
  const contacts = users.doc(uid).collection('contacts');
  const saved = await Promise.all(ids.map(id => tx.get(contacts.doc(id))));
  if (saved.some(contact => !contact.exists)) return null;
  const profiles = await Promise.all(ids.map(id => tx.get(users.doc(id))));
  return profiles.every(nameOf) ? profiles : null;
}

function memberFields(profiles) {
  const names = Object.fromEntries(profiles.map(profile => [profile.id, nameOf(profile)]));
  const avatars = Object.fromEntries(profiles.filter(profile => typeof profile.get('avatarUrl') === 'string')
    .map(profile => [profile.id, profile.get('avatarUrl')]));
  return [names, avatars];
}

export function createGroupsHandler(getFirebase) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED' });
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const input = requestBody(await readJson(request));
      if (!input) return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      const result = await changeGroup(firebase, uid, input);
      return writeJson(response, result.status ?? 200, result);
    } catch {
      return writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
    }
  };
}
