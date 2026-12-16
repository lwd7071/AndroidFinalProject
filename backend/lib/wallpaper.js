import { createHash } from 'node:crypto';
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';

const byteLimit = 1_000_000;
const expiryMs = 24 * 60 * 60 * 1000;
const jpegHeader = new Set([0xc0, 0xc1, 0xc2]);
const secretId = /^convo_wallpaper_[a-f0-9]{64}$/;

function jpeg(base64) {
  if (typeof base64 !== 'string' || base64.length > Math.ceil(byteLimit / 3) * 4
      || !/^[A-Za-z0-9+/]+={0,2}$/.test(base64)) return null;
  const image = Buffer.from(base64, 'base64');
  if (image.length < 20 || image.length > byteLimit || image.readUInt16BE(0) !== 0xffd8
      || image.readUInt16BE(image.length - 2) !== 0xffd9) return null;
  let offset = 2;
  while (offset + 9 < image.length && image[offset] === 0xff) {
    const marker = image[offset + 1];
    const size = image.readUInt16BE(offset + 2);
    if (size < 2 || offset + size + 2 > image.length) return null;
    if (jpegHeader.has(marker) && size >= 8) {
      const height = image.readUInt16BE(offset + 5);
      const width = image.readUInt16BE(offset + 7);
      return width && height && width <= 1600 && height <= 1600 ? image : null;
    }
    offset += size + 2;
  }
  return null;
}

export function mayChange(room, uid) {
  return room.get('participantIds')?.includes(uid)
    && (room.get('type') !== 'GROUP' || room.get('appearance.policy') !== 'ADMINS'
        || room.get('adminIds')?.includes(uid));
}

const digest = value => createHash('sha256').update(value).digest('hex');
const forbidden = { status: 403, code: 'WALLPAPER_FORBIDDEN' };

async function upload(db, cloud, uid, body, now) {
  const image = jpeg(body.image);
  if (!image || !isDocumentId(body.id) || !isDocumentId(body.operationId)) {
    return { status: 400, code: 'INVALID_WALLPAPER' };
  }
  const id = `convo_wallpaper_${digest(JSON.stringify([body.id, uid, body.operationId]))}`;
  const room = db.collection('conversations').doc(body.id);
  const asset = db.collection('wallpaperAssets').doc(id);
  const throttle = room.collection('wallpaperThrottle').doc(uid);
  const hash = digest(image);
  const reserve = await db.runTransaction(async tx => {
    if (!mayChange(await tx.get(room), uid)) return forbidden;
    const existing = await tx.get(asset);
    if (existing.exists) {
      if (existing.get('hash') !== hash || ['RETIRED', 'DELETING'].includes(existing.get('state'))) {
        return { status: 409, code: 'WALLPAPER_CHANGED' };
      }
      return { complete: existing.get('state') !== 'UPLOADING' };
    }
    if ((await tx.get(throttle)).get('nextUploadMs') > now) {
      return { status: 429, code: 'WALLPAPER_RATE_LIMITED' };
    }
    tx.set(throttle, { nextUploadMs: now + 15_000 });
    tx.create(asset, { uid, roomId: body.id, hash, state: 'UPLOADING', cleanupAt: now + expiryMs });
    return { complete: false };
  });
  if (reserve.status) return reserve;
  if (!reserve.complete) {
    await cloud.put(id, image);
    const completed = await db.runTransaction(async tx => {
      const member = mayChange(await tx.get(room), uid);
      const latest = await tx.get(asset);
      if (!member || !['UPLOADING', 'READY', 'ACTIVE'].includes(latest.get('state'))) return false;
      if (latest.get('state') === 'UPLOADING') tx.update(asset, { state: 'READY' });
      return true;
    });
    if (!completed) return forbidden;
  }
  return { assetId: id };
}

export function createWallpaperHandler(getFirebase, getCloud, now = Date.now) {
  return async (request, response) => {
    if (!['GET', 'POST'].includes(request.method)) {
      response.setHeader('Allow', 'GET, POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' });
    }
    try {
      const { auth, db } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const cloud = getCloud();
      if (!cloud) return writeJson(response, 503, { code: 'WALLPAPER_UNAVAILABLE' });
      if (request.method === 'POST') {
        const body = await readJson(request, 1_350_000);
        if (!body) return writeJson(response, 400, { code: 'INVALID_WALLPAPER' });
        const result = await upload(db, cloud, uid, body, now());
        return writeJson(response, result.status ?? 200, result);
      }
      const { id, assetId } = request.query ?? {};
      if (!isDocumentId(id) || typeof assetId !== 'string' || !secretId.test(assetId)) {
        return writeJson(response, 400, { code: 'INVALID_WALLPAPER' });
      }
      const room = db.collection('conversations').doc(id);
      const authorized = doc => doc.get('participantIds')?.includes(uid) && doc.get('appearance.assetId') === assetId;
      if (!authorized(await room.get())) return writeJson(response, 403, { code: forbidden.code });
      const upstream = await cloud.get(assetId);
      if (!authorized(await room.get())) {
        await upstream.body?.cancel();
        return writeJson(response, 403, { code: forbidden.code });
      }
      response.writeHead(200, { 'Content-Type': 'image/jpeg', 'Cache-Control': 'private, no-store',
        'X-Content-Type-Options': 'nosniff' });
      await pipeline(Readable.fromWeb(upstream.body), response);
    } catch {
      if (!response.headersSent) return writeJson(response, 503, { code: 'WALLPAPER_UNAVAILABLE' });
      response.destroy();
    }
  };
}

export async function cleanWallpapers(db, cloud, now) {
  const assets = await db.collection('wallpaperAssets').where('cleanupAt', '>=', 1)
    .where('cleanupAt', '<=', now).orderBy('cleanupAt').limit(50).get();
  let deleted = 0;
  for (const doc of assets.docs) {
    if (!secretId.test(doc.id)) continue;
    const discard = await db.runTransaction(async tx => {
      const asset = await tx.get(doc.ref);
      if (!asset.exists || !(asset.get('cleanupAt') <= now && asset.get('cleanupAt') > 0)) return false;
      const room = await tx.get(db.collection('conversations').doc(asset.get('roomId')));
      if (room.get('appearance.assetId') === doc.id) return false;
      tx.update(doc.ref, { state: 'DELETING' });
      return true;
    });
    if (!discard) continue;
    try {
      await cloud.remove(doc.id);
      await doc.ref.delete();
      deleted++;
    } catch {
      // The next cleanup attempt will pick up this asset again.
    }
  }
  return { deleted, scanned: assets.docs.length };
}
