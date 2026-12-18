import { createHash } from 'node:crypto';
import { cloudinarySigning } from './cloudinary-wallpaper.js';
import { authenticatedUid, isDocumentId, writeJson } from './http.js';

export const mediaLimit = 3 * 1024 * 1024;
export const uuidV4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const sha256 = value => createHash('sha256').update(value).digest('hex');
const formats = new Set(['jpg', 'png', 'webp']);
const playableTypes = { AUDIO: 'audio/mp4', VIDEO: 'video/mp4' };
const rawTypes = new Set(['FILE', ...Object.keys(playableTypes)]);

export function parseMedia(body) {
  if ((body.type !== 'IMAGE' && !rawTypes.has(body.type)) || typeof body.fileName !== 'string'
      || typeof body.content !== 'string' || body.content.length > mediaLimit * 4 / 3) return null;
  const fileName = body.fileName.trim();
  if (!fileName || fileName.length > 255 || /[\x00-\x1f\x7f/\\]/u.test(fileName)) return null;
  const bytes = Buffer.from(body.content, 'base64');
  if (!bytes.length || bytes.length > mediaLimit || bytes.toString('base64') !== body.content) return null;
  const format = body.type === 'IMAGE' ? imageFormat(bytes) : null;
  const extension = format ?? /\.([a-z0-9]{1,12})$/i.exec(fileName)?.[1].toLowerCase();
  if ((body.type === 'IMAGE' && !format) || !extension) return null;
  const mimeType = Object.hasOwn(playableTypes, body.type) ? playableTypes[body.type] : null;
  if (mimeType && (bytes.length < 16 || bytes.toString('ascii', 4, 8) !== 'ftyp'
      || bytes.readUInt32BE(0) < 16 || bytes.readUInt32BE(0) > bytes.length
      || extension !== (body.type === 'AUDIO' ? 'm4a' : 'mp4'))) return null;
  return { fileName, bytes, format, extension, mimeType, digest: sha256(bytes) };
}

function imageFormat(bytes) {
  if (bytes.subarray(0, 3).toString('hex') === 'ffd8ff') return 'jpg';
  if (bytes.subarray(0, 8).toString('hex') === '89504e470d0a1a0a') return 'png';
  if (bytes.subarray(0, 4).toString('ascii') === 'RIFF' && bytes.subarray(8, 12).toString('ascii') === 'WEBP') return 'webp';
  return null;
}

export function mediaAssetId(roomId, clientId, uid, fingerprint, { format, extension }) {
  const id = `convo_chat_${sha256(JSON.stringify([roomId, clientId, uid, fingerprint]))}`;
  return format ? id : `${id}.${extension}`;
}

export function cloudinaryChatMedia(env = process.env, fetcher = fetch) {
  const signing = cloudinarySigning(env);
  if (!signing) return null;
  const { base, signed } = signing;
  return {
    async put(id, media) {
      const { format, bytes, extension } = media;
      const resource = format ? 'image' : 'raw';
      const fields = signed({ public_id: id, type: 'authenticated', overwrite: 'false',
        ...(format ? { allowed_formats: format } : {}) });
      const data = new FormData();
      for (const [key, value] of fields) data.append(key, value);
      data.append('file', new Blob([bytes]), `attachment.${extension}`);
      const response = await fetcher(`${base}/${resource}/upload`, {
        method: 'POST', body: data, redirect: 'error', signal: AbortSignal.timeout(15_000),
      });
      if (!response.ok) throw new Error('Attachment upload failed');
      const asset = await response.json();
      if (asset.public_id !== id || asset.type !== 'authenticated' || asset.resource_type !== resource
          || (format && (asset.format !== format || !(asset.width > 0 && asset.height > 0)
            || asset.width * asset.height > 25_000_000))) throw new Error('Invalid attachment response');
    },

    async get(id, format) {
      const params = signed({ public_id: id, type: 'authenticated',
        ...(format ? { format } : {}), expires_at: Math.floor(Date.now() / 1000) + 45 });
      const upstream = await fetcher(`${base}/${format ? 'image' : 'raw'}/download?${params}`, {
        redirect: 'error', signal: AbortSignal.timeout(15_000),
      });
      if (!upstream.ok || !upstream.body) throw new Error('Attachment unavailable');
      const chunks = [];
      let size = 0;
      for await (const chunk of upstream.body) {
        size += chunk.length;
        if (size > mediaLimit) throw new Error('Attachment too large');
        chunks.push(chunk);
      }
      return Buffer.concat(chunks, size);
    },
  };
}

export function createChatMediaHandler(getFirebase, getCloud, getDirectCloud = () => null) {
  return async (request, response) => {
    if (request.method !== 'GET') {
      response.setHeader('Allow', 'GET');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use GET.' });
    }
    try {
      const { auth, db } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const { id, clientId } = request.query ?? {};
      if (!isDocumentId(id) || typeof clientId !== 'string' || !uuidV4.test(clientId)) {
        return writeJson(response, 400, { code: 'INVALID_ATTACHMENT' });
      }
      const room = db.collection('conversations').doc(id);
      const message = room.collection('messages').doc(clientId);
      const assetRef = room.collection('messageRequests').doc(clientId);
      const denied = () => writeJson(response, 403, { code: 'ATTACHMENT_FORBIDDEN' });
      const authorized = () => db.runTransaction(async tx => {
        const members = (await tx.get(room)).get('participantIds');
        if (!Array.isArray(members) || !members.includes(uid)) return null;
        const row = await tx.get(message);
        const type = row.get('type');
        if (row.get('unsentAt') || (type !== 'IMAGE' && !rawTypes.has(type))) return null;
        const asset = await tx.get(assetRef);
        const format = asset.get('format');
        const key = asset.get('assetId');
        if (typeof key !== 'string' || asset.get('uid') !== row.get('senderId')) return null;
        if (['AUDIO', 'VIDEO'].includes(type)
            && format === (type === 'AUDIO' ? 'm4a' : 'mp4')
            && /^convo_direct_upload_[a-f0-9]{64}$/.test(key)) {
          return { key, format, direct: true };
        }
        if (type === 'IMAGE' && formats.has(format) && /^convo_chat_[a-f0-9]{64}$/.test(key)) {
          return { key, format, contentType: `image/${format === 'jpg' ? 'jpeg' : format}` };
        }
        if (rawTypes.has(type) && format === null && /^convo_chat_[a-f0-9]{64}\.[a-z0-9]{1,12}$/.test(key)) {
          const contentType = Object.hasOwn(playableTypes, type) ? playableTypes[type] : 'application/octet-stream';
          return { key, format, contentType };
        }
        return null;
      });
      const asset = await authorized();
      if (!asset) return denied();
      if (asset.direct) {
        const cloud = getDirectCloud();
        if (!cloud) return writeJson(response, 503, { code: 'ATTACHMENT_UNAVAILABLE' });
        return writeJson(response, 200, { url: cloud.download({ id: asset.key }, asset.format) });
      }
      const cloud = getCloud();
      if (!cloud) return writeJson(response, 503, { code: 'ATTACHMENT_UNAVAILABLE' });
      const bytes = await cloud.get(asset.key, asset.format);
      if ((await authorized())?.key !== asset.key) return denied();
      response.writeHead(200, { 'Content-Type': asset.contentType,
        'Content-Disposition': asset.contentType === 'application/octet-stream' ? 'attachment' : 'inline', 'Content-Length': bytes.length,
        'Cache-Control': 'private, no-store', 'X-Content-Type-Options': 'nosniff' });
      response.end(bytes);
    } catch {
      if (!response.headersSent) return writeJson(response, 503, { code: 'ATTACHMENT_UNAVAILABLE' });
      response.destroy();
    }
  };
}
