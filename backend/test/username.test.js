import assert from 'node:assert/strict';
import test from 'node:test';
import { createUsernameHandler } from '../lib/username.js';

function fixture() {
  const rows = new Map();
  const user = { email: 'private@example.test', providerData: [{ providerId: 'password' }] };
  const tokenChecks = [];
  const minted = [];
  const limits = [];
  const handler = createUsernameHandler(() => ({
    db: {
      collection: path => ({
        doc: id => {
          const key = path + '/' + id;
          return { key, get: async () => ({ data: () => rows.get(key) }) };
        },
      }),
      runTransaction: operation => operation({
        get: ref => ref.get(),
        set: (ref, data) => rows.set(ref.key, data),
        delete: ref => rows.delete(ref.key),
      }),
    },
    auth: {
      getUser: async () => user,
      verifyIdToken: async (token, revoked) => {
        assert.equal(revoked, true);
        tokenChecks.push(token);
        return token === 'validated-password'
          ? { uid: user.verifiedUid ?? 'alice', firebase: { sign_in_provider: 'password' } }
          : { uid: token };
      },
      createCustomToken: async uid => {
        minted.push(uid);
        return 'custom-session';
      },
    },
  }), async (_firebase, limit) => {
    limits.push(limit.bucket);
    return { allowed: !limitBlocked };
  }, async (email, password) => {
    assert.equal(email, user.email);
    return password === 'correct' ? 'validated-password' : null;
  });
  let limitBlocked = false;
  return {
    user, minted, tokenChecks, limits, block: () => { limitBlocked = true; },
    async call(body, owner) {
      let status;
      let json;
      const response = {
        writeHead(code, headers) {
          status = code;
          assert.equal(headers['cache-control'], 'no-store');
        },
        end(data) { json = JSON.parse(data); },
      };
      await handler({
        method: 'POST',
        headers: { 'content-type': 'application/json', authorization: owner && 'Bearer ' + owner },
        body,
      }, response);
      return { status, json };
    },
  };
}

test('username ownership is private, case-insensitive, and can be updated', async () => {
  const f = fixture();
  assert.equal((await f.call({ action: 'read' })).status, 401);
  assert.equal((await f.call({ action: 'save', username: 'Al Ice' }, 'alice')).status, 400);
  assert.deepEqual(await f.call({ action: 'save', username: ' Alice_1 ' }, 'alice'),
    { status: 200, json: { username: 'alice_1' } });
  assert.equal((await f.call({ action: 'save', username: 'ALICE_1' }, 'bob')).status, 409);
  assert.equal((await f.call({ action: 'read' }, 'bob')).json.username, null);
  assert.equal((await f.call({ action: 'read' }, 'alice')).json.username, 'alice_1');
  assert.equal((await f.call({ action: 'save', username: 'Alice_2' }, 'alice')).status, 200);
  assert.equal((await f.call({ action: 'save', username: 'Alice_1' }, 'bob')).status, 200);
});

test('username sign-in rate limits requests and only mints for the verified UID', async () => {
  const f = fixture();
  await f.call({ action: 'save', username: 'Alice_1' }, 'alice');
  const wrong = await f.call({ action: 'signIn', username: 'alice_1', password: 'wrong' });
  assert.equal(wrong.status, 401);
  assert.deepEqual(await f.call({ action: 'signIn', username: 'missing', password: 'wrong' }), wrong);
  assert.deepEqual(f.limits, ['username_ip', 'username_name', 'username_ip', 'username_name']);
  assert.deepEqual(f.minted, []);
  assert.deepEqual(await f.call({ action: 'signIn', username: 'ALICE_1', password: 'correct' }),
    { status: 200, json: { customToken: 'custom-session' } });
  assert.deepEqual(f.minted, ['alice']);
  assert.equal(f.tokenChecks.at(-1), 'validated-password');
  f.user.verifiedUid = 'bob';
  assert.deepEqual(await f.call({ action: 'signIn', username: 'alice_1', password: 'correct' }), wrong);
  f.user.verifiedUid = 'alice';
  f.user.multiFactor = { enrolledFactors: [{}] };
  assert.deepEqual(await f.call({ action: 'signIn', username: 'alice_1', password: 'correct' }), wrong);
  f.block();
  assert.equal((await f.call({ action: 'signIn', username: 'alice_1', password: 'correct' })).status, 429);
  assert.deepEqual(f.minted, ['alice']);
});
