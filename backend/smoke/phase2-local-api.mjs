import { createServer } from 'node:http';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { doc, runTransaction, Timestamp } from 'firebase/firestore';

const projectId = 'demo-android-final-project';
const fixtureEmails = new Set(['phase2-sync@example.test', 'phase2-peer@example.test']);
const fixtureRoom = 'phase2-fixture-room';
const emulator = await initializeTestEnvironment({ projectId, firestore: { host: '127.0.0.1', port: 8080 } });

async function authenticatedUser(request) {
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
  return account && fixtureEmails.has(account.email) ? account.localId : null;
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

const server = createServer(async (request, response) => {
  try {
    if (request.method !== 'POST' || !['/api/messages', '/fixture/incoming'].includes(request.url)) {
      response.writeHead(404).end();
      return;
    }
    const uid = await authenticatedUser(request);
    if (!uid) { response.writeHead(401).end(); return; }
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
