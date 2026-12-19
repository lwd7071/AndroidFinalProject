import assert from 'node:assert/strict';
import { Readable } from 'node:stream';
import { test } from 'node:test';
import { createSafetyHandler } from '../lib/safety.js';
import { createMessageHandler } from '../lib/messages.js';
import { createGroupsHandler } from '../lib/groups.js';
import { checkRateLimit } from '../lib/rate-limit.js';

const serverTimestamp = Symbol('serverTimestamp');
const savedAt = { toMillis: () => 1760000000123, isEqual: v => v === savedAt };

function createFixture(initialDocs = {}) {
  const documents = new Map(Object.entries({
    'users/alice': { uid: 'alice', displayName: 'Alice' },
    'users/bob': { uid: 'bob', displayName: 'Bob' },
    'users/carol': { uid: 'carol', displayName: 'Carol' },
    'users/alice/contacts/bob': { contactUid: 'bob' },
    'users/alice/contacts/carol': { contactUid: 'carol' },
    ...initialDocs,
  }));
  let autoId = 0;

  function snapshot(path) {
    const data = documents.get(path);
    return {
      id: path.split('/').at(-1),
      exists: documents.has(path),
      data: () => data,
      ref: { path },
      get: field => field.split('.').reduce((item, key) => item?.[key], data),
    };
  }

  function collection(path) {
    return {
      doc(id) {
        const docId = id ?? `auto_${++autoId}`;
        const docPath = `${path}/${docId}`;
        return {
          id: docId,
          path: docPath,
          get: async () => snapshot(docPath),
          collection: name => collection(`${docPath}/${name}`),
        };
      },
      async get() {
        const prefix = `${path}/`;
        return {
          docs: [...documents.keys()]
            .filter(k => k.startsWith(prefix) && !k.slice(prefix.length).includes('/'))
            .map(snapshot),
        };
      },
    };
  }

  const db = {
    collection,
    async runTransaction(operation) {
      const staged = [];
      const tx = {
        async get(ref) {
          assert.equal(staged.length, 0, 'Firestore requires reads before writes');
          return snapshot(ref.path);
        },
        async getAll(...refs) {
          assert.equal(staged.length, 0, 'Firestore requires reads before writes');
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
        set(ref, value, opts) {
          const prev = opts?.merge ? documents.get(ref.path) : {};
          staged.push({ path: ref.path, value: { ...prev, ...value } });
        },
        delete(ref) {
          staged.push({ path: ref.path, deleted: true });
        },
      };
      const result = await operation(tx);
      for (const { path, value, deleted } of staged) {
        if (deleted) documents.delete(path);
        else documents.set(path, Object.fromEntries(
          Object.entries(value).map(([k, v]) => [k, v === serverTimestamp ? savedAt : v])
        ));
      }
      return result;
    },
  };

  return {
    documents,
    getFirebase: () => ({
      auth: {
        async verifyIdToken(token, checkRevoked) {
          assert.equal(checkRevoked, true);
          return { uid: token };
        },
      },
      db,
      serverTimestamp: () => serverTimestamp,
      messaging: () => ({ sendEachForMulticast: async () => ({ failureCount: 0, responses: [] }) }),
    }),
  };
}

async function invoke(handler, { method = 'POST', token = 'alice', body } = {}) {
  const req = Readable.from(body === undefined ? [] : [Buffer.from(JSON.stringify(body))]);
  req.method = method;
  req.headers = { 'content-type': 'application/json' };
  if (token) req.headers.authorization = `Bearer ${token}`;
  const headers = {};
  let status = null;
  let parsed = null;
  const res = {
    setHeader(k, v) { headers[k.toLowerCase()] = v; },
    writeHead(code, extra) {
      status = code;
      if (extra) for (const [k, v] of Object.entries(extra)) headers[k.toLowerCase()] = v;
    },
    end(raw) { parsed = raw ? JSON.parse(raw) : null; },
  };
  await handler(req, res);
  return { status, headers, body: parsed };
}

test('safety API blocks and unblocks symmetrically and rejects self-block', async () => {
  const { documents, getFirebase } = createFixture();
  const handler = createSafetyHandler(getFirebase);

  const selfBlock = await invoke(handler, { token: 'alice', body: { action: 'block', targetUid: 'alice' } });
  assert.equal(selfBlock.status, 400);

  const blockRes = await invoke(handler, { token: 'alice', body: { action: 'block', targetUid: 'bob' } });
  assert.equal(blockRes.status, 200);
  assert.equal(documents.has('users/alice/blocked/bob'), true);
  assert.equal(documents.has('users/bob/blockedBy/alice'), true);

  const unblockRes = await invoke(handler, { token: 'alice', body: { action: 'unblock', targetUid: 'bob' } });
  assert.equal(unblockRes.status, 200);
  assert.equal(documents.has('users/alice/blocked/bob'), false);
  assert.equal(documents.has('users/bob/blockedBy/alice'), false);
});

test('safety API records user reports with reason validation and rate limiting', async () => {
  const { documents, getFirebase } = createFixture();
  let current = 10_000;
  const handler = createSafetyHandler(getFirebase, { now: () => current, rateLimiter: checkRateLimit });

  const invalid = await invoke(handler, { token: 'alice', body: { action: 'report', targetUid: 'bob', reason: 'UNKNOWN' } });
  assert.equal(invalid.status, 400);

  for (let i = 0; i < 5; i++) {
    const ok = await invoke(handler, {
      token: 'alice',
      body: { action: 'report', targetUid: 'bob', reason: 'SPAM', details: 'Spam links' },
    });
    assert.equal(ok.status, 200);
  }
  const reportDocs = [...documents.keys()].filter(k => k.startsWith('reports/'));
  assert.equal(reportDocs.length, 5);

  const limited = await invoke(handler, {
    token: 'alice',
    body: { action: 'report', targetUid: 'bob', reason: 'SPAM' },
  });
  assert.equal(limited.status, 429);
  assert.equal(limited.body.code, 'RATE_LIMITED');
  assert.ok(Number(limited.headers['retry-after']) >= 1);
});

test('messages API rejects direct messages between blocked users in both directions', async () => {
  const { getFirebase } = createFixture({
    'users/alice/blocked/bob': { targetUid: 'bob' },
    'users/bob/blockedBy/alice': { uid: 'alice' },
  });
  const handler = createMessageHandler(getFirebase, { warn() {}, error() {} });

  const fromBlocker = await invoke(handler, {
    token: 'alice',
    body: {
      conversationId: 'direct_alice_bob',
      clientId: 'd9428888-122b-4f1a-b6be-8a5f9a83c111',
      peerUserId: 'bob',
      type: 'TEXT',
      text: 'Hello',
    },
  });
  assert.equal(fromBlocker.status, 403);
  assert.equal(fromBlocker.body.code, 'USER_BLOCKED');

  const fromBlocked = await invoke(handler, {
    token: 'bob',
    body: {
      conversationId: 'direct_alice_bob',
      clientId: 'd9428888-122b-4f1a-b6be-8a5f9a83c112',
      peerUserId: 'alice',
      type: 'TEXT',
      text: 'Hi back',
    },
  });
  assert.equal(fromBlocked.status, 403);
  assert.equal(fromBlocked.body.code, 'USER_BLOCKED');
});

test('groups API blocks adding blocked users and enforces CONTACTS_ONLY group invite privacy', async () => {
  const { getFirebase } = createFixture({
    'users/alice/blocked/bob': { targetUid: 'bob' },
    'users/bob/blockedBy/alice': { uid: 'alice' },
    'users/carol/settings/privacy': { groupInvitePolicy: 'CONTACTS_ONLY' },
  });
  const handler = createGroupsHandler(getFirebase);

  const blockedAdd = await invoke(handler, {
    token: 'alice',
    body: { id: 'group_1', action: 'create', title: 'Test', members: ['bob', 'carol'] },
  });
  assert.equal(blockedAdd.status, 403);
  assert.equal(blockedAdd.body.code, 'USER_BLOCKED');

  // Unblock bob, but carol has CONTACTS_ONLY and does not have alice in contacts
  const { getFirebase: getFirebase2 } = createFixture({
    'users/carol/settings/privacy': { groupInvitePolicy: 'CONTACTS_ONLY' },
  });
  const handler2 = createGroupsHandler(getFirebase2);
  const privacyDenied = await invoke(handler2, {
    token: 'alice',
    body: { id: 'group_2', action: 'create', title: 'Test', members: ['bob', 'carol'] },
  });
  assert.equal(privacyDenied.status, 403);
  assert.equal(privacyDenied.body.code, 'PRIVACY_RESTRICTED');
});
