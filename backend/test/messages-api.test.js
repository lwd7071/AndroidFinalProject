import assert from 'node:assert/strict';
import { Readable } from 'node:stream';
import { test } from 'node:test';
import { createAppearanceHandler } from '../lib/appearance.js';
import { createPreferencesHandler } from '../lib/conversation-preferences.js';
import { normalizeSearch, searchSnippet } from '../lib/message-search.js';
import { createGroupsHandler } from '../lib/groups.js';
import { createMessageActionsHandler } from '../lib/message-actions.js';
import { createMessageHandler } from '../lib/messages.js';
import { cloudinaryChatMedia, createChatMediaHandler, mediaLimit } from '../lib/chat-media.js';

import { cloudinaryDirectMedia, createSignedMediaHandler, maxMediaBytes, mediaTarget } from '../lib/signed-media.js';

const route = 'direct_alice_bob';
const clientId = 'd9428888-122b-4f1a-b6be-8a5f9a83c111';
const draft = { conversationId: route, clientId, peerUserId: 'bob', type: 'TEXT', text: '  Xin chào  ' };
const savedAt = { toMillis: () => 1760000000123.456, isEqual: value => value === savedAt };
const serverTimestamp = Symbol('server timestamp');

function fixture(overrides = {}) {
  const writes = [];
  const readBatches = [];
  const push = [];
  const deviceReads = [];
  const logs = [];
  const background = [];
  const schedule = task => background.push(task);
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
    return { id: path.split('/').at(-1), data: () => documents.get(path), ref: { path }, exists: documents.has(path), get: field => field.split('.').reduce((item, key) => item?.[key], documents.get(path)) };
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
        readBatches.push([ref.path]);
        return snapshot(ref.path);
      },
      async getAll(...refs) {
        assert.equal(staged.length, 0, 'Firestore requires all reads before writes');
        readBatches.push(refs.map(ref => ref.path));
        return refs.map(ref => snapshot(ref.path));
      },
      create(ref, value) {
        assert.ok(!documents.has(ref.path));
        staged.push({ path: ref.path, value });
      },
      update(ref, value) {
        assert.ok(documents.has(ref.path));
        staged.push({ path: ref.path, value: { ...documents.get(ref.path), ...value } });
      },
      set(ref, value, options) {
        const previous = options?.merge ? documents.get(ref.path) : {};
        staged.push({ path: ref.path, value: { ...previous, ...value } });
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

  const getFirebase = () => ({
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
        if (overrides.pushGate) await overrides.pushGate;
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
  });
  const endpoint = createMessageHandler(
    getFirebase,
    { warn: (...args) => logs.push(args), error: (...args) => logs.push(args) },
    () => null,
    schedule,
    overrides.rateLimit ?? false,
  );

  async function flush() {
    while (background.length) {
      const tasks = background.splice(0);
      await Promise.allSettled(tasks);
    }
  }

  async function post({ body = draft, token = 'alice', contentType = 'application/json', method = 'POST', handler = endpoint,
    media = false, query, flush: shouldFlush = true } = {}) {
    const raw = typeof body === 'string' ? body : JSON.stringify(body);
    const request = Readable.from([Buffer.from(raw)]);
    request.method = method;
    request.query = query;
    request.headers = { 'content-type': contentType };
    if (media) request.headers['x-convo-media'] = '1';
    if (token !== null) request.headers.authorization = `Bearer ${token}`;
    const response = { headers: {}, setHeader(name, value) { this.headers[name] = value; },
      writeHead(status, headers) { this.status = status; Object.assign(this.headers, headers); },
      end(body) { this.body = Buffer.isBuffer(body) ? body : JSON.parse(body); } };
    await handler(request, response);
    if (shouldFlush) await flush();
    return response;
  }

  return { documents, writes, push, deviceReads, logs, post, getFirebase, schedule, flush, readBatches };
}

test('existing DIRECT text send uses two Firestore transaction read requests', async () => {
  const f = fixture();
  f.documents.set(`conversations/${route}`, { type: 'DIRECT', participantIds: ['alice', 'bob'] });
  const sent = await f.post({ body: { ...draft, peerUserId: undefined } });
  assert.equal(sent.status, 200);
  assert.equal(sent.body.createdAtEpochMs, Math.floor(savedAt.toMillis()));
  assert.equal(f.readBatches.length, 2, JSON.stringify(f.readBatches));
});

test('production text send checks the rate limit in the message transaction', async () => {
  const f = fixture({ rateLimit: true });
  const key = 'rateLimits/alice_messages_send';
  f.documents.set(key, { uid: 'alice', bucket: 'messages_send', count: 29, windowStartMs: Date.now() });
  const sent = await f.post();
  assert.equal(sent.status, 200);
  assert.ok(f.readBatches[0].includes(key));
  assert.ok(f.readBatches[0].includes(`conversations/${route}/messages/${clientId}`));
  assert.equal(f.documents.get(key).count, 30);
  const retry = await f.post();
  assert.equal(retry.status, 429);
  assert.ok(Number(retry.headers['Retry-After']) > 0);
  assert.equal(f.writes.filter(path => path.endsWith(`/messages/${clientId}`)).length, 1);
});

test('LOCATION validates coordinates and preserves retry identity', async () => {
  const f = fixture();
  const body = { type: 'LOCATION', conversationId: route, clientId, peerUserId: 'bob', latitude: 10.84, longitude: 106.81 };
  expectError(await f.post({ body: { ...body, latitude: -91 } }), 400, 'INVALID_PAYLOAD');
  expectError(await f.post({ body: { ...body, longitude: '106' } }), 400, 'INVALID_PAYLOAD');
  assert.equal((await f.post({ body })).body.created, true);
  assert.equal((await f.post({ body })).body.created, false);
  expectError(await f.post({ body: { ...body, longitude: 107 } }), 409, 'CLIENT_ID_CONFLICT');
  const row = f.documents.get('conversations/' + route + '/messages/' + clientId);
  assert.equal(row.latitude, body.latitude);
  assert.equal(row.longitude, body.longitude);
});

test('signed media requires membership, limits declared size and binds Cloudinary parameters', async () => {
  const f = fixture();
  const cloud = cloudinaryDirectMedia({ CLOUDINARY_CLOUD_NAME: 'fake', CLOUDINARY_API_KEY: 'test',
    CLOUDINARY_API_SECRET: 'secret' });
  const handler = createSignedMediaHandler(f.getFirebase, () => cloud);
  const body = { type: 'VIDEO', conversationId: 'group', clientId, fileSize: maxMediaBytes };
  assert.equal((await f.post({ handler, body, token: null })).status, 401);
  assert.equal((await f.post({ handler, body, token: 'outsider' })).status, 403);
  assert.equal((await f.post({ handler, body: { ...body, fileSize: maxMediaBytes + 1 } })).status, 400);
  const response = await f.post({ handler, body: { ...body, public_id: 'forged', overwrite: true } });
  assert.equal(response.status, 200);
  assert.equal(response.body.uploadUrl, 'https://api.cloudinary.com/v1_1/fake/video/upload');
  assert.equal(response.body.fields.public_id, mediaTarget('alice', body).id);
  assert.equal(response.body.fields.overwrite, 'false');
  assert.equal(response.body.fields.type, 'authenticated');
  assert.match(response.body.fields.signature, /^[a-f0-9]{64}$/);
  assert.equal((await f.post({ handler, body: { ...body, type: 'GROUP_IMAGE' }, token: 'bob' })).status, 403);
});

test('avatar confirmation uses Cloudinary metadata and updates only the authorized owner or group', async () => {
  const f = fixture();
  f.documents.get('conversations/group').adminIds = ['alice'];
  let size = maxMediaBytes + 1;
  const cloud = cloudinaryDirectMedia({ CLOUDINARY_CLOUD_NAME: 'fake', CLOUDINARY_API_KEY: 'test',
    CLOUDINARY_API_SECRET: 'secret' }, async url => Response.json({
    public_id: new URL(url).pathname.split('/').at(-1), resource_type: 'image', type: 'upload',
    format: 'jpg', width: 300, height: 300, bytes: size, version: 100,
  }));
  const handler = createSignedMediaHandler(f.getFirebase, () => cloud);
  const avatar = { clientId, type: 'AVATAR', action: 'confirm' };
  const group = { ...avatar, type: 'GROUP_IMAGE', conversationId: 'group' };
  assert.equal((await f.post({ body: avatar, handler })).status, 400);
  size = 300;
  const profile = await f.post({ body: avatar, handler });
  assert.equal(profile.status, 200);
  assert.equal(f.documents.get('users/alice').avatarUrl, profile.body.url);
  assert.match(profile.body.url, /^https:\/\/res\.cloudinary\.com\/fake\/image\/upload\/v100\//);
  assert.equal(f.documents.get('users/bob').avatarUrl, undefined);
  assert.equal((await f.post({ body: group, handler, token: 'bob' })).status, 403);
  const groupPhoto = await f.post({ body: group, handler });
  assert.equal(groupPhoto.status, 200);
  assert.equal(f.documents.get('conversations/group').avatarUrl, groupPhoto.body.url);
});

test('AUDIO and VIDEO verify size and duration, replay the receipt and gate playback', async () => {
  for (const type of ['AUDIO', 'VIDEO']) {
    const f = fixture();
    const format = type === 'AUDIO' ? 'm4a' : 'mp4';
    const body = { type, conversationId: 'group', clientId, fileSize: 100, fileName: 'sample.' + format };
    let duration = 0;
    let bytes = 100;
    const cloud = { inspect: async () => ({ bytes, duration, format }), download: () => 'https://api.cloudinary.com/play' };
    const handler = createMessageHandler(f.getFirebase, console, () => null, f.schedule, null, () => cloud);
    expectError(await f.post({ body, handler }), 400, 'INVALID_PAYLOAD');
    duration = 1;
    bytes = 101;
    expectError(await f.post({ body, handler }), 400, 'INVALID_PAYLOAD');
    bytes = 100;
    const created = await f.post({ body, handler });
    assert.equal(created.status, 200);
    assert.equal(created.body.created, true);
    assert.equal((await f.post({ body, handler })).body.created, false);
    const row = f.documents.get('conversations/group/messages/' + clientId);
    assert.equal(row.durationMs, 1000);
    assert.equal(row.mediaUrl, undefined);
    const playback = createChatMediaHandler(f.getFirebase, () => null, () => cloud);
    const params = { handler: playback, method: 'GET', query: { id: 'group', clientId } };
    assert.equal((await f.post({ ...params, token: 'outsider' })).status, 403);
    assert.equal((await f.post({ ...params, token: 'bob' })).body.url, 'https://api.cloudinary.com/play');
    row.unsentAt = savedAt;
    assert.equal((await f.post({ ...params, token: 'bob' })).status, 403);
  }
});

test('AUDIO and VIDEO can finalize a Cloudinary asset when its duration metadata is requested', async () => {
  for (const [type, format] of [['AUDIO', 'm4a'], ['VIDEO', 'mp4']]) {
    const f = fixture();
    const body = { type, clientId, conversationId: 'group', fileName: 'sample.' + format, fileSize: 100 };
    const target = mediaTarget('alice', body);
    const cloud = cloudinaryDirectMedia({ CLOUDINARY_CLOUD_NAME: 'fake', CLOUDINARY_API_KEY: 'test',
      CLOUDINARY_API_SECRET: 'secret' }, async requestUrl => {
      const url = new URL(requestUrl);
      assert.equal(url.pathname, '/v1_1/fake/resources/video/authenticated/' + target.id);
      return Response.json({ public_id: target.id, resource_type: 'video', type: 'authenticated',
        format, bytes: 100, ...(url.searchParams.get('media_metadata') === 'true' ? { duration: 2.4 } : {}) });
    });
    const handler = createMessageHandler(f.getFirebase, console, () => null, f.schedule, false, () => cloud);
    const result = await f.post({ body, handler });
    assert.equal(result.status, 200);
    assert.equal(f.documents.get('conversations/group/messages/' + clientId).durationMs, 2400);
  }
});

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
    lastMessageAt: savedAt, lastMessageText: 'Xin chào', lastMessageType: 'TEXT', lastMessageSenderId: 'alice', lastMessageId: clientId });
  assert.deepEqual(f.documents.get(messagePath), { clientId, conversationId: route, type: 'TEXT',
    text: 'Xin chào', senderId: 'alice', senderName: 'Alice', createdAt: savedAt, version: 0, recipientIds: ['bob'] });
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

test('group membership is transactional and only an admin can remove or promote a participant', async () => {
  const f = fixture();
  const handler = createGroupsHandler(f.getFirebase);
  const id = 'group_example';
  const post = (action, fields = {}, token = 'alice') => f.post({ handler, token, body: { id, action, ...fields } });
  const body = { title: 'Study group', members: ['bob', 'carol'] };
  assert.equal((await post('create', body)).status, 403);
  f.documents.set('users/alice/contacts/bob', {});
  f.documents.set('users/alice/contacts/carol', {});
  assert.equal((await post('create', body)).status, 200);
  assert.equal((await post('create', body)).status, 200);
  assert.equal((await post('remove', { member: 'carol' }, 'bob')).status, 403);
  assert.equal((await post('leave')).body.code, 'GROUP_NEEDS_ADMIN');
  assert.equal((await post('promote', { member: 'bob' })).status, 200);
  assert.equal((await post('leave')).status, 200);
  assert.equal((await post('get')).status, 403);
  const result = await post('get', {}, 'bob');
  assert.equal(result.body.admin, true);
  assert.deepEqual(result.body.members.map(member => member.id), ['bob', 'carol']);
});

test('group rename, add and remove are admin-only; the removed user cannot send or reopen', async () => {
  const f = fixture();
  const handler = createGroupsHandler(f.getFirebase);
  const id = 'group_tv2';
  const post = (action, fields = {}, token = 'alice') => f.post({ handler, token, body: { id, action, ...fields } });
  for (const uid of ['bob', 'carol']) f.documents.set(`users/alice/contacts/${uid}`, {});
  assert.equal((await post('create', { title: 'Original', members: ['bob', 'carol'] })).status, 200);
  assert.equal((await post('rename', { title: 'Rejected' }, 'bob')).status, 403);
  assert.equal((await post('rename', { title: 'Updated' })).status, 200);
  assert.equal((await post('remove', { member: 'carol' })).status, 200);
  assert.equal((await post('get', {}, 'carol')).status, 403);
  assert.equal((await f.post({ token: 'carol', body: { ...draft, conversationId: id, peerUserId: null } })).status, 403);
  assert.equal((await post('add', { members: ['carol'] }, 'bob')).status, 403);
  assert.equal((await post('add', { members: ['carol'] })).status, 200);
  assert.equal((await post('get', {}, 'carol')).status, 200);
  assert.equal((await post('leave', {}, 'carol')).status, 200);
  assert.equal((await post('get', {}, 'carol')).status, 403);
  assert.equal(f.documents.get(`conversations/${id}`).title, 'Updated');
});

test('edit and unsend enforce authorship, version and elapsed time without breaking send retries', async () => {
  const f = fixture();
  await f.post();
  const handler = createMessageActionsHandler(f.getFirebase, () => savedAt.toMillis() + 60_000);
  const edit = { id: route, clientId, operationId: 'edit-1', action: 'edit', expectedVersion: 0, text: 'New body' };
  assert.equal((await f.post({ handler, body: edit, token: 'bob' })).status, 403);
  assert.deepEqual((await f.post({ handler, body: edit })).body, { version: 1 });
  assert.deepEqual((await f.post({ handler, body: edit })).body, { version: 1 });
  assert.equal((await f.post({ handler, body: { ...edit, text: 'other' } })).status, 409);
  assert.equal(f.documents.get(`conversations/${route}`).lastMessageText, 'New body');
  const expired = createMessageActionsHandler(f.getFirebase, () => savedAt.toMillis() + 48 * 3600_000);
  const next = { ...edit, operationId: 'edit-2', expectedVersion: 1 };
  assert.equal((await f.post({ handler: expired, body: next })).body.code, 'EDIT_EXPIRED');
  assert.equal((await f.post({ handler: expired, body: { ...next, action: 'unsend' } })).status, 200);
  const message = f.documents.get(`conversations/${route}/messages/${clientId}`);
  assert.equal(message.text, null);
  assert.equal(message.unsentAt, savedAt);
  assert.equal(f.documents.get(`conversations/${route}`).lastMessageText, null);
  assert.equal((await f.post()).body.created, false);
  const reply = { ...draft, clientId: '0bf36ede-47cb-4f7c-8b69-4f4316a8ed04', replyToId: clientId };
  assert.equal((await f.post({ body: reply })).status, 400);
});

test('shared appearance uses compare-and-set and creates exactly one system event without push', async () => {
  const f = fixture();
  await f.post();
  const handler = createAppearanceHandler(f.getFirebase);
  const body = { id: route, operationId: 'appearance-1', themePresetId: 'OCEAN',
    wallpaper: 'PATTERN', expectedVersion: 0 };
  assert.equal((await f.post({ body, handler, token: 'carol' })).status, 403);
  assert.deepEqual((await f.post({ body, handler, token: 'bob' })).body, { version: 1 });
  assert.deepEqual((await f.post({ body, handler, token: 'bob' })).body, { version: 1 });
  assert.equal((await f.post({ body: { ...body, operationId: 'appearance-2' }, handler })).status, 409);
  const room = f.documents.get(`conversations/${route}`);
  assert.equal(room.appearance.themePresetId, 'OCEAN');
  assert.equal(room.lastMessageText, draft.text.trim());
  assert.equal(f.documents.get(`conversations/${route}/messages/appearance-appearance-1`).type, 'SYSTEM');
  assert.equal(f.push.length, 1);
});

test('mute is enforced by the sender transaction and archive resumes only for unmuted incoming messages', async () => {
  const f = fixture();
  await f.post();
  const handler = createPreferencesHandler(f.getFirebase);
  const pref = (action, value) => f.post({ handler, token: 'bob',
    body: { id: route, action, value, operationId: `${action}-${value}` } });
  assert.equal((await pref('archive', true)).status, 200);
  assert.equal((await pref('mute', -1)).status, 200);
  await f.post({ body: { ...draft, clientId: 'd9428888-122b-4f1a-b6be-8a5f9a83c112' } });
  assert.equal(f.push.length, 1);
  const path = `users/bob/conversationPrefs/${route}`;
  assert.equal(f.documents.get(path).archived, true);
  assert.equal((await pref('mute', 0)).status, 200);
  await f.post({ body: { ...draft, clientId: 'd9428888-122b-4f1a-b6be-8a5f9a83c113' } });
  assert.equal(f.push.length, 2);
  assert.equal(f.documents.get(path).archived, false);
});

test('reaction change replaces the same actor and unsend removes reaction and pin', async () => {
  const f = fixture();
  await f.post();
  const handler = createMessageActionsHandler(f.getFirebase, () => savedAt.toMillis());
  const change = (action, version, text, token = 'bob') => f.post({ handler, token,
    body: { id: route, clientId, operationId: `${action}-${version}`, expectedVersion: version, action, text } });
  assert.equal((await change('reaction', 0, '👍')).status, 200);
  assert.equal((await change('reaction', 1, '😂')).status, 200);
  assert.equal((await change('pin', 2)).status, 200);
  const path = `conversations/${route}/messages/${clientId}`;
  assert.deepEqual(f.documents.get(path).reactions, { bob: '😂' });
  assert.ok(f.documents.get(path).pinnedAt);
  assert.equal((await change('unsend', 3, null, 'alice')).status, 200);
  assert.deepEqual(f.documents.get(path).reactions, {});
  assert.deepEqual(f.documents.get(`conversations/${route}`).pinnedIds, []);
});

test('Vietnamese search maps normalized text back to the accented UTF-16 span', () => {
  const original = '📌 Gặp Đặng ngày mai';
  const hit = searchSnippet(original, normalizeSearch('dang'));
  assert.equal(hit.text.slice(hit.start, hit.end), 'Đặng');
  assert.equal(searchSnippet(original, 'absent'), null);
});

test('attachment send verifies membership, rejects oversized files, and persists no Cloudinary URL', async () => {
  const f = fixture();
  const puts = [];
  const cloud = { put: async (id, media) => puts.push([id, media.bytes]) };
  const handler = createMessageHandler(f.getFirebase, { warn() {}, error() {} }, () => cloud, f.schedule);
  const body = { conversationId: 'group', clientId, type: 'FILE', fileName: 'notes.txt',
    content: Buffer.from('private file').toString('base64') };
  const send = overrides => f.post({ body, handler, media: true, ...overrides });
  assert.equal((await send({ token: 'outsider' })).status, 403);
  assert.equal((await send({ body: { ...body, content: Buffer.alloc(mediaLimit + 1).toString('base64') } })).status, 400);
  assert.equal(puts.length, 0);
  assert.equal((await send()).status, 200);
  assert.equal((await send()).body.created, false);
  assert.equal((await send({ body: { ...body, content: 'YQ==' } })).status, 409);
  assert.equal((await send({ body: { ...body, clientId: 'd9428888-122b-4f1a-b6be-8a5f9a83c199' } })).status, 429);
  assert.equal(puts.length, 1);
  assert.match(puts[0][0], /^convo_chat_[a-f0-9]{64}\.txt$/);
  assert.equal(f.push.length, 1);
  const row = f.documents.get(`conversations/group/messages/${clientId}`);
  assert.equal(row.type, 'FILE');
  assert.equal(row.fileName, 'notes.txt');
  for (const privateField of ['assetId', 'mediaUrl', 'content']) assert.equal(row[privateField], undefined);
});

test('pending raw .bin reservation retries with the original normalized extension', async () => {
  const f = fixture();
  const uploads = [];
  const cloud = { put: async (id, media) => {
    uploads.push([id, media.extension]);
    if (uploads.length === 1) throw new Error('interrupted upload');
  } };
  const handler = createMessageHandler(f.getFirebase, { warn() {}, error() {} }, () => cloud, f.schedule);
  const body = { conversationId: 'group', clientId, type: 'FILE', fileName: 'notes.TXT', content: 'YQ==' };
  const send = () => f.post({ body, handler, media: true });
  assert.equal((await send()).status, 503);
  const request = f.documents.get(`conversations/group/messageRequests/${clientId}`);
  request.assetId = request.assetId.replace(/\.txt$/, '.bin');
  assert.equal((await send()).status, 200);
  assert.deepEqual(uploads[0], uploads[1]);
  assert.equal(uploads[1][1], 'txt');
  assert.equal(f.documents.get(`conversations/group/messageRequests/${clientId}`).assetId, uploads[1][0]);
});

test('first DIRECT photo can recover an interrupted Cloudinary upload with the same asset ID', async () => {
  const f = fixture();
  const ids = [];
  const cloud = { put: async (id, media) => {
    ids.push(id);
    assert.equal(media.format, 'png');
    if (ids.length === 1) throw new Error('connection lost');
  } };
  const handler = createMessageHandler(f.getFirebase, { warn() {}, error() {} }, () => cloud, f.schedule);
  const body = { conversationId: route, clientId, peerUserId: 'bob', type: 'IMAGE', fileName: 'photo.png',
    content: 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/5X8AAAAASUVORK5CYII=' };
  const send = () => f.post({ body, handler, media: true });
  assert.equal((await send()).status, 503);
  assert.equal(f.documents.has(`conversations/${route}/messages/${clientId}`), false);
  assert.equal((await send()).status, 200);
  assert.equal(ids.length, 2);
  assert.equal(ids[0], ids[1]);
  assert.equal(f.documents.get(`conversations/${route}/messages/${clientId}`).type, 'IMAGE');
  assert.equal(f.push.length, 1);
});

test('attachment download denies outsiders, removed members and tombstones', async () => {
  const f = fixture();
  const bytes = Buffer.from('file');
  let gets = 0;
  let revoke = false;
  const cloud = {
    put: async () => {},
    get: async () => {
      gets++;
      if (revoke) f.documents.get('conversations/group').participantIds = ['alice', 'carol'];
      return bytes;
    },
  };
  const upload = createMessageHandler(f.getFirebase, { warn() {}, error() {} }, () => cloud, f.schedule);
  assert.equal((await f.post({ handler: upload, media: true, body: { conversationId: 'group', clientId,
    type: 'FILE', fileName: 'file.txt', content: bytes.toString('base64') } })).status, 200);
  const handler = createChatMediaHandler(f.getFirebase, () => cloud);
  const download = token => f.post({ handler, method: 'GET', token, query: { id: 'group', clientId } });
  assert.equal((await download(null)).status, 401);
  assert.equal((await download('outsider')).status, 403);
  assert.equal(gets, 0);
  const allowed = await download('bob');
  assert.equal(allowed.status, 200);
  assert.equal(allowed.headers['Cache-Control'], 'private, no-store');
  assert.deepEqual(allowed.body, bytes);
  revoke = true;
  assert.equal((await download('bob')).status, 403);
  assert.equal((await download('bob')).status, 403);
  assert.equal(gets, 2);
  const actions = createMessageActionsHandler(f.getFirebase, () => savedAt.toMillis());
  assert.equal((await f.post({ handler: actions, body: { id: 'group', clientId, operationId: 'unsend-file',
    action: 'unsend', expectedVersion: 0 } })).status, 200);
  assert.equal((await download('carol')).status, 403);
  assert.equal(gets, 2);
});

test('voice and video are private raw assets with playable content types', async () => {
  for (const [type, fileName, mimeType] of [
    ['AUDIO', 'voice.m4a', 'audio/mp4'], ['VIDEO', 'clip.mp4', 'video/mp4'],
  ]) {
    const f = fixture();
    const bytes = Buffer.from('000000186674797069736f6d0000000069736f6d6d703431', 'hex');
    const assets = new Map();
    const cloud = { put: async (key, media) => assets.set(key, media.bytes), get: async key => assets.get(key) };
    const upload = createMessageHandler(f.getFirebase, { warn() {}, error() {} }, () => cloud, f.schedule);
    const body = { conversationId: 'group', clientId, type, fileName, content: bytes.toString('base64') };
    const send = payload => f.post({ handler: upload, media: true, body: payload });
    assert.equal((await send({ ...body, content: 'YQ==' })).status, 400);
    assert.equal((await send({ ...body, fileName: 'unrecognized.txt' })).status, 400);
    assert.equal((await send(body)).status, 200);
    assert.equal((await send(body)).body.created, false);
    assert.equal(assets.size, 1);
    const message = f.documents.get(`conversations/group/messages/${clientId}`);
    assert.equal(message.mimeType, mimeType);
    assert.equal(message.mediaUrl, undefined);
    const handler = createChatMediaHandler(f.getFirebase, () => cloud);
    const download = token => f.post({ handler, method: 'GET', token, query: { id: 'group', clientId } });
    assert.equal((await download('outsider')).status, 403);
    const received = await download('bob');
    assert.equal(received.status, 200);
    assert.equal(received.headers['Content-Type'], mimeType);
    assert.deepEqual(received.body, bytes);
    const actions = createMessageActionsHandler(f.getFirebase, () => savedAt.toMillis());
    assert.equal((await f.post({ handler: actions, body: { id: 'group', clientId, operationId: 'unsend-media',
      action: 'unsend', expectedVersion: 0 } })).status, 200);
    assert.equal((await download('bob')).status, 403);
  }
});

test('location validates coordinates and retries without recreating an unsent pin on the map', async () => {
  const f = fixture();
  const body = { conversationId: 'group', clientId, type: 'LOCATION', latitude: 10.8, longitude: 106.7 };
  for (const fields of [{ latitude: 91 }, { longitude: -181 }, { latitude: null },
    { longitude: '106.7' }, { mediaUrl: 'https://example.test' }]) {
    assert.equal((await f.post({ body: { ...body, ...fields } })).status, 400);
  }
  assert.equal((await f.post({ token: 'outsider', body })).status, 403);
  assert.equal((await f.post({ body })).status, 200);
  const row = () => f.documents.get(`conversations/group/messages/${clientId}`);
  assert.equal(row().latitude, body.latitude);
  assert.equal(row().longitude, body.longitude);
  assert.equal((await f.post({ body })).body.created, false);
  assert.equal((await f.post({ body: { ...body, longitude: 0 } })).status, 409);
  const handler = createMessageActionsHandler(f.getFirebase, () => savedAt.toMillis());
  assert.equal((await f.post({ handler, body: { id: 'group', clientId, operationId: 'unsend-location',
    action: 'unsend', expectedVersion: 0 } })).status, 200);
  assert.equal((await f.post({ body })).body.created, false);
  assert.equal(row().latitude, null);
  assert.equal(row().longitude, null);
  assert.ok(row().unsentAt);
});

test('file storage uses authenticated Cloudinary raw upload and server-side signed download', async () => {
  const id = `convo_chat_${'a'.repeat(64)}.txt`;
  const bytes = Buffer.from('test attachment');
  const calls = [];
  const cloud = cloudinaryChatMedia({ CLOUDINARY_CLOUD_NAME: 'test', CLOUDINARY_API_KEY: 'fixture-key',
    CLOUDINARY_API_SECRET: 'fixture-secret' }, async (url, options) => {
    calls.push([new URL(url), options]);
    return options.method === 'POST' ? Response.json({ public_id: id, type: 'authenticated', resource_type: 'raw' })
      : new Response(bytes);
  });
  await cloud.put(id, { bytes, format: null, extension: 'txt' });
  assert.deepEqual(await cloud.get(id, null), bytes);
  assert.equal(calls[0][0].pathname, '/v1_1/test/raw/upload');
  assert.equal(calls[0][1].body.get('type'), 'authenticated');
  assert.equal(calls[0][1].body.get('file').name, 'attachment.txt');
  assert.match(calls[0][1].body.get('signature'), /^[a-f0-9]{64}$/);
  assert.equal(calls[0][1].body.has('upload_preset'), false);
  assert.equal(calls[1][0].pathname, '/v1_1/test/raw/download');
  assert.equal(calls[1][0].searchParams.get('type'), 'authenticated');
  assert.match(calls[1][0].searchParams.get('signature'), /^[a-f0-9]{64}$/);
});

test('legacy groups missing adminIds remain readable and enforce empty admin permissions', async () => {
  const f = fixture();
  const handler = createGroupsHandler(f.getFirebase);
  const post = (action, fields = {}, token = 'alice') => f.post({ handler, token, body: { id: 'group', action, ...fields } });
  const get = await post('get');
  assert.equal(get.status, 200);
  assert.equal(get.body.name, 'Group');
  assert.equal(get.body.admin, false);
  assert.deepEqual(get.body.members, [
    { id: 'alice', name: '', admin: false, self: true },
    { id: 'bob', name: '', admin: false, self: false },
    { id: 'carol', name: '', admin: false, self: false },
  ]);
  const rename = await post('rename', { title: 'Updated' });
  expectError(rename, 403, 'GROUP_FORBIDDEN');
  assert.equal('status' in rename.body, false);
  const leave = await post('leave');
  expectError(leave, 409, 'GROUP_NEEDS_ADMIN');
  assert.equal('status' in leave.body, false);
});

test('200: returns immediately after commit while FCM is pending and deduplicates retries', async () => {
  let releasePush;
  let pushSettled = false;
  const pushGate = new Promise(resolve => { releasePush = resolve; })
    .then(() => { pushSettled = true; });
  const f = fixture({ pushGate });
  const first = await f.post({ flush: false });
  assert.equal(first.status, 200);
  assert.equal(first.body.created, true);
  assert.equal(f.writes.length, 2);
  assert.equal(pushSettled, false);
  assert.equal(f.push.length, 0);

  const retry = await f.post({ flush: false });
  assert.equal(retry.status, 200);
  assert.equal(retry.body.created, false);
  assert.equal(retry.body.createdAtEpochMs, first.body.createdAtEpochMs);

  releasePush();
  await f.flush();
  assert.equal(pushSettled, true);
  assert.equal(f.push.length, 1);
});

test('403: returns PROFILE_REQUIRED when a group member sends without a user profile', async () => {
  const f = fixture();
  const aliceProfile = f.documents.get('users/alice');
  f.documents.delete('users/alice');
  const groupBody = { ...draft, conversationId: 'group', peerUserId: undefined };
  expectError(await f.post({ body: groupBody }), 403, 'PROFILE_REQUIRED');
  assert.equal(f.writes.length, 0);
  f.documents.set('users/alice', aliceProfile);
  assert.equal((await f.post({ body: groupBody })).status, 200);
});

test('groups and conversation preferences return standard {code, message} error bodies without status', async () => {
  const f = fixture();
  const groups = createGroupsHandler(f.getFirebase);
  const prefs = createPreferencesHandler(f.getFirebase, () => 1_700_000_000_000);

  const groupGet = await f.post({ handler: groups, method: 'GET', token: null });
  expectError(groupGet, 405, 'METHOD_NOT_ALLOWED');
  assert.equal(groupGet.headers.Allow, 'POST');
  assert.equal('status' in groupGet.body, false);

  const groupOutsider = await f.post({ handler: groups, token: 'outsider', body: { id: 'group', action: 'get' } });
  expectError(groupOutsider, 403, 'GROUP_FORBIDDEN');
  assert.equal('status' in groupOutsider.body, false);

  const prefGet = await f.post({ handler: prefs, method: 'GET', token: null });
  expectError(prefGet, 405, 'METHOD_NOT_ALLOWED');
  assert.equal(prefGet.headers.Allow, 'POST');
  assert.equal('status' in prefGet.body, false);

  const prefOutsider = await f.post({ handler: prefs, token: 'outsider',
    body: { id: 'group', action: 'pin', value: true, operationId: 'op-outsider' } });
  expectError(prefOutsider, 403, 'NOT_PARTICIPANT');
  assert.equal('status' in prefOutsider.body, false);

  const firstPin = await f.post({ handler: prefs, token: 'alice',
    body: { id: 'group', action: 'pin', value: true, operationId: 'op-pin' } });
  assert.equal(firstPin.status, 200);
  const conflictPin = await f.post({ handler: prefs, token: 'alice',
    body: { id: 'group', action: 'pin', value: false, operationId: 'op-pin' } });
  expectError(conflictPin, 409, 'PREFERENCE_CONFLICT');
  assert.equal('status' in conflictPin.body, false);
});

test('200: stores forwardedFrom metadata and enforces it on retry', async () => {
  const f = fixture();
  const forwarded = { ...draft, forwardedFrom: '  Bob  ' };
  const first = await f.post({ body: forwarded });
  assert.equal(first.status, 200);
  assert.equal(first.body.created, true);
  assert.equal(f.documents.get(`conversations/${draft.conversationId}/messages/${draft.clientId}`).forwardedFrom, 'Bob');

  const retry = await f.post({ body: forwarded });
  assert.equal(retry.status, 200);
  assert.equal(retry.body.created, false);

  expectError(await f.post({ body: { ...draft, forwardedFrom: 'Carol' } }), 409, 'CLIENT_ID_CONFLICT');
  expectError(await f.post({ body: { ...draft, clientId: '22222222-2222-4222-8222-222222222222', forwardedFrom: 'x'.repeat(81) } }), 400, 'INVALID_PAYLOAD');
});

test('200: supports Saved Messages self-direct conversation without FCM push', async () => {
  const f = fixture();
  const savedDraft = {
    clientId: '33333333-3333-4333-8333-333333333333',
    conversationId: 'direct_alice_alice',
    peerUserId: 'alice',
    type: 'TEXT',
    text: 'My personal note',
  };
  const first = await f.post({ token: 'alice', body: savedDraft });
  assert.equal(first.status, 200);
  assert.equal(first.body.created, true);
  assert.deepEqual(f.documents.get('conversations/direct_alice_alice').participantIds, ['alice']);
  assert.equal(f.push.length, 0);

  expectError(await f.post({ token: 'bob', body: { ...savedDraft, clientId: '44444444-4444-4444-8444-444444444444' } }), 403, 'NOT_PARTICIPANT');
});

test('200: creates a group POLL and updates votes via message-actions', async () => {
  const f = fixture();
  const actions = createMessageActionsHandler(f.getFirebase);
  const pollId = '55555555-5555-4555-8555-555555555555';
  const pollBody = {
    clientId: pollId,
    conversationId: 'group',
    type: 'POLL',
    poll: { question: 'Ăn gì trưa nay?', options: ['Phở', 'Cơm tấm', 'Bún bò'] },
  };
  // POLL is rejected in DIRECT rooms or with fewer than 2 options.
  expectError(await f.post({ body: { ...pollBody, conversationId: draft.conversationId, peerUserId: 'bob' } }), 400, 'INVALID_PAYLOAD');
  expectError(await f.post({ body: { ...pollBody, poll: { question: 'Q', options: ['Only one'] } } }), 400, 'INVALID_PAYLOAD');

  const created = await f.post({ body: pollBody });
  assert.equal(created.status, 200);
  const saved = f.documents.get(`conversations/group/messages/${pollId}`);
  assert.equal(saved.type, 'POLL');
  assert.equal(saved.text, 'Ăn gì trưa nay?');
  assert.deepEqual(saved.poll, { question: 'Ăn gì trưa nay?', options: ['Phở', 'Cơm tấm', 'Bún bò'], votes: {} });

  const vote = (token, text, operationId, expectedVersion = 0) => f.post({
    handler: actions, token,
    body: { id: 'group', clientId: pollId, operationId, action: 'vote', expectedVersion, text },
  });
  assert.equal((await vote('bob', '1', 'op-vote-1')).status, 200);
  assert.deepEqual(f.documents.get(`conversations/group/messages/${pollId}`).poll.votes, { bob: 1 });

  assert.equal((await vote('bob', '0', 'op-vote-2', 1)).status, 200);
  assert.deepEqual(f.documents.get(`conversations/group/messages/${pollId}`).poll.votes, { bob: 0 });

  assert.equal((await vote('bob', '', 'op-vote-3', 2)).status, 200);
  assert.deepEqual(f.documents.get(`conversations/group/messages/${pollId}`).poll.votes, {});

  assert.equal((await vote('bob', '9', 'op-vote-bad', 3)).status, 400);
});

test('200: admin manages group invite codes and users join by code', async () => {
  const f = fixture();
  f.documents.get('conversations/group').adminIds = ['alice'];
  f.documents.set('users/outsider', { uid: 'outsider', displayName: 'Outsider', phone: '0900000099' });
  const groups = createGroupsHandler(f.getFirebase);
  const post = (token, body) => f.post({ handler: groups, token, body });

  expectError(await post('bob', { id: 'group', action: 'invite' }), 403, 'GROUP_FORBIDDEN');
  const firstInvite = await post('alice', { id: 'group', action: 'invite' });
  assert.equal(firstInvite.status, 200);
  assert.match(firstInvite.body.inviteCode, /^[A-Z2-9]{8}$/);
  assert.equal((await post('alice', { id: 'group', action: 'invite' })).body.inviteCode, firstInvite.body.inviteCode);

  const joined = await post('outsider', { action: 'join', code: firstInvite.body.inviteCode });
  assert.equal(joined.status, 200);
  assert.equal(joined.body.id, 'group');
  assert.equal(f.documents.get('conversations/group').participantIds.includes('outsider'), true);
  // Idempotent rejoin
  assert.equal((await post('outsider', { action: 'join', code: firstInvite.body.inviteCode })).status, 200);

  const rotated = await post('alice', { id: 'group', action: 'revokeInvite' });
  assert.equal(rotated.status, 200);
  assert.notEqual(rotated.body.inviteCode, firstInvite.body.inviteCode);
  expectError(await post('outsider', { action: 'join', code: firstInvite.body.inviteCode }), 403, 'GROUP_FORBIDDEN');
});
