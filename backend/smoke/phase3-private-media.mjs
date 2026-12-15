import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';

function required(name) {
  const value = process.env[name]?.trim();
  assert.ok(value, 'Missing ' + name);
  return value;
}

const origin = new URL(required('TV4_API_BASE_URL'));
assert.ok(origin.protocol === 'https:' && origin.hostname.endsWith('.vercel.app') && origin.pathname === '/'
  && !origin.username && !origin.password && !origin.search && !origin.hash);
const group = required('TV4_GROUP_ID');
const [sender, recipient, outsider] = ['SENDER', 'RECIPIENT', 'OUTSIDER'].map(
  role => required('TV4_' + role + '_ID_TOKEN'));
assert.equal(new Set([sender, recipient, outsider]).size, 3, 'Use three dedicated test accounts');

async function call(path, token, body) {
  return fetch(new URL(path, origin), {
    method: body ? 'POST' : 'GET', redirect: 'error', signal: AbortSignal.timeout(25_000),
    headers: { Authorization: 'Bearer ' + token, ...(body ? {
      'Content-Type': 'application/json', 'X-Convo-Media': '1',
    } : {}) },
    body: body && JSON.stringify(body),
  });
}

const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGOQr9gHAAIPAVaHsE1XAAAAAElFTkSuQmCC', 'base64');
for (const [type, fileName, bytes] of [
  ['IMAGE', 'tv4-smoke.png', png],
  ['FILE', 'tv4-smoke.txt', Buffer.from('Convo private media smoke\n')],
]) {
  const clientId = randomUUID();
  const payload = { conversationId: group, clientId, type, fileName, content: bytes.toString('base64') };
  const deniedSend = await call('/api/messages', outsider, payload);
  assert.equal(deniedSend.status, 403, type + ' outsider send');
  const send = await call('/api/messages', sender, payload);
  assert.equal(send.status, 200, type + ' send');
  const receipt = await send.json();
  assert.equal(receipt.created, true);
  const again = await call('/api/messages', sender, payload);
  assert.equal(again.status, 200, type + ' retry');
  assert.deepEqual(await again.json(), { ...receipt, created: false });
  const path = '/api/chat-media?' + new URLSearchParams({ id: group, clientId });
  const download = await call(path, recipient);
  assert.equal(download.status, 200, type + ' recipient download');
  assert.equal(download.headers.get('cache-control'), 'private, no-store');
  assert.deepEqual(Buffer.from(await download.arrayBuffer()), bytes);
  const deniedDownload = await call(path, outsider);
  assert.equal(deniedDownload.status, 403, type + ' outsider download');
  console.log('PASS ' + type + ' send, retry, authorized bytes and outsider denial');
  if (type === 'IMAGE') await new Promise(resolve => setTimeout(resolve, 3100));
}
