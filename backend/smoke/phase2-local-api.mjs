import { createServer } from 'node:http';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { createProfileAvatarHandler } from '../lib/profile-avatar.js';
import { collection, doc, getDoc, getDocs, updateDoc, runTransaction, Timestamp } from 'firebase/firestore';
import { randomBytes } from 'node:crypto';

const projectId = 'demo-android-final-project';
const fixtureEmails = new Set(['phase2-sync@example.test', 'phase2-peer@example.test', 'phase2-extra@example.test']);
const fixtureRoom = 'phase2-fixture-room';
const emulator = await initializeTestEnvironment({ projectId, firestore: { host: '127.0.0.1', port: 8080 } });

async function authenticatedUser(request, allowAnyEmulatorUser = false) {
  const bearer = request.headers.authorization;
  if (!bearer?.startsWith('Bearer ')) return null;
  const response = await fetch('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:lookup?key=demo-emulator-only', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ idToken: bearer.slice(7) }),
    signal: AbortSignal.timeout(5000),
  });
  if (!response.ok) return null;
  const account = (await response.json()).users?.[0];
  return account && (allowAnyEmulatorUser || fixtureEmails.has(account.email)) ? account.localId : null;
}

async function searchUsers(uid, payload) {
  const key = typeof payload?.query === 'string' ? payload.query.trim().toLowerCase() : '';
  if (!key || key.length > 60) return { status: 400, body: { code: 'INVALID_PAYLOAD' } };
  let users = [];
  await emulator.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const snapshots = await getDocs(collection(db, 'users'));
    const matches = snapshots.docs.filter(user => user.id !== uid
      && typeof user.get('displayNameLower') === 'string'
      && user.get('displayNameLower').startsWith(key)).slice(0, 30);
    for (const user of matches) {
      const [blocked, blockedBy, privacy] = await Promise.all([
        getDoc(doc(db, 'users', uid, 'blocked', user.id)),
        getDoc(doc(db, 'users', uid, 'blockedBy', user.id)),
        getDoc(doc(db, 'users', user.id, 'settings', 'privacy')),
      ]);
      if (blocked.exists() || blockedBy.exists() || privacy.get('discoverableByName') === false) continue;
      const displayName = user.get('displayName');
      if (typeof displayName !== 'string' || !displayName) continue;
      users.push({ uid: user.id, displayName,
        avatarUrl: typeof user.get('avatarUrl') === 'string' ? user.get('avatarUrl') : null });
      if (users.length === 20) break;
    }
  });
  return { status: 200, body: { users } };
}

async function readBody(request) {
  request.setEncoding('utf8');
  let body = '';
  for await (const chunk of request) {
    body += chunk;
    if (body.length > 8192) throw new Error('Fixture request too large');
  }
  return JSON.parse(body);
}

function valid(payload) {
  return payload != null && typeof payload.conversationId === 'string' && /^[A-Za-z0-9_-]+$/.test(payload.conversationId)
      && typeof payload.clientId === 'string' && /^[A-Za-z0-9_-]+$/.test(payload.clientId)
      && payload.type === 'TEXT' && typeof payload.text === 'string'
      && payload.text.length > 0 && payload.text.length <= 4000;
}

async function persist(uid, payload, incoming) {
  let result;
  await emulator.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const parent = doc(db, 'conversations', payload.conversationId);
    const message = doc(parent, 'messages', payload.clientId);
    result = await runTransaction(db, async tx => {
      const room = await tx.get(parent);
      const sender = incoming ? 'phase2-fixture-peer' : uid;
      let participants = room.get('participantIds');
      let peerName;
      if (!room.exists()) {
        const peer = payload.peerUserId;
        if (incoming || typeof peer !== 'string' || !/^[A-Za-z0-9_-]+$/.test(peer) || uid === peer
            || payload.conversationId !== 'direct_' + [uid, peer].sort().join('_')) return { status: 403 };
        const peerProfile = await tx.get(doc(db, 'users', peer));
        if (!peerProfile.exists()) return { status: 403 };
        participants = [uid, peer];
        peerName = peerProfile.get('displayName');
      }
      if (!participants.includes(uid) || !participants.includes(sender)) return { status: 403 };
      const existing = await tx.get(message);
      if (existing.exists()) {
        const same = existing.get('senderId') === sender && existing.get('text') === payload.text;
        return same ? receipt(payload, existing.get('createdAt'), false) : { status: 409 };
      }
      const profile = incoming ? null : await tx.get(doc(db, 'users', sender));
      const name = profile?.get('displayName') ?? 'Peer';
      const now = Timestamp.now();
      const preview = {
        lastMessageText: payload.text, lastMessageType: 'TEXT', lastMessageSenderId: sender, lastMessageAt: now,
      };
      if (room.exists()) tx.update(parent, preview);
      else tx.set(parent, { id: payload.conversationId, type: 'DIRECT', participantIds: participants,
        adminIds: [], memberNames: { [uid]: name, [payload.peerUserId]: peerName }, createdAt: now, ...preview });
      tx.set(message, { clientId: payload.clientId, conversationId: payload.conversationId,
        senderId: sender, senderName: name, type: 'TEXT', text: payload.text, createdAt: now });
      return receipt(payload, now, true);
    });
  });
  return result;
}

function receipt(payload, timestamp, created) {
  return { status: 200, body: { clientId: payload.clientId, conversationId: payload.conversationId,
    createdAtEpochMs: Math.floor(timestamp.toMillis()), created } };
}

const documentId = value => typeof value === 'string' && /^[A-Za-z0-9_-]+$/.test(value);
const denied = () => ({ status: 403, body: { code: 'GROUP_FORBIDDEN' } });
const invalid = () => ({ status: 400, body: { code: 'INVALID_PAYLOAD' } });

async function groupAction(uid, payload) {
  if (!payload || typeof payload !== 'object') return invalid();
  const { action, id, member } = payload;
  if (action !== 'join' && !documentId(id)) return invalid();
  const members = payload.members;
  if (['create', 'add'].includes(action) && (!Array.isArray(members)
      || members.length < (action === 'create' ? 2 : 1)
      || !members.every(documentId) || new Set(members).size !== members.length)) return invalid();
  if (['create', 'rename'].includes(action) && (typeof payload.title !== 'string'
      || !payload.title.trim() || payload.title.length > 100)) return invalid();
  if (['remove', 'promote'].includes(action) && !documentId(member)) return invalid();
  if (action === 'join' && !/^[A-Z2-9]{8}$/.test(payload.code ?? '')) return invalid();
  if (!['create', 'get', 'rename', 'add', 'remove', 'promote', 'leave', 'invite', 'revokeInvite', 'join'].includes(action)) return invalid();
  let result;
  await emulator.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const roomRef = doc(db, 'conversations', id ?? '_join');
    result = await runTransaction(db, async tx => {
      if (action === 'join') {
        const invite = await tx.get(doc(db, 'groupInvites', payload.code));
        if (!invite.exists()) return denied();
        const targetId = invite.get('conversationId');
        if (!documentId(targetId)) return denied();
        const target = doc(db, 'conversations', targetId);
        const room = await tx.get(target);
        if (!room.exists() || room.get('inviteCode') !== payload.code) return denied();
        const profile = await tx.get(doc(db, 'users', uid));
        if (!profile.exists()) return denied();
        const ids = room.get('participantIds') ?? [];
        if (!ids.includes(uid)) tx.update(target, { participantIds: [...ids, uid],
          memberNames: { ...room.get('memberNames'), [uid]: profile.get('displayName') } });
        return { status: 200, body: { id: targetId } };
      }
      const room = await tx.get(roomRef);
      if (action === 'create') {
        if (!id.startsWith('group_') || members.includes(uid)) return invalid();
        if (room.exists()) return room.get('createdBy') === uid
          ? { status: 200, body: { id } } : { status: 409, body: { code: 'GROUP_ID_CONFLICT' } };
        const profiles = await Promise.all([uid, ...members].map(person => tx.get(doc(db, 'users', person))));
        const contacts = await Promise.all(members.map(person => tx.get(doc(db, 'users', uid, 'contacts', person))));
        if (profiles.some(profile => !profile.exists()) || contacts.some(contact => !contact.exists())) return denied();
        tx.set(roomRef, { id, type: 'GROUP', title: payload.title.trim(), participantIds: [uid, ...members],
          adminIds: [uid], memberNames: Object.fromEntries(profiles.map(profile => [profile.id, profile.get('displayName')])),
          memberAvatars: {}, createdAt: Timestamp.now(), createdBy: uid });
        return { status: 200, body: { id } };
      }
      if (!room.exists() || room.get('type') !== 'GROUP') return denied();
      const stored = room.data();
      const ids = stored.participantIds ?? [];
      const admins = stored.adminIds ?? [];
      if (!ids.includes(uid)) return denied();
      if (action === 'get') return { status: 200, body: { id, name: stored.title ?? '', admin: admins.includes(uid),
        members: ids.map(person => ({ id: person, name: stored.memberNames?.[person] ?? '',
          admin: admins.includes(person), self: person === uid })) } };
      if (action !== 'leave' && !admins.includes(uid)) return denied();
      if (action === 'rename') tx.update(roomRef, { title: payload.title.trim() });
      else if (action === 'add') {
        const added = members.filter(person => !ids.includes(person));
        const profiles = await Promise.all(added.map(person => tx.get(doc(db, 'users', person))));
        const contacts = await Promise.all(added.map(person => tx.get(doc(db, 'users', uid, 'contacts', person))));
        if (profiles.some(profile => !profile.exists()) || contacts.some(contact => !contact.exists())) return denied();
        tx.update(roomRef, { participantIds: [...ids, ...added], memberNames: {
          ...stored.memberNames, ...Object.fromEntries(profiles.map(profile => [profile.id, profile.get('displayName')])) } });
      } else if (action === 'promote') {
        if (!ids.includes(member)) return denied();
        tx.update(roomRef, { adminIds: [...new Set([...admins, member])] });
      } else if (action === 'remove' || action === 'leave') {
        const removed = action === 'leave' ? uid : member;
        if (!ids.includes(removed) || action === 'remove' && removed === uid) return denied();
        const remaining = ids.filter(person => person !== removed);
        const nextAdmins = admins.filter(person => person !== removed);
        if (remaining.length && !nextAdmins.length) return { status: 409, body: { code: 'GROUP_NEEDS_ADMIN' } };
        const names = { ...stored.memberNames }; delete names[removed];
        tx.update(roomRef, { participantIds: remaining, adminIds: nextAdmins, memberNames: names });
      } else if (action === 'invite' || action === 'revokeInvite') {
        const code = action === 'invite' && stored.inviteCode || Array.from(randomBytes(8),
          byte => 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'[byte % 32]).join('');
        if (stored.inviteCode && code !== stored.inviteCode) tx.delete(doc(db, 'groupInvites', stored.inviteCode));
        tx.set(doc(db, 'groupInvites', code), { conversationId: id, createdAt: Timestamp.now() });
        tx.update(roomRef, { inviteCode: code });
        return { status: 200, body: { id, inviteCode: code } };
      }
      return { status: 200, body: { id } };
    });
  });
  return result;
}

const avatars = new Map();
const avatarHandler = createProfileAvatarHandler(() => ({
  auth: { async verifyIdToken(token) {
    const uid = await authenticatedUser({ headers: { authorization: `Bearer ${token}` } });
    if (!uid) throw Object.assign(new Error('Invalid fixture session'), { code: 'auth/invalid-id-token' });
    return { uid };
  } },
  db: { collection: name => ({ doc: uid => ({
    async get() {
      let exists;
      await emulator.withSecurityRulesDisabled(async context => { exists = (await getDoc(doc(context.firestore(), name, uid))).exists(); });
      return { exists };
    },
    update: data => emulator.withSecurityRulesDisabled(context => updateDoc(doc(context.firestore(), name, uid), data)),
  }) }) },
  serverTimestamp: Timestamp.now,
}), async (id, bytes) => {
  avatars.set(id, bytes);
  return `http://10.0.2.2:8089/fixture/${id}.jpg`;
});

const server = createServer(async (request, response) => {
  try {
    if (request.url === '/api/profile-avatar') return await avatarHandler(request, response);
    if (request.method === 'GET' && request.url?.startsWith('/fixture/profile_avatars/')) {
      const bytes = avatars.get(request.url.slice('/fixture/'.length, -4));
      if (!bytes) { response.writeHead(404).end(); return; }
      response.writeHead(200, { 'content-type': 'image/jpeg' }).end(bytes);
      return;
    }
    if (request.method !== 'POST' || !['/api/messages', '/api/groups', '/api/user-search', '/fixture/incoming'].includes(request.url)) {
      response.writeHead(404).end();
      return;
    }
    const uid = await authenticatedUser(request, request.url === '/api/user-search');
    if (!uid) { response.writeHead(401).end(); return; }
    if (request.url === '/api/user-search') {
      const result = await searchUsers(uid, await readBody(request));
      response.writeHead(result.status, { 'content-type': 'application/json' }).end(JSON.stringify(result.body));
      return;
    }
    if (request.url === '/api/groups') {
      const result = await groupAction(uid, await readBody(request));
      response.writeHead(result.status, { 'content-type': 'application/json' }).end(JSON.stringify(result.body));
      return;
    }
    const incoming = request.url === '/fixture/incoming';
    const payload = incoming ? { clientId: 'fixture-live', conversationId: fixtureRoom,
      type: 'TEXT', text: 'Fixture live message' } : await readBody(request);
    if (!valid(payload)) { response.writeHead(400).end(); return; }
    const result = await persist(uid, payload, incoming);
    response.writeHead(result.status, { 'content-type': 'application/json' }).end(JSON.stringify(result.body ?? {}));
  } catch {
    response.writeHead(503).end();
  }
});
server.listen(8089, '127.0.0.1', () => console.log('Phase 2 local fixture API listening on 127.0.0.1:8089'));
process.on('SIGINT', () => server.close(() => { void emulator.cleanup(); }));
