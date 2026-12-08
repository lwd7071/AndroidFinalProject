import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cloudinaryWallpaper } from '../lib/cloudinary-wallpaper.js';
import { createWallpaperHandler } from '../lib/wallpaper.js';

const assetId = `convo_wallpaper_${'a'.repeat(64)}`;

test('Cloudinary stores wallpaper as authenticated and download uses a short signed API URL', async () => {
  const calls = [];
  const cloud = cloudinaryWallpaper({
    CLOUDINARY_CLOUD_NAME: 'test-cloud', CLOUDINARY_API_KEY: 'fixture-key', CLOUDINARY_API_SECRET: 'fixture-secret',
  }, async (url, options) => {
    calls.push({ url: new URL(url), options });
    if (options.method === 'POST') {
      return Response.json({ type: 'authenticated', public_id: assetId, format: 'jpg', width: 1000, height: 1200 });
    }
    return new Response(Uint8Array.from([0xff, 0xd8]), { headers: { 'content-type': 'image/jpeg' } });
  });
  await cloud.put(assetId, Uint8Array.from([0xff, 0xd8]));
  await cloud.get(assetId);
  assert.equal(calls[0].options.body.get('type'), 'authenticated');
  assert.equal(calls[0].options.body.get('overwrite'), 'false');
  assert.equal(calls[0].options.body.get('signature').length, 64);
  assert.equal(calls[1].url.origin, 'https://api.cloudinary.com');
  assert.equal(calls[1].url.searchParams.get('type'), 'authenticated');
  assert.ok(Number(calls[1].url.searchParams.get('expires_at')) <= Math.floor(Date.now() / 1000) + 45);
  assert.equal(calls[1].options.redirect, 'error');
});

test('wallpaper delivery refuses nonmembers and rechecks membership after Cloudinary responds', async () => {
  let member = false;
  let reads = 0;
  const room = { get: async () => ({
    get: key => key === 'participantIds' ? member ? ['bob'] : [] : assetId,
  }) };
  const handler = createWallpaperHandler(() => ({
    auth: { verifyIdToken: async () => ({ uid: 'bob' }) },
    db: { collection: () => ({ doc: () => room }) },
  }), () => ({
    async get() {
      reads++;
      member = false;
      return new Response(Uint8Array.from([0xff, 0xd8]), { headers: { 'content-type': 'image/jpeg' } });
    },
  }));
  async function run() {
    const response = { status: null, writeHead(status) { this.status = status; }, end() {} };
    await handler({ method: 'GET', query: { id: 'room', assetId },
      headers: { authorization: 'Bearer fixture' } }, response);
    return response.status;
  }
  assert.equal(await run(), 403);
  assert.equal(reads, 0);
  member = true;
  assert.equal(await run(), 403);
  assert.equal(reads, 1);
});
