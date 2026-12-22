import { createHash } from 'node:crypto';
import { cloudinarySigning } from './cloudinary-wallpaper.js';
import { uuidV4 } from './chat-media.js';
import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';

export const maxMediaBytes = 20_000_000;
const formats = { AUDIO: ['m4a'], VIDEO: ['mp4'], AVATAR: ['jpg', 'png', 'webp'], GROUP_IMAGE: ['jpg', 'png', 'webp'] };

export function mediaTarget(uid, { type, conversationId, clientId, peerUserId }) {
  if (!Object.hasOwn(formats, type) || typeof clientId !== 'string' || !uuidV4.test(clientId)) return null;
  if (type === 'AVATAR' ? conversationId != null : !isDocumentId(conversationId)) return null;
  const chat = type === 'AUDIO' || type === 'VIDEO';
  if (peerUserId != null && (!chat || !isDocumentId(peerUserId) || peerUserId.length > 128)) return null;
  const id = createHash('sha256').update(JSON.stringify([uid, type, conversationId ?? null, clientId])).digest('hex');
  return { id: 'convo_direct_upload_' + id, formats: formats[type], resource: chat ? 'video' : 'image',
    delivery: chat ? 'authenticated' : 'upload' };
}

export function cloudinaryDirectMedia(env = process.env, fetcher = fetch) {
  const signing = cloudinarySigning(env);
  if (!signing) return null;
  const { base, signed } = signing;
  return {
    cloudName: env.CLOUDINARY_CLOUD_NAME,
    sign(target) {
      const fields = signed({ public_id: target.id, type: target.delivery, overwrite: 'false',
        allowed_formats: target.formats.join(',') });
      return { uploadUrl: base + '/' + target.resource + '/upload', fields: Object.fromEntries(fields), maxBytes: maxMediaBytes };
    },
    async inspect(target) {
      const credentials = Buffer.from(env.CLOUDINARY_API_KEY + ':' + env.CLOUDINARY_API_SECRET).toString('base64');
      const url = base + '/resources/' + target.resource + '/' + target.delivery + '/' + target.id;
      const metadata = target.resource === 'video' ? '?media_metadata=true' : '';
      const response = await fetcher(url + metadata, {
        headers: { Authorization: 'Basic ' + credentials }, redirect: 'error', signal: AbortSignal.timeout(10_000),
      });
      if (response.status === 404) return null;
      if (!response.ok) throw new Error('Cloudinary asset lookup failed');
      const asset = await response.json();
      if (asset.public_id !== target.id || asset.type !== target.delivery || asset.resource_type !== target.resource
          || !target.formats.includes(asset.format) || !Number.isSafeInteger(asset.bytes)
          || asset.bytes <= 0 || asset.bytes > maxMediaBytes
          || (target.resource === 'image' && (!(asset.width > 0 && asset.height > 0)
            || asset.width * asset.height > 25_000_000))) return null;
      return asset;
    },
    download(target, format) {
      const params = signed({ public_id: target.id, type: 'authenticated', format,
        expires_at: String(Math.floor(Date.now() / 1000) + 300) });
      return base + '/video/download?' + params;
    },
  };
}

export function createSignedMediaHandler(getFirebase, getCloud = cloudinaryDirectMedia) {
  return async (request, response) => {
    const fail = (status, code) => writeJson(response, status, { code, message: code.replaceAll('_', ' ').toLowerCase() });
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(405, 'METHOD_NOT_ALLOWED');
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return fail(401, 'UNAUTHENTICATED');
      const body = await readJson(request);
      const target = body && mediaTarget(uid, body);
      const confirm = body?.action === 'confirm';
      if (!target || (!confirm && body.action != null && body.action !== 'sign')
          || (confirm && target.resource !== 'image')
          || (!confirm && (!Number.isSafeInteger(body.fileSize) || body.fileSize <= 0 || body.fileSize > maxMediaBytes))) {
        return fail(400, 'INVALID_ATTACHMENT');
      }
      const cloud = getCloud();
      if (!cloud) return fail(503, 'ATTACHMENT_UNAVAILABLE');
      const { db } = firebase;
      const profile = db.collection('users').doc(uid);
      const room = body.conversationId == null ? null : db.collection('conversations').doc(body.conversationId);
      const permitted = async tx => {
        if (!(await tx.get(profile)).exists) return false;
        if (!room) return true;
        const row = await tx.get(room);
        if (!row.exists) {
          return target.resource === 'video' && body.peerUserId != null
            && body.conversationId === 'direct_' + [uid, body.peerUserId].sort().join('_')
            && (await tx.get(db.collection('users').doc(body.peerUserId))).exists;
        }
        const members = row.get('participantIds');
        const admins = row.get('adminIds');
        return Array.isArray(members) && members.includes(uid)
          && (body.type !== 'GROUP_IMAGE' || (row.get('type') === 'GROUP' && Array.isArray(admins) && admins.includes(uid)));
      };
      if (confirm) {
        if (!(await db.runTransaction(permitted))) return fail(403, 'ATTACHMENT_FORBIDDEN');
        const asset = await cloud.inspect(target);
        if (!asset || !Number.isSafeInteger(asset.version)) return fail(400, 'INVALID_ATTACHMENT');
        const url = 'https://res.cloudinary.com/' + cloud.cloudName + '/image/upload/v'
          + asset.version + '/' + target.id + '.' + asset.format;
        const updated = await db.runTransaction(async tx => {
          if (!(await permitted(tx))) return false;
          tx.update(room ?? profile, room ? { avatarUrl: url } : { avatarUrl: url, updatedAt: firebase.serverTimestamp() });
          return true;
        });
        return updated ? writeJson(response, 200, { url }) : fail(403, 'ATTACHMENT_FORBIDDEN');
      }
      const status = await db.runTransaction(async tx => {
        if (!(await permitted(tx))) return 403;
        const throttle = profile.collection('serverLimits').doc('signedMedia');
        const last = await tx.get(throttle);
        const now = Date.now();
        if (last.get('nextUploadMs') > now && last.get('target') !== target.id) return 429;
        tx.set(throttle, { nextUploadMs: now + 3000, target: target.id });
        return 200;
      });
      if (status !== 200) return fail(status, status === 403 ? 'ATTACHMENT_FORBIDDEN' : 'ATTACHMENT_RATE_LIMITED');
      return writeJson(response, 200, cloud.sign(target));
    } catch {
      return fail(503, 'ATTACHMENT_UNAVAILABLE');
    }
  };
}
