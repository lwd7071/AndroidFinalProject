import assert from 'node:assert/strict';
import { Readable } from 'node:stream';
import { test } from 'node:test';
import { createUserSearchHandler } from '../lib/user-search.js';

function createFixture(initialDocs = {}) {
  const documents = new Map(Object.entries(initialDocs));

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

  function queryChain(path, filters = {}) {
    return {
      orderBy(field) { return queryChain(path, { ...filters, orderBy: field }); },
      startAt(val) { return queryChain(path, { ...filters, startAt: val }); },
      endAt(val) { return queryChain(path, { ...filters, endAt: val }); },
      limit(n) { return queryChain(path, { ...filters, limit: n }); },
      async get() {
        const prefix = `${path}/`;
        let entries = [...documents.entries()]
          .filter(([key]) => key.startsWith(prefix) && !key.slice(prefix.length).includes('/'));
        if (filters.orderBy) {
          const field = filters.orderBy;
          entries = entries
            .filter(([, value]) => typeof value?.[field] === 'string')
            .filter(([, value]) => (!filters.startAt || value[field] >= filters.startAt)
              && (!filters.endAt || value[field] <= filters.endAt))
            .sort(([, a], [, b]) => a[field].localeCompare(b[field]));
        }
        if (filters.limit) entries = entries.slice(0, filters.limit);
        return { docs: entries.map(([key]) => snapshot(key)) };
      },
    };
  }

  function collection(path) {
    return {
      ...queryChain(path),
      doc(id) {
        const docPath = `${path}/${id}`;
        return {
          path: docPath,
          get: async () => snapshot(docPath),
          collection: name => collection(`${docPath}/${name}`),
        };
      },
    };
  }

  const db = {
    collection,
    async runTransaction(operation) {
      const staged = [];
      const tx = {
        async get(ref) { return snapshot(ref.path); },
        set(ref, value, opts) {
          const prev = opts?.merge ? documents.get(ref.path) : {};
          staged.push({ path: ref.path, value: { ...prev, ...value } });
        },
      };
      const result = await operation(tx);
      for (const { path, value } of staged) documents.set(path, value);
      return result;
    },
  };

  return {
    documents,
    getFirebase: () => ({
      auth: {
        async verifyIdToken(token, checkRevoked) {
          assert.equal(checkRevoked, true);
          if (token === 'invalid') throw Object.assign(new Error('Invalid'), { code: 'auth/invalid-id-token' });
          return { uid: token };
        },
      },
      db,
    }),
  };
}

async function invoke(handler, { method = 'POST', token = 'alice', body = { query: 'an' } } = {}) {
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

test('user-search rejects non-POST, unauthenticated, and invalid query payloads', async () => {
  const { getFirebase } = createFixture();
  const handler = createUserSearchHandler(getFirebase);

  const methodRes = await invoke(handler, { method: 'GET' });
  assert.equal(methodRes.status, 405);
  assert.equal(methodRes.headers.allow, 'POST');
  assert.equal(methodRes.body.code, 'METHOD_NOT_ALLOWED');

  const unauthRes = await invoke(handler, { token: null });
  assert.equal(unauthRes.status, 401);
  assert.equal(unauthRes.body.code, 'UNAUTHENTICATED');

  const emptyRes = await invoke(handler, { body: { query: '   ' } });
  assert.equal(emptyRes.status, 400);
  assert.equal(emptyRes.body.code, 'INVALID_PAYLOAD');

  const longRes = await invoke(handler, { body: { query: 'a'.repeat(61) } });
  assert.equal(longRes.status, 400);
});

test('user-search filters self, hidden privacy, blocked pairs, and strips phone numbers', async () => {
  const { getFirebase } = createFixture({
    'users/alice': { uid: 'alice', displayName: 'An Alice', displayNameLower: 'an alice', phone: '0900000001' },
    'users/bob': { uid: 'bob', displayName: 'An Bob', displayNameLower: 'an bob', phone: '0900000002', avatarUrl: 'https://img/bob.png' },
    'users/carol': { uid: 'carol', displayName: 'An Carol', displayNameLower: 'an carol', phone: '0900000003' },
    'users/carol/settings/privacy': { discoverableByName: false },
    'users/dave': { uid: 'dave', displayName: 'An Dave', displayNameLower: 'an dave', phone: '0900000004' },
    'users/alice/blocked/dave': { targetUid: 'dave' },
    'users/eve': { uid: 'eve', displayName: 'An Eve', displayNameLower: 'an eve', phone: '0900000005' },
    'users/alice/blockedBy/eve': { uid: 'eve' },
    'users/frank': { uid: 'frank', displayName: 'Binh Frank', displayNameLower: 'binh frank', phone: '0900000006' },
  });
  const handler = createUserSearchHandler(getFirebase);

  const res = await invoke(handler, { token: 'alice', body: { query: 'An' } });
  assert.equal(res.status, 200);
  assert.deepEqual(res.body.users, [
    { uid: 'bob', displayName: 'An Bob', avatarUrl: 'https://img/bob.png' },
  ]);
  assert.equal('phone' in res.body.users[0], false);
});
