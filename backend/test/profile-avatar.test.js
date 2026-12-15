import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createProfileAvatarHandler, uploadAvatar } from '../lib/profile-avatar.js';

const jpeg = Buffer.from([255, 216, 255, 217]);
const avatarUrl = 'https://res.cloudinary.com/demo/image/upload/v123/profile_avatars/avatar.jpg';

function fixture({ exists = true, failUpload = false } = {}) {
  const writes = [], uploads = [];
  const handler = createProfileAvatarHandler(() => ({
    auth: { verifyIdToken: async () => ({ uid: 'owner' }) },
    db: { collection: name => ({ doc: uid => ({ get: async () => ({ exists }),
      update: async data => writes.push({ name, uid, data }) }) }) },
    serverTimestamp: () => 'server-time',
  }), async (id, bytes) => {
    if (failUpload) throw new Error('mock upload unavailable');
    uploads.push({ id, bytes });
    return avatarUrl;
  });
  async function post(body, authorization = 'Bearer token') {
    const response = { writeHead(status) { this.status = status; }, end(data) { this.body = JSON.parse(data); } };
    await handler({ method: 'POST', headers: { authorization, 'content-type': 'application/json' }, body }, response);
    return response;
  }
  return { post, writes, uploads };
}

const body = { jpeg: jpeg.toString('base64') };

test('avatar writes only the authenticated profile after upload succeeds', async () => {
  const f = fixture();
  const response = await f.post({ ...body, uid: 'someone-else' });
  assert.equal(response.status, 200);
  assert.match(f.uploads[0].id, /^profile_avatars\/[a-f0-9-]+$/);
  assert.deepEqual(f.uploads[0].bytes, jpeg);
  assert.deepEqual(f.writes, [{ name: 'users', uid: 'owner', data: { avatarUrl, updatedAt: 'server-time' } }]);
});

test('rejects missing session, wrong image format, oversized JPEG and users with no profile', async () => {
  const f = fixture();
  assert.equal((await f.post(body, '')).status, 401);
  assert.equal((await f.post({ jpeg: 'aGVsbG8=' })).status, 400);
  assert.equal((await f.post({ jpeg: Buffer.alloc(512 * 1024 + 10).toString('base64') })).status, 400);
  assert.equal((await fixture({ exists: false }).post(body)).status, 403);
  assert.deepEqual(f.uploads, []);
  assert.deepEqual(f.writes, []);
});

test('upload failure preserves the old profile', async () => {
  const f = fixture({ failUpload: true });
  assert.equal((await f.post(body)).status, 503);
  assert.deepEqual(f.writes, []);
});

test('Cloudinary upload is signed and rejects unexpected delivery URLs', async () => {
  const env = { CLOUDINARY_CLOUD_NAME: 'demo', CLOUDINARY_API_KEY: 'mock-key', CLOUDINARY_API_SECRET: 'mock-secret' };
  const id = 'profile_avatars/avatar';
  const fetcher = async (url, options) => {
    assert.equal(url, 'https://api.cloudinary.com/v1_1/demo/image/upload');
    assert.match(options.body.get('signature'), /^[a-f0-9]{64}$/);
    assert.equal(options.body.get('type'), 'upload');
    return { ok: true, json: async () => ({ public_id: id, type: 'upload', format: 'jpg', width: 100, height: 100, secure_url: avatarUrl }) };
  };
  assert.equal(await uploadAvatar(id, jpeg, env, fetcher), avatarUrl);
  await assert.rejects(uploadAvatar('profile_avatars/not-the-upload', jpeg, env, fetcher));
});
