import { randomUUID } from 'node:crypto';
import { cloudinarySigning } from './cloudinary-wallpaper.js';
import { authenticatedUid, fail, readJson, writeJson } from './http.js';

const limit = 512 * 1024;

export function createProfileAvatarHandler(getFirebase, upload = uploadAvatar) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, [405, 'METHOD_NOT_ALLOWED', 'Use POST.']);
    }
    try {
      const { auth, db, serverTimestamp } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return fail(response, [401, 'UNAUTHENTICATED', 'Sign in to update your avatar.']);
      const body = await readJson(request, Math.ceil(limit / 3) * 4 + 100);
      const encoded = body?.jpeg;
      if (typeof encoded !== 'string' || encoded.length > Math.ceil(limit / 3) * 4
          || !/^[A-Za-z0-9+/]+={0,2}$/.test(encoded)) {
        return fail(response, [400, 'INVALID_AVATAR', 'Expected a JPEG up to 512 KiB.']);
      }
      const image = Buffer.from(encoded, 'base64');
      if (image.length < 4 || image.length > limit || image[0] !== 255 || image[1] !== 216
          || image.at(-2) !== 255 || image.at(-1) !== 217) {
        return fail(response, [400, 'INVALID_AVATAR', 'Expected a JPEG up to 512 KiB.']);
      }
      const profile = db.collection('users').doc(uid);
      if (!(await profile.get()).exists) return fail(response, [403, 'PROFILE_REQUIRED', 'Finish your profile first.']);
      const avatarUrl = await upload(`profile_avatars/${randomUUID()}`, image);
      await profile.update({ avatarUrl, updatedAt: serverTimestamp() });
      return writeJson(response, 200, { avatarUrl });
    } catch {
      return fail(response, [503, 'UNAVAILABLE', 'Could not save your avatar. Try again.']);
    }
  };
}

export async function uploadAvatar(id, image, env = process.env, fetcher = fetch) {
  const cloud = cloudinarySigning(env);
  if (!cloud) throw new Error('Cloudinary not configured');
  // Profile avatars are public by URL, unlike private chat attachments. Cloudinary decodes and re-encodes the JPEG.
  const params = cloud.signed({ public_id: id, type: 'upload', overwrite: 'false',
    allowed_formats: 'jpg', transformation: 'c_limit,w_512,h_512/f_jpg,fl_strip_profile' });
  const body = new FormData();
  for (const [key, value] of params) body.append(key, value);
  body.append('file', new Blob([image], { type: 'image/jpeg' }), 'avatar.jpg');
  const response = await fetcher(`${cloud.base}/image/upload`, {
    method: 'POST', body, redirect: 'error', signal: AbortSignal.timeout(12_000),
  });
  if (!response.ok) throw new Error('Avatar upload failed');
  const result = await response.json();
  const url = new URL(result.secure_url);
  const name = env.CLOUDINARY_CLOUD_NAME;
  if (result.public_id !== id || result.type !== 'upload' || result.format !== 'jpg'
      || !(result.width > 0 && result.width <= 512 && result.height > 0 && result.height <= 512)
      || url.origin !== 'https://res.cloudinary.com'
      || !new RegExp(`^/${name}/image/upload/v[0-9]+/${id}\\.jpg$`).test(url.pathname)) {
    throw new Error('Unexpected Cloudinary response');
  }
  return url.href;
}
