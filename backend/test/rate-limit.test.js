import assert from 'node:assert/strict';
import { test } from 'node:test';
import { checkRateLimit } from '../lib/rate-limit.js';

function createDb() {
  const docs = new Map();
  const db = {
    collection(name) {
      return {
        doc(id) { return { path: `${name}/${id}` }; },
      };
    },
    async runTransaction(operation) {
      const staged = [];
      const tx = {
        async get(ref) {
          const data = docs.get(ref.path);
          return { exists: docs.has(ref.path), data: () => data };
        },
        set(ref, value) { staged.push({ path: ref.path, value }); },
      };
      const result = await operation(tx);
      for (const { path, value } of staged) docs.set(path, value);
      return result;
    },
  };
  return { db };
}

test('rate limiter allows requests up to limit, rejects with Retry-After, and resets after window', async () => {
  const firebase = createDb();
  let current = 1_000_000;
  const now = () => current;

  const first = await checkRateLimit(firebase, { uid: 'alice', bucket: 'user_search', limit: 2, windowMs: 60_000, now });
  assert.equal(first.allowed, true);
  assert.equal(first.remaining, 1);

  current += 5_000;
  const second = await checkRateLimit(firebase, { uid: 'alice', bucket: 'user_search', limit: 2, windowMs: 60_000, now });
  assert.equal(second.allowed, true);
  assert.equal(second.remaining, 0);

  current += 5_000; // 10s into 60s window
  const blocked = await checkRateLimit(firebase, { uid: 'alice', bucket: 'user_search', limit: 2, windowMs: 60_000, now });
  assert.equal(blocked.allowed, false);
  assert.equal(blocked.retryAfterSeconds, 50);

  // Separate bucket or user is unaffected
  const otherUser = await checkRateLimit(firebase, { uid: 'bob', bucket: 'user_search', limit: 2, windowMs: 60_000, now });
  assert.equal(otherUser.allowed, true);

  // Window expires
  current += 50_000;
  const reset = await checkRateLimit(firebase, { uid: 'alice', bucket: 'user_search', limit: 2, windowMs: 60_000, now });
  assert.equal(reset.allowed, true);
  assert.equal(reset.remaining, 1);
});
