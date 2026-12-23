import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';
import { createCallsHandler } from '../lib/calls.js';
import { createGroupsHandler } from '../lib/groups.js';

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
    const app = initializeApp({ projectId: 'demo-calls-integration' }, `calls-${suffix}`);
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

test('group calls authorize members, reserve only eight seats and allow late joins after a departure',
  { skip: !process.env.FIRESTORE_EMULATOR_HOST }, async () => {
    const conversationId = randomUUID();
    const members = Array.from({ length: 10 }, (_, i) => `${conversationId}-${i}`);
    const app = initializeApp({ projectId: 'demo-calls-integration' }, `group-calls-${conversationId}`);
    const db = getFirestore(app);
    await db.collection('conversations').doc(conversationId).set({ type: 'GROUP', participantIds: members, title: 'QA' });
    await db.collection('users').doc(members[1]).collection('devices').doc('phone').set({ fcmToken: 'phone-1' });
    const pushed = [];
    const admitted = [];
    let available = true;
    const handler = createCallsHandler(() => ({
      db, auth: { async verifyIdToken(uid) { return { uid }; } },
      messaging: () => ({ async sendEachForMulticast(message) { pushed.push(message); } }),
    }), { logger: { error() {} }, groupProvider: { url: 'wss://example.test', async admit(room, uid) {
      if (!available) throw new Error('provider unavailable');
      admitted.push({ room, uid });
      return 'room-token';
    } } });
    async function send(uid, action, callId) {
      const reply = response();
      await handler({ method: 'POST', headers: { authorization: `Bearer ${uid}`,
        'content-type': 'application/json' }, body: { action, conversationId, callId } }, reply);
      return reply;
    }

    assert.equal((await send('outsider', 'groupJoin')).status, 403);
    available = false;
    assert.equal((await send(members[0], 'groupJoin')).status, 503);
    assert.equal((await db.collection('activeCalls').doc(members[0]).get()).exists, false);
    available = true;
    const start = await send(members[0], 'groupJoin');
    assert.equal(start.status, 200);
    const { callId } = start.body;
    assert.equal(pushed.length, 1);
    assert.deepEqual(pushed[0].data, { type: 'GROUP_CALL', conversationId, callId });
    assert.equal((await send(members[1], 'groupInvite', callId)).status, 200);
    assert.equal((await send(members[1], 'groupDecline', callId)).status, 200);
    assert.equal((await send(members[1], 'groupInvite', callId)).body.code, 'EXPIRED');
    for (const member of members.slice(2, 8)) {
      assert.equal((await send(member, 'groupJoin', callId)).status, 200);
    }
    const contenders = await Promise.all(members.slice(8).map(member => send(member, 'groupJoin', callId)));
    assert.deepEqual(contenders.map(result => result.status).sort(), [200, 409]);
    assert.equal(contenders.find(result => result.status === 409).body.code, 'GROUP_CALL_FULL');
    assert.equal(admitted.length, 8);
    assert.equal((await send(members[0], 'groupHeartbeat', callId)).status, 200);
    assert.equal((await send(members[0], 'groupLeave', callId)).status, 200);
    assert.equal((await send(members[1], 'groupJoin')).body.callId, callId);
    assert.equal(pushed.length, 1);
    await db.collection('conversations').doc(conversationId).update({ participantIds: members.slice(2) });
    assert.equal((await send(members[1], 'groupHeartbeat', callId)).status, 403);
  });

test('removing or leaving a group revokes media access, including an in-flight admission',
  { skip: !process.env.FIRESTORE_EMULATOR_HOST }, async () => {
    const conversationId = randomUUID();
    const [admin, removed, leaving] = ['admin', 'removed', 'leaving'];
    const app = initializeApp({ projectId: 'demo-calls-integration' }, `revoke-${conversationId}`);
    const db = getFirestore(app);
    const conversation = db.collection('conversations').doc(conversationId);
    await conversation.set({ type: 'GROUP', participantIds: [admin, removed, leaving], adminIds: [admin] });
    const admissionStarted = Promise.withResolvers();
    const releaseAdmission = Promise.withResolvers();
    const disconnectStarted = Promise.withResolvers();
    const finishDisconnect = Promise.withResolvers();
    const callerAdmissionStarted = Promise.withResolvers();
    const finishCallerAdmission = Promise.withResolvers();
    const disconnected = [];
    const pushed = [];
    let allowDisconnect = false;
    const groupProvider = {
      url: 'wss://example.test',
      async admit(room, uid) {
        if (uid === removed) {
          admissionStarted.resolve();
          await releaseAdmission.promise;
        } else if (uid === 'late-caller') {
          callerAdmissionStarted.resolve();
          await finishCallerAdmission.promise;
        }
        return 'room-token';
      },
      async disconnect(room, uid) {
        if (!allowDisconnect) throw new Error('provider unavailable');
        disconnected.push({ room, uid });
        if (uid === removed) {
          disconnectStarted.resolve();
          await finishDisconnect.promise;
        }
      },
    };
    const getFirebase = () => ({
      db, auth: { async verifyIdToken(uid) { return { uid }; } },
      messaging: () => ({ async sendEachForMulticast(message) { pushed.push(message); } }),
    });
    const calls = createCallsHandler(getFirebase, { groupProvider });
    const groups = createGroupsHandler(getFirebase, { groupProvider });
    async function send(handler, uid, body) {
      const reply = response();
      await handler({ method: 'POST', headers: { authorization: `Bearer ${uid}`,
        'content-type': 'application/json' }, body }, reply);
      return reply;
    }
    const start = await send(calls, admin, { action: 'groupJoin', conversationId });
    assert.equal(start.status, 200);
    const { callId } = start.body;
    const join = { action: 'groupJoin', conversationId, callId };
    assert.equal((await send(calls, leaving, join)).status, 200);
    const concurrentJoin = send(calls, removed, join);
    await Promise.race([admissionStarted.promise, concurrentJoin.then(() => assert.fail('admission did not start'))]);
    try {
      const remove = { action: 'remove', id: conversationId, member: removed };
      assert.equal((await send(groups, leaving, remove)).status, 403);
      assert.equal((await send(groups, admin, remove)).status, 503);
      assert.deepEqual((await conversation.get()).get('participantIds'), [admin, removed, leaving]);
      assert.equal((await send(calls, removed, join)).body.code, 'REVOCATION_PENDING');
      allowDisconnect = true;
      const retry = send(groups, admin, remove);
      await Promise.race([disconnectStarted.promise, retry.then(() => assert.fail('disconnect did not start'))]);
      try {
        assert.equal((await send(groups, admin, remove)).status, 503);
        assert.deepEqual((await conversation.get()).get('participantIds'), [admin, removed, leaving]);
      } finally {
        finishDisconnect.resolve();
      }
      assert.deepEqual((await retry).body, { id: conversationId });
      assert.deepEqual((await conversation.get()).get('participantIds'), [admin, leaving]);
      assert.deepEqual(disconnected, [{ room: callId, uid: removed }]);
      assert.equal((await db.collection('activeCalls').doc(removed).get()).exists, false);
    } finally {
      releaseAdmission.resolve();
    }
    const late = await concurrentJoin;
    assert.equal(late.status, 403);
    assert.deepEqual(late.body, { code: 'NOT_PARTICIPANT' });

    const leave = { action: 'leave', id: conversationId };
    allowDisconnect = false;
    assert.equal((await send(groups, leaving, leave)).status, 503);
    assert.deepEqual((await conversation.get()).get('participantIds'), [admin, leaving]);
    allowDisconnect = true;
    assert.deepEqual((await send(groups, leaving, leave)).body, { id: conversationId });
    assert.deepEqual(disconnected, [{ room: callId, uid: removed }, { room: callId, uid: leaving }]);
    assert.equal((await send(calls, leaving, { ...join, action: 'groupHeartbeat' })).status, 403);
    assert.equal((await send(calls, admin, { ...join, action: 'groupHeartbeat' })).status, 200);

    const caller = 'late-caller';
    const newGroup = randomUUID();
    await db.collection('conversations').doc(newGroup).set({ type: 'GROUP', participantIds: [admin, caller], adminIds: [admin] });
    await db.collection('users').doc(admin).collection('devices').doc(conversationId).set({ fcmToken: newGroup });
    const lateStart = send(calls, caller, { action: 'groupJoin', conversationId: newGroup });
    await Promise.race([callerAdmissionStarted.promise, lateStart.then(() => assert.fail('caller admission did not start'))]);
    try {
      assert.equal((await send(groups, admin, { action: 'remove', id: newGroup, member: caller })).status, 200);
    } finally {
      finishCallerAdmission.resolve();
    }
    assert.equal((await lateStart).status, 403);
    assert.equal(pushed.length, 0);
  });
