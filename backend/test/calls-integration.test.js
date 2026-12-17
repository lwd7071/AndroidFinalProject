import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';
import { createCallsHandler } from '../lib/calls.js';

function response() {
  return {
    status: null,
    writeHead(status) { this.status = status; },
    end(body) { this.body = JSON.parse(body); },
  };
}

test('call lifecycle serializes busy locks and releases them on end',
  { skip: !process.env.FIRESTORE_EMULATOR_HOST }, async () => {
    const suffix = randomUUID().slice(0, 8);
    const caller = `call-a-${suffix}`;
    const recipient = `call-b-${suffix}`;
    const roomId = `direct_${[caller, recipient].sort().join('_')}`;
    const app = initializeApp({ projectId: 'demo-android-final-project' }, `calls-${suffix}`);
    const db = getFirestore(app);
    await Promise.all([
      db.collection('users').doc(caller).set({ uid: caller }),
      db.collection('users').doc(recipient).set({ uid: recipient }),
      db.collection('conversations').doc(roomId).set({ type: 'DIRECT', participantIds: [caller, recipient] }),
    ]);
    const handler = createCallsHandler(() => ({
      db, auth: { async verifyIdToken(token) { return { uid: token }; } },
      messaging: () => ({ async sendEachForMulticast() {} }),
    }));
    async function send(uid, body) {
      const reply = response();
      await handler({ method: 'POST', headers: { authorization: `Bearer ${uid}`,
        'content-type': 'application/json' }, body }, reply);
      return reply;
    }
    const started = await send(caller, { action: 'start', conversationId: roomId,
      recipientUid: recipient, kind: 'AUDIO' });
    assert.equal(started.status, 200);
    const callId = started.body.callId;
    const overlapping = await send(recipient, { action: 'start', conversationId: roomId,
      recipientUid: caller, kind: 'VIDEO' });
    assert.equal(overlapping.status, 409);
    assert.equal(overlapping.body.code, 'BUSY');
    assert.equal((await send(recipient, { action: 'answer', callId })).status, 200);
    assert.equal((await db.collection('calls').doc(callId).get()).get('state'), 'ACTIVE');
    assert.equal((await send(caller, { action: 'heartbeat', callId })).status, 200);
    const heartbeatLock = await db.collection('activeCalls').doc(caller).get();
    assert.ok(heartbeatLock.get('expiresAt').toMillis() > Date.now() + 60_000);
    assert.equal((await send(caller, { action: 'end', callId })).status, 200);
    assert.equal((await db.collection('activeCalls').doc(caller).get()).exists, false);
    assert.equal((await db.collection('activeCalls').doc(recipient).get()).exists, false);
    assert.equal((await send(caller, { action: 'start', conversationId: roomId,
      recipientUid: recipient, kind: 'VIDEO' })).status, 200);
  });
