import assert from 'node:assert/strict';
import { test } from 'node:test';
import handle from '../api/messages.js';

test('Vercel calls rewrite dispatches to the call handler', async () => {
  const response = {
    status: null,
    setHeader() {},
    writeHead(status) { this.status = status; },
    end(body) { this.body = JSON.parse(body); },
  };
  await handle({
    method: 'DELETE', url: '/api/messages?convoRoute=calls', headers: {},
  }, response);
  assert.equal(response.status, 405);
  assert.equal(response.body.message, 'Use POST for calls.');
});
