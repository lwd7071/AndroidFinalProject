import { authenticatedUid, fail, isDocumentId, readJson, writeJson } from './http.js';

export function conversationPreference(db, uid, id) {
  return db.collection('users').doc(uid).collection('conversationPrefs').doc(id);
}

export function mutedAt(pref, now) {
  return pref.get('muteUntilMs') === -1 || (pref.get('muteUntilMs') ?? 0) > now;
}

const durations = new Set([0, 1, 8, 24, -1]);
const errors = {
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST to update conversation preferences.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a valid conversation preference payload.'],
  forbidden: [403, 'NOT_PARTICIPANT', 'You cannot update preferences for this conversation.'],
  conflict: [409, 'PREFERENCE_CONFLICT', 'This operationId was already used with a different preference update.'],
  messageUnavailable: [409, 'MESSAGE_UNAVAILABLE', 'One or more target messages do not exist.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'Preference service is temporarily unavailable.'],
};

export function createPreferencesHandler(getFirebase, now = Date.now) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, errors.method);
    }
    try {
      const { auth, db } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return fail(response, errors.unauthorized);
      const body = await readJson(request);
      if (!body || !isDocumentId(body.id) || !isDocumentId(body.operationId)) {
        return fail(response, errors.invalid);
      }
      const { id, action, value, operationId } = body;
      const hidden = action === 'hide' && Array.isArray(value) && value.length > 0 && value.length <= 50
        && new Set(value).size === value.length && value.every(isDocumentId);
      const valid = action === 'mute' ? durations.has(value) : action === 'hide' ? hidden
        : ['archive', 'pin', 'hideHistory'].includes(action) && typeof value === 'boolean';
      if (!valid) return fail(response, errors.invalid);
      const preferences = conversationPreference(db, uid, id);
      const room = db.collection('conversations').doc(id);
      const operation = preferences.collection('operations').doc(operationId);
      const result = await db.runTransaction(async tx => {
        const membership = await tx.get(room);
        if (!membership.get('participantIds')?.includes(uid)) return { error: errors.forbidden };
        const previous = await tx.get(operation);
        if (previous.exists) {
          return previous.get('action') === action && JSON.stringify(previous.get('value')) === JSON.stringify(value)
            ? { id } : { error: errors.conflict };
        }
        const time = now();
        if (hidden) {
          const messageCollection = room.collection('messages');
          const targets = await Promise.all(value.map(id => tx.get(messageCollection.doc(id))));
          if (targets.some(target => !target.exists)) return { error: errors.messageUnavailable };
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
      if (result.error) return fail(response, result.error);
      return writeJson(response, 200, result);
    } catch {
      return fail(response, errors.unavailable);
    }
  };
}
