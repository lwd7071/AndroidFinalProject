import { timingSafeEqual } from 'node:crypto';
import { getFirebase } from '../lib/firebase.js';
import { cloudinaryWallpaper } from '../lib/cloudinary-wallpaper.js';
import { writeJson } from '../lib/http.js';
import { cleanWallpapers } from '../lib/wallpaper.js';

export default async function cleanup(request, response) {
  if (request.method !== 'GET') {
    response.setHeader('Allow', 'GET');
    return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use GET.' });
  }
  const secret = process.env.CRON_SECRET;
  const header = Buffer.from(String(request.headers.authorization ?? ''));
  const expected = Buffer.from(`Bearer ${secret}`);
  if (!secret || header.length !== expected.length || !timingSafeEqual(header, expected)) {
    return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
  }
  try {
    const cloud = cloudinaryWallpaper();
    if (!cloud) return writeJson(response, 503, { code: 'WALLPAPER_UNAVAILABLE' });
    return writeJson(response, 200, await cleanWallpapers(getFirebase().db, cloud, Date.now()));
  } catch {
    return writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
  }
}
