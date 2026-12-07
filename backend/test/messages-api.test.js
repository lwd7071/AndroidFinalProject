import assert from 'node:assert/strict';
import { Readable } from 'node:stream';
import { test } from 'node:test';
import { createMessageHandler } from '../lib/messages.js';

const route = 'direct_alice_bob';
const clientId = 'd9428888-122b-4f1a-b6be-8a5f9a83c111';
const draft = { conversationId: route, clientId, peerUserId: 'bob', type: 'TEXT', text: '  Xin chào  ' };
const savedAt = { toMillis: () => 1760000000123.456 };
const serverTimestamp = Symbol('server timestamp');

function fixture(overrides = {}) {
  const writes = [];
  const push = [];
  const deviceReads = [];
  const logs = [];
  const documents = new Map(Object.entries({
    'users/alice': { displayName: 'Alice' },
    'users/bob': { displayName: 'Bob' },
    'users/carol': { displayName: 'Carol' },
    'users/alice/devices/phone': { fcmToken: 'alice-phone' },
    'users/bob/devices/phone': { fcmToken: 'bob-phone' },
    'users/bob/devices/tablet': { fcmToken: 'bob-tablet' },
    'users/carol/devices/phone': { fcmToken: 'carol-phone' },
    'users/carol/devices/duplicate': { fcmToken: 'bob-tablet' },
    'users/carol/devices/invalid': { fcmToken: ' ' },
    'conversations/group': { type: 'GROUP', participantIds: ['alice', 'bob', 'carol'], title: 'Group' },
  }));

  function snapshot(path) {
    return { ref: { path }, exists: documents.has(path), get: field => documents.get(path)?.[field] };
  }

  function collection(path) {
    return {
      doc(id) {
        const documentPath = `${path}/${id}`;
        return { path: documentPath, get: async () => snapshot(documentPath),
          collection: name => collection(`${documentPath}/${name}`) };
      },
      async get() {
        deviceReads.push(path);
        if (path === overrides.failedDeviceRead) throw new Error('device read failed');
        const prefix = `${path}/`;
        return { docs: [...documents.keys()].filter(key => key.startsWith(prefix)).map(snapshot) };
      },
    };
  }

  let queue = Promise.resolve();
  async function transact(operation) {
    if (overrides.databaseFails) throw new Error('Firestore unavailable');
    const staged = [];
    const transaction = {
      async get(ref) {
        assert.equal(staged.length, 0, 'Firestore requires all reads before writes');
        return snapshot(ref.path);
      },
      create(ref, value) {
        assert.ok(!documents.has(ref.path));
        staged.push({ path: ref.path, value });
      },
      update(ref, value) {
        assert.ok(documents.has(ref.path));
        staged.push({ path: ref.path, value: { ...documents.get(ref.path), ...value } });
      },
      delete(ref) {
        staged.push({ path: ref.path, deleted: true });
      },
    };
    const result = await operation(transaction);
    for (const { path, value, deleted } of staged) {
      if (deleted) documents.delete(path);
      else documents.set(path, Object.fromEntries(Object.entries(value)
        .map(([field, entry]) => [field, entry === serverTimestamp ? savedAt : entry])));
      writes.push(path);
    }
    return result;
  }

  const endpoint = createMessageHandler(() => ({
    auth: {
      async verifyIdToken(token, checkRevoked) {
        assert.equal(checkRevoked, true);
        if (token === 'invalid') throw Object.assign(new Error('Invalid ID token'), { code: 'auth/id-token-expired' });
        if (token === 'auth-down') throw Object.assign(new Error('Auth unavailable'), { code: 'auth/internal-error' });
        return { uid: token };
      },
    },
    db: {
      collection,
      runTransaction(operation) {
        const result = queue.then(() => transact(operation));
        queue = result.catch(() => {});
        return result;
      },
    },
    serverTimestamp: () => serverTimestamp,
    messaging: () => ({
      async sendEachForMulticast(batch) {
        assert.ok(writes.some(path => path.endsWith(`/messages/${batch.data.clientId}`)), 'push requires a committed message');
        push.push(batch);
        if (overrides.pushFails) throw new Error('FCM unavailable');
        overrides.onPush?.(documents);
        const responses = batch.tokens.map(token => {
          const code = overrides.tokenErrors?.[token];
          return code ? { success: false, error: { code } } : { success: true };
        });
        return { responses, failureCount: overrides.failedTokens ?? responses.filter(r => !r.success).length };
      },
    }),
  }), { warn: (...args) => logs.push(args), error: (...args) => logs.push(args) });

  async function post({ body = draft, token = 'alice', contentType = 'application/json', method = 'POST' } = {}) {
    const raw = typeof body === 'string' ? body : JSON.stringify(body);
    const request = Readable.from([Buffer.from(raw)]);
    request.method = method;
    request.headers = { 'content-type': contentType };
    if (token !== null) request.headers.authorization = `Bearer ${token}`;
    const response = { headers: {}, setHeader(name, value) { this.headers[name] = value; },
      writeHead(status, headers) { this.status = status; Object.assign(this.headers, headers); },
      end(body) { this.body = JSON.parse(body); } };
    await endpoint(request, response);
    return response;
  }

  return { documents, writes, push, deviceReads, logs, post };
}

function expectError(response, status, code) {
  assert.equal(response.status, status);
  assert.equal(response.body.code, code);
  assert.equal(typeof response.body.message, 'string');
  assert.equal(response.headers['cache-control'], 'no-store');
}

test('400: rejects malformed JSON, wrong input types, spoofed fields, and media', async () => {
  const f = fixture();
  for (const body of [null, 'bad JSON', { ...draft, clientId: 'not-a-uuid' }, { ...draft, text: '  ' },
    { ...draft, text: 'a'.repeat(4001) }, { ...draft, conversationId: '../other' }, { ...draft, senderId: 'bob' },
    { ...draft, peerUserId: 'alice' }, { ...draft, conversationId: 'direct_wrong_bob' },
    { ...draft, type: 'IMAGE', mediaUrl: 'https://example.test/image' }]) {
    expectError(await f.post({ body }), 400, 'INVALID_PAYLOAD');
  }
  expectError(await f.post({ contentType: 'text/plain' }), 400, 'INVALID_PAYLOAD');
  assert.equal(f.writes.length, 0);
});

test('401: rejects missing or invalid Firebase ID tokens before any write', async () => {
  const f = fixture();
  for (const token of [null, 'invalid']) expectError(await f.post({ token }), 401, 'UNAUTHENTICATED');
  assert.equal(f.writes.length, 0);
});

test('403: requires current membership, an existing group, and known DIRECT profiles', async () => {
  const f = fixture();
  const group = { ...draft, conversationId: 'group', peerUserId: undefined };
  expectError(await f.post({ body: group, token: 'outsider' }), 403, 'NOT_PARTICIPANT');
  expectError(await f.post({ body: { ...group, conversationId: 'missing-group' } }), 403, 'NOT_PARTICIPANT');
  expectError(await f.post({ body: { ...draft, peerUserId: 'missing', conversationId: 'direct_alice_missing' } }), 403, 'NOT_PARTICIPANT');
  expectError(await f.post({ body: { ...draft, peerUserId: undefined } }), 403, 'NOT_PARTICIPANT');
  assert.equal(f.writes.length, 0);
});

test('200: creates a DIRECT and its first message together with the committed timestamps', async () => {
  const f = fixture();
  const response = await f.post({ body: { ...draft, mediaUrl: null, latitude: null } });
  const roomPath = `conversations/${route}`;
  const messagePath = `${roomPath}/messages/${clientId}`;
  assert.equal(response.status, 200);
  assert.deepEqual(response.body, { clientId, conversationId: route, createdAtEpochMs: 1760000000123, created: true });
  assert.deepEqual(f.writes, [roomPath, messagePath]);
  assert.deepEqual(f.documents.get(roomPath), { id: route, type: 'DIRECT', participantIds: ['alice', 'bob'],
    adminIds: [], memberNames: { alice: 'Alice', bob: 'Bob' }, createdAt: savedAt,
    lastMessageAt: savedAt, lastMessageText: 'Xin chào', lastMessageType: 'TEXT', lastMessageSenderId: 'alice' });
  assert.deepEqual(f.documents.get(messagePath), { clientId, conversationId: route, type: 'TEXT',
    text: 'Xin chào', senderId: 'alice', senderName: 'Alice', createdAt: savedAt });
  assert.deepEqual(f.deviceReads, ['users/bob/devices']);
  assert.deepEqual(f.push[0].tokens, ['bob-phone', 'bob-tablet']);
});

test('200: simultaneous retries reuse the committed timestamp without extra writes or push', async () => {
  const f = fixture();
  const [first, repeat] = await Promise.all([f.post(), f.post()]);
  const unchanged = await f.post({ body: { ...draft, text: 'Xin chào', peerUserId: undefined } });
  assert.equal(first.status, 200);
  assert.equal(repeat.status, 200);
  assert.equal(first.body.created, true);
  assert.deepEqual(repeat.body, { ...first.body, created: false });
  assert.deepEqual(unchanged.body, repeat.body);
  assert.equal(f.writes.length, 2);
  assert.equal(f.push.length, 1);
});

test('409: disallows using a committed clientId with changed text or a different sender', async () => {
  const f = fixture();
  await f.post();
  expectError(await f.post({ body: { ...draft, text: 'Different' } }), 409, 'CLIENT_ID_CONFLICT');
  expectError(await f.post({ body: { ...draft, peerUserId: undefined }, token: 'bob' }), 409, 'CLIENT_ID_CONFLICT');
  assert.equal(f.writes.length, 2);
  assert.equal(f.push.length, 1);
});

test('503: separates Auth/Firestore outages from authentication and membership failures', async () => {
  const f = fixture({ databaseFails: true });
  expectError(await f.post({ token: 'auth-down' }), 503, 'TEMPORARY_UNAVAILABLE');
  expectError(await f.post(), 503, 'TEMPORARY_UNAVAILABLE');
  assert.equal(f.writes.length, 0);
  assert.equal(f.push.length, 0);
});

test('GROUP: pushes only to distinct tokens of other current members and denies removed members on retry', async () => {
  const f = fixture();
  const body = { ...draft, conversationId: 'group', peerUserId: undefined };
  assert.equal((await f.post({ body })).status, 200);
  assert.deepEqual(f.deviceReads, ['users/bob/devices', 'users/carol/devices']);
  assert.deepEqual(f.push, [{ tokens: ['bob-phone', 'bob-tablet', 'carol-phone'],
    data: { conversationId: 'group', clientId }, android: { priority: 'high' } }]);
  const group = f.documents.get('conversations/group');
  assert.equal(group.title, 'Group');
  group.participantIds = ['bob', 'carol'];
  expectError(await f.post({ body }), 403, 'NOT_PARTICIPANT');
  assert.equal(f.push.length, 1);
});

test('200: FCM batch failure or device read failure cannot fail a committed send', async () => {
  const body = { ...draft, conversationId: 'group', peerUserId: undefined };
  const f = fixture({ pushFails: true, failedDeviceRead: 'users/bob/devices' });
  assert.equal((await f.post({ body })).status, 200);
  assert.deepEqual(f.push[0].tokens, ['carol-phone', 'bob-tablet']);
  assert.equal(f.logs.length, 1);
  assert.equal(f.writes.length, 2);
  assert.equal((await f.post({ body })).body.created, false);
  assert.equal(f.push.length, 1);
});

test('405: endpoint advertises POST', async () => {
  const response = await fixture().post({ method: 'GET', token: null });
  expectError(response, 405, 'METHOD_NOT_ALLOWED');
  assert.equal(response.headers.Allow, 'POST');
});

test('removes obsolete FCM registrations but preserves refreshed and temporarily unavailable devices', async () => {
  const f = fixture({
    tokenErrors: {
      'bob-phone': 'messaging/invalid-registration-token',
      'bob-tablet': 'messaging/registration-token-not-registered',
      'carol-phone': 'messaging/server-unavailable',
    },
    onPush(documents) {
      documents.set('users/bob/devices/tablet', { fcmToken: 'new-tablet-token' });
    },
  });
  const result = await f.post({ body: { ...draft, conversationId: 'group', peerUserId: null } });
  assert.equal(result.status, 200);
  assert.equal(f.documents.has('users/bob/devices/phone'), false);
  assert.equal(f.documents.has('users/carol/devices/duplicate'), false);
  assert.equal(f.documents.get('users/bob/devices/tablet').fcmToken, 'new-tablet-token');
  assert.equal(f.documents.get('users/carol/devices/phone').fcmToken, 'carol-phone');
  assert.equal(f.documents.get('users/alice/devices/phone').fcmToken, 'alice-phone');
});
