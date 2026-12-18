import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFileSync, readdirSync } from 'node:fs';
import handle from '../api/chat-media.js';

const config = JSON.parse(readFileSync(new URL('../vercel.json', import.meta.url), 'utf8'));

test('media upload rewrite shares the chat-media function on Hobby', async () => {
  assert.ok(config.rewrites.some(route => route.source === '/api/media-upload'
    && route.destination === '/api/chat-media?convoRoute=media-upload'));
  assert.equal(readdirSync(new URL('../api/', import.meta.url)).filter(name => name.endsWith('.js')).length, 12);
  const response = {
    status: null,
    setHeader(name, value) { this[name.toLowerCase()] = value; },
    writeHead(status) { this.status = status; },
    end(body) { this.body = JSON.parse(body); },
  };
  await handle({ method: 'GET', url: '/api/chat-media?convoRoute=media-upload', headers: {} }, response);
  assert.equal(response.status, 405);
  assert.equal(response.allow, 'POST');
  assert.equal(response.body.code, 'METHOD_NOT_ALLOWED');
});
