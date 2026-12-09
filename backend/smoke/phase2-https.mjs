import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';

const project = 'android-final-project-211ad';
const endpoint = new URL(required('TV4_API_BASE_URL'));
assert.ok(endpoint.protocol === 'https:' && endpoint.hostname.endsWith('.vercel.app')
  && endpoint.pathname === '/' && !endpoint.port && !endpoint.username && !endpoint.password
  && !endpoint.search && !endpoint.hash, 'TV4_API_BASE_URL must be the verified HTTPS Vercel origin.');

const tokens = ['SENDER', 'RECIPIENT', 'OUTSIDER'].map(role => required(`TV4_${role}_ID_TOKEN`));
const [sender, recipient, outsider] = tokens.map(token => {
  let claims;
  try {
    claims = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString());
  } catch {
    throw new Error('Use Firebase ID tokens from the test project.');
  }
  assert.ok(claims.aud === project && claims.iss === `https://securetoken.google.com/${project}`
    && typeof claims.sub === 'string' && claims.sub && claims.exp > Date.now() / 1000,
  'Firebase ID token is expired or belongs to another project.');
  return claims.sub;
});
assert.equal(new Set([sender, recipient, outsider]).size, 3, 'Use three distinct test accounts.');
const group = required('TV4_GROUP_ID');
const base = `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents/conversations/${encodeURIComponent(group)}`;

function required(name) {
  const value = process.env[name]?.trim();
  if (!value) throw new Error(`Missing environment variable ${name}.`);
  return value;
}

async function request(label, url, token, payload) {
  const headers = { Accept: 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (payload) headers['Content-Type'] = 'application/json';
  const response = await fetch(url, {
    method: payload ? 'POST' : 'GET', headers,
    body: payload && JSON.stringify(payload), redirect: 'manual', signal: AbortSignal.timeout(15_000),
  });
  if (!response.headers.get('content-type')?.includes('application/json')) {
    throw new Error(`${label}: HTTP ${response.status} from the gateway; expected JSON. Check the URL and Vercel access.`);
  }
  return { status: response.status, body: await response.json() };
}

const api = new URL('/api/messages', endpoint);
const missing = await request('Vercel authentication smoke', api, null, {});
assert.equal(missing.status, 401);
assert.equal(missing.body.code, 'UNAUTHENTICATED');
console.log('PASS HTTPS: endpoint returned 401 UNAUTHENTICATED without a Firebase token.');

const membership = await request('Read test group as sender', base, tokens[0]);
assert.equal(membership.status, 200);
assert.equal(membership.body.fields?.type?.stringValue, 'GROUP');
const members = membership.body.fields?.participantIds?.arrayValue?.values?.map(value => value.stringValue) ?? [];
assert.ok(members.includes(sender) && members.includes(recipient) && !members.includes(outsider),
  'Use a dedicated test GROUP with the sender and recipient inside and the outsider outside.');

const payload = { conversationId: group, clientId: randomUUID(), type: 'TEXT', text: 'TV4 HTTPS smoke' };
const denied = await request('Outsider sends to test group', api, tokens[2], payload);
assert.equal(denied.status, 403);
assert.equal(denied.body.code, 'NOT_PARTICIPANT');
console.log('PASS HTTPS: outsider received 403 NOT_PARTICIPANT.');

const first = await request('First send', api, tokens[0], payload);
assert.equal(first.status, 200);
assert.equal(first.body.created, true);
assert.equal(first.body.clientId, payload.clientId);
assert.equal(first.body.conversationId, group);
assert.ok(Number.isSafeInteger(first.body.createdAtEpochMs) && first.body.createdAtEpochMs > 0);

const again = await request('Replay the identical payload', api, tokens[0], payload);
assert.equal(again.status, 200);
assert.deepEqual(again.body, { ...first.body, created: false });

const query = await request('Query messages as recipient', `${base}:runQuery`, tokens[1], {
  structuredQuery: {
    from: [{ collectionId: 'messages' }],
    where: { fieldFilter: { field: { fieldPath: 'clientId' }, op: 'EQUAL', value: { stringValue: payload.clientId } } },
  },
});
assert.equal(query.status, 200);
const matched = query.body.flatMap(result => result.document ? [result.document] : []);
assert.equal(matched.length, 1);
assert.ok(matched[0].name.endsWith(`/messages/${payload.clientId}`));
assert.equal(matched[0].fields?.senderId?.stringValue, sender);
assert.equal(Date.parse(matched[0].fields?.createdAt?.timestampValue), first.body.createdAtEpochMs);
const hidden = await request('Read message as outsider', `${base}/messages/${payload.clientId}`, tokens[2]);
assert.equal(hidden.status, 403);
assert.equal(hidden.body.error?.status, 'PERMISSION_DENIED');
console.log(`PASS HTTPS and Firestore: one message for ${payload.clientId}; recipient reads it, outsider cannot.`);
console.log('Check Android notification receipt on the test devices for the same message; HTTPS does not prove FCM delivery.');
