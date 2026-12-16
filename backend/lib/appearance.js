import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';

const presets = new Set(['DEFAULT', 'OCEAN', 'PLUM']);
const wallpapers = new Set(['DEFAULT', 'SOLID', 'PATTERN', 'PHOTO']);
const allowedPolicies = new Set(['MEMBERS', 'ADMINS']);

export function createAppearanceHandler(getFirebase) {
  return async (request, response) => {
    if (request.method !== 'PATCH' && request.method !== 'POST') {
      response.setHeader('Allow', 'PATCH, POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use PATCH or POST.' });
    }
    try {
      const { auth, db, serverTimestamp } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const input = await readJson(request);
      if (!input || ![input.id, input.operationId].every(isDocumentId)
          || !presets.has(input.themePresetId) || !wallpapers.has(input.wallpaper)
          || (input.wallpaper === 'PHOTO' && !/^convo_wallpaper_[a-f0-9]{64}$/.test(input.assetId ?? ''))
          || !Number.isSafeInteger(input.expectedVersion) || input.expectedVersion < 0
          || input.policy != null && !allowedPolicies.has(input.policy)) {
        return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      }
      const room = db.collection('conversations').doc(input.id);
      const result = await db.runTransaction(async tx => {
        const conversation = await tx.get(room);
        const forbidden = { status: 403, code: 'APPEARANCE_FORBIDDEN' };
        if (!conversation.get('participantIds')?.includes(uid)) return forbidden;
        const group = conversation.get('type') === 'GROUP';
        const admin = group && (conversation.get('adminIds') ?? []).includes(uid);
        const current = conversation.get('appearance') ?? {};
        const restrict = group && current.policy === 'ADMINS';
        if (restrict && !admin || input.policy != null && !admin) return forbidden;
        const version = current.version ?? 0;
        const event = room.collection('messages').doc(`appearance-${input.operationId}`);
        const previous = await tx.get(event);
        const policy = input.policy ?? (restrict ? 'ADMINS' : 'MEMBERS');
        const assetId = input.wallpaper === 'PHOTO' ? input.assetId : null;
        const fingerprint = JSON.stringify([input.themePresetId, input.wallpaper, input.policy ?? null,
          input.expectedVersion, assetId]);
        if (previous.exists) {
          return previous.get('senderId') === uid && previous.get('appearanceFingerprint') === fingerprint
            ? { version: previous.get('appearanceVersion') } : { status: 409, code: 'APPEARANCE_CHANGED' };
        }
        if (version !== input.expectedVersion) return { status: 409, code: 'APPEARANCE_CHANGED' };
        if ((current.themePresetId ?? 'DEFAULT') === input.themePresetId
            && (current.wallpaper ?? 'DEFAULT') === input.wallpaper
            && (current.policy ?? 'MEMBERS') === policy && (current.assetId ?? null) === assetId) return { version };
        const assets = db.collection('wallpaperAssets');
        if (assetId && current.assetId !== assetId) {
          const next = await tx.get(assets.doc(assetId));
          if (next.get('state') !== 'READY' || next.get('roomId') !== input.id || next.get('uid') !== uid
              || next.get('cleanupAt') <= Date.now()) return forbidden;
        }
        const old = current.assetId && current.assetId !== assetId ? await tx.get(assets.doc(current.assetId)) : null;
        if (assetId && current.assetId !== assetId) tx.update(assets.doc(assetId), { state: 'ACTIVE', cleanupAt: 0 });
        if (old?.exists) tx.update(old.ref, { state: 'RETIRED', cleanupAt: Date.now() + 24 * 60 * 60 * 1000 });
        const senderName = conversation.get('memberNames')?.[uid] ?? '';
        const stamp = serverTimestamp();
        tx.update(room, { appearance: { themePresetId: input.themePresetId, wallpaper: input.wallpaper,
          policy, assetId, version: version + 1, updatedAt: stamp, updatedBy: uid } });
        tx.create(event, {
          clientId: event.id, conversationId: input.id, senderId: uid, senderName,
          type: 'SYSTEM', systemEvent: 'APPEARANCE_CHANGED', text: null, createdAt: stamp,
          appearanceVersion: version + 1, appearanceFingerprint: fingerprint,
        });
        return { version: version + 1 };
      });
      return writeJson(response, result.status ?? 200, result);
    } catch {
      return writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
    }
  };
}
