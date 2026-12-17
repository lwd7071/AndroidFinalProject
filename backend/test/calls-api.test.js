import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { test } from 'node:test';
import { createCallsHandler } from '../lib/calls.js';

function response() {
  return {
    status: null,
    writeHead(status) { this.status = status; },
    end(body) { this.body = JSON.parse(body); },
  };
}

const firebase = { auth: { async verifyIdToken() { return { uid: 'caller' }; } } };

test('call API requires a Firebase ID token', async () => {
  const reply = response();
  await createCallsHandler(() => firebase)(
    { method: 'POST', headers: {}, body: { action: 'ice' } }, reply);
  assert.equal(reply.status, 401);
  assert.equal(reply.body.code, 'UNAUTHENTICATED');
});

test('TURN credential is scoped to the authenticated UID and expires', async () => {
  const previousUrl = process.env.TURN_URL;
  const previousSecret = process.env.TURN_SECRET;
  process.env.TURN_URL = 'turns:turn.example.test:5349';
  process.env.TURN_SECRET = 'fixture-secret';
  try {
    const reply = response();
    await createCallsHandler(() => firebase)(
      { method: 'POST', headers: { authorization: 'Bearer fixture', 'content-type': 'application/json' },
        body: { action: 'ice' } }, reply);
    assert.equal(reply.status, 200);
    assert.equal(reply.body.urls[0], process.env.TURN_URL);
    assert.match(reply.body.username, /^\d+:caller$/);
    assert.equal(reply.body.credential,
      createHmac('sha1', process.env.TURN_SECRET).update(reply.body.username).digest('base64'));
    const expiresAt = Number(reply.body.username.split(':')[0]);
    assert.ok(expiresAt > Date.now() / 1000 && expiresAt <= Date.now() / 1000 + 3601);
  } finally {
    if (previousUrl == null) delete process.env.TURN_URL;
    else process.env.TURN_URL = previousUrl;
    if (previousSecret == null) delete process.env.TURN_SECRET;
    else process.env.TURN_SECRET = previousSecret;
  }
});

test('Metered ICE is fetched server-side without disclosing its API key', async () => {
  const previousDomain = process.env.METERED_DOMAIN;
  const previousKey = process.env.METERED_TURN_API_KEY;
  process.env.METERED_DOMAIN = 'convo-test.metered.live';
  process.env.METERED_TURN_API_KEY = 'server-only-fixture';
  let requested;
  try {
    const reply = response();
    await createCallsHandler(() => firebase, {
      fetcher: async url => {
        requested = String(url);
        return { ok: true, async json() {
          return [{ urls: 'turn:relay.example.test:443', username: 'short-lived', credential: 'relay-password' }];
        } };
      },
    })({ method: 'POST', headers: { authorization: 'Bearer fixture', 'content-type': 'application/json' },
      body: { action: 'ice' } }, reply);
    assert.equal(reply.status, 200);
    assert.match(requested, /server-only-fixture/);
    assert.equal(reply.body.iceServers[0].username, 'short-lived');
    assert.doesNotMatch(JSON.stringify(reply.body), /server-only-fixture/);
  } finally {
    if (previousDomain == null) delete process.env.METERED_DOMAIN;
    else process.env.METERED_DOMAIN = previousDomain;
    if (previousKey == null) delete process.env.METERED_TURN_API_KEY;
    else process.env.METERED_TURN_API_KEY = previousKey;
  }
});

test('ending a call releases both busy locks in a valid Firestore transaction', async () => {
  const deleted = [];
  let wrote = false;
  const row = values => ({ exists: true, get: key => values[key] });
  const database = {
    collection: name => ({ doc: id => ({ path: `${name}/${id}` }) }),
    runTransaction: async callback => callback({
      get: async ref => {
        assert.equal(wrote, false, 'all transaction reads must precede writes');
        if (ref.path === 'calls/test-call') return row({ callerUid: 'caller', recipientUid: 'peer', state: 'ACTIVE' });
        return row({ callId: 'test-call' });
      },
      update: () => { wrote = true; },
      delete: ref => { wrote = true; deleted.push(ref.path); },
    }),
  };
  const reply = response();
  await createCallsHandler(() => ({ ...firebase, db: database }))({
    method: 'POST', headers: { authorization: 'Bearer fixture', 'content-type': 'application/json' },
    body: { action: 'end', callId: 'test-call' },
  }, reply);
  assert.equal(reply.status, 200);
  assert.deepEqual(deleted, ['activeCalls/caller', 'activeCalls/peer']);
});
