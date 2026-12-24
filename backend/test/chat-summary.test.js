import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { deleteApp, initializeApp } from 'firebase-admin/app';
import { FieldPath, getFirestore, Timestamp } from 'firebase-admin/firestore';
import handleSearch from '../api/message-search.js';
import { createChatSummaryHandler } from '../lib/chat-summary.js';
import { conversationPreference } from '../lib/conversation-preferences.js';

test('Vercel routes summary requests through the message search function', async () => {
    const reply = {
      setHeader(name, value) { this[name] = value; },
      writeHead(status) { this.status = status; },
      end(body) { this.body = JSON.parse(body); },
    };
    await handleSearch({ method: 'GET', url: '/api/message-search?convoRoute=chat-summary' }, reply);
    assert.equal(reply.status, 405);
    assert.equal(reply.Allow, 'POST');
    assert.equal(reply.body.code, 'METHOD_NOT_ALLOWED');
});

test('unread summary sends only visible text between the captured markers',
  { skip: !process.env.FIRESTORE_EMULATOR_HOST }, async t => {
    const id = randomUUID();
    const app = initializeApp({ projectId: 'demo-android-final-project' }, id);
    const db = getFirestore(app);
    t.after(() => deleteApp(app));
    const uid = `reader-${id}`;
    const room = db.collection('conversations').doc(id);
    const messages = room.collection('messages');
    const pref = conversationPreference(db, uid, id);
    const epoch = 1_800_000_000_000;
    const stamp = number => Timestamp.fromMillis(epoch + number);
    await room.set({ type: 'GROUP', participantIds: [uid, 'sender'] });
    const batch = db.batch();
    for (const [name, number, fields] of [
      ['a-read', 1, {}], ['b-before-hide-history', 2, {}], ['c-hidden', 3, {}],
      ['d-unsent', 4, { unsentAt: stamp(4) }], ['e-audio', 5, { type: 'AUDIO' }],
      ['f-own', 6, { senderId: uid }], ['g-visible', 7, { text: 'Chốt lịch 21h.' }],
      ['h-last', 7, { text: 'Minh nhận phần demo.' }], ['i-newer-same-time', 7, {}],
      ['j-newer', 8, {}],
    ]) {
      batch.set(messages.doc(name), { type: 'TEXT', senderId: 'sender', text: name,
        createdAt: stamp(number), ...fields });
    }
    batch.set(pref, { hideBeforeMicros: (epoch + 2) * 1000 });
    batch.set(pref.collection('hidden').doc('c-hidden'), { hidden: true });
    await batch.commit();

    const inputs = [];
    let duringProvider = async () => {};
    const handler = createChatSummaryHandler(() => ({ db, documentId: FieldPath.documentId,
      auth: { async verifyIdToken(token) { return { uid: token }; } } }), {
      env: { GROQ_API_KEY: 'test-key' },
      async fetcher(url, options) {
        assert.equal(url, 'https://api.groq.com/openai/v1/chat/completions');
        const request = JSON.parse(options.body);
        inputs.push(JSON.parse(request.messages[1].content));
        await duringProvider();
        return { ok: true, async json() {
          return { choices: [{ finish_reason: 'stop', message: { content: JSON.stringify({
            highlights: [{ text: 'Unsupported reference', source: 99 }],
            decisions: [{ text: 'Chốt lịch 21h.', source: 1 }],
            actionItems: [{ text: 'Minh nhận phần demo.', source: 2 }],
          }) } }] };
        } };
      },
    });
    async function send(user, overrides = {}) {
      const reply = {
        setHeader() {}, writeHead(status) { this.status = status; },
        end(body) { this.body = JSON.parse(body); },
      };
      await handler({ method: 'POST', headers: { 'content-type': 'application/json',
        ...(user ? { authorization: `Bearer ${user}` } : {}) },
      body: { id, after: 'a-read', through: 'h-last', language: 'vi', ...overrides } }, reply);
      return reply;
    }

    assert.equal((await send(null)).status, 401);
    assert.equal((await send('outsider')).status, 403);
    assert.equal((await send(uid, { through: 'deleted' })).status, 409);
    assert.deepEqual((await send(uid, { after: 'h-last' })).body, { messageCount: 0, truncated: false });
    assert.equal(inputs.length, 0);
    const summary = await send(uid);
    assert.equal(summary.status, 200);
    assert.deepEqual(inputs, [[{ number: 1, text: 'Chốt lịch 21h.' }, { number: 2, text: 'Minh nhận phần demo.' }]]);
    assert.deepEqual(summary.body, { highlights: [], decisions: [{ text: 'Chốt lịch 21h.', messageId: 'g-visible' }],
      actionItems: [{ text: 'Minh nhận phần demo.', messageId: 'h-last' }], messageCount: 2, truncated: false });

    duringProvider = () => messages.doc('h-last').update({ unsentAt: stamp(9) });
    assert.equal((await send(uid)).body.code, 'SUMMARY_RANGE_EXPIRED');
    duringProvider = () => room.update({ participantIds: ['sender'] });
    assert.equal((await send(uid)).status, 403);
  });
