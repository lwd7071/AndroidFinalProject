import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';

export function conversationPreference(db, uid, id) {
  return db.collection('users').doc(uid).collection('conversationPrefs').doc(id);
}

export function mutedAt(pref, now) {
  return pref.get('muteUntilMs') === -1 || (pref.get('muteUntilMs') ?? 0) > now;
}

const durations = new Set([0, 1, 8, 24, -1]);

export function createPreferencesHandler(getFirebase, now = Date.now) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED' });
    }
    try {
      const { auth, db } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const body = await readJson(request);
      if (!body || !isDocumentId(body.id) || !isDocumentId(body.operationId)) {
        return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      }
      const { id, action, value, operationId } = body;
      const hidden = action === 'hide' && Array.isArray(value) && value.length > 0 && value.length <= 50
        && new Set(value).size === value.length && value.every(isDocumentId);
      const valid = action === 'mute' ? durations.has(value) : action === 'hide' ? hidden
        : ['archive', 'pin', 'hideHistory'].includes(action) && typeof value === 'boolean';
      if (!valid) return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      const preferences = conversationPreference(db, uid, id);
      const room = db.collection('conversations').doc(id);
      const operation = preferences.collection('operations').doc(operationId);
      const result = await db.runTransaction(async tx => {
        const membership = await tx.get(room);
        if (!membership.get('participantIds')?.includes(uid)) return { status: 403, code: 'NOT_PARTICIPANT' };
        const previous = await tx.get(operation);
        if (previous.exists) {
          return previous.get('action') === action && JSON.stringify(previous.get('value')) === JSON.stringify(value)
            ? { id } : { status: 409, code: 'PREFERENCE_CONFLICT' };
        }
        const time = now();
        if (hidden) {
          const messageCollection = room.collection('messages');
          const targets = await Promise.all(value.map(id => tx.get(messageCollection.doc(id))));
          if (targets.some(target => !target.exists)) return { status: 409, code: 'MESSAGE_UNAVAILABLE' };
          for (const messageId of value) tx.set(preferences.collection('hidden').doc(messageId), { hidden: true });
          tx.create(operation, { action, value });
          return { id };
        }
        const changes = action === 'hideHistory' ? { hideBeforeMicros: time * 1000 }
          : action === 'mute' ? { muteUntilMs: value > 0 ? time + value * 3600_000 : value }
          : action === 'pin' ? { pinnedAtMs: value ? time : 0 } : { archived: value };
        tx.set(preferences, changes, { merge: true });
        tx.create(operation, { action, value });
        return { id };
      });
      return writeJson(response, result.status ?? 200, result);
    } catch {
      return writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
    }
  };
}
