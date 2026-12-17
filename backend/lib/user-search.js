import { authenticatedUid, fail, readJson, writeJson } from './http.js';

const MAX_QUERY_LEN = 60;
const MAX_RESULTS = 20;

const errors = {
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST to search users.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a non-empty search query up to 60 characters.'],
  rateLimited: [429, 'RATE_LIMITED', 'Too many search requests. Please try again later.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'User search service is temporarily unavailable.'],
};

export function createUserSearchHandler(getFirebase, { now = Date.now, rateLimiter = null } = {}) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, errors.method);
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return fail(response, errors.unauthorized);

      const body = await readJson(request);
      const rawQuery = typeof body?.query === 'string' ? body.query.trim() : '';
      if (!rawQuery || rawQuery.length > MAX_QUERY_LEN) {
        return fail(response, errors.invalid);
      }

      if (rateLimiter) {
        const limit = await rateLimiter(firebase, { uid, bucket: 'user_search', limit: 20, windowMs: 60_000, now });
        if (!limit.allowed) {
          response.setHeader('Retry-After', String(limit.retryAfterSeconds));
          return fail(response, errors.rateLimited);
        }
      }

      const key = rawQuery.toLowerCase();
      const db = firebase.db;
      const [candidatesSnap, blockedSnap, blockedBySnap] = await Promise.all([
        db.collection('users')
          .orderBy('displayNameLower')
          .startAt(key)
          .endAt(`${key}\uf8ff`)
          .limit(30)
          .get(),
        db.collection('users').doc(uid).collection('blocked').get(),
        db.collection('users').doc(uid).collection('blockedBy').get(),
      ]);

      const excluded = new Set([uid]);
      for (const doc of blockedSnap.docs) excluded.add(doc.id);
      for (const doc of blockedBySnap.docs) excluded.add(doc.id);

      const candidates = candidatesSnap.docs.filter(doc => !excluded.has(doc.id));
      const privacySnaps = await Promise.all(
        candidates.map(doc => db.collection('users').doc(doc.id).collection('settings').doc('privacy').get())
      );

      const users = [];
      for (let i = 0; i < candidates.length && users.length < MAX_RESULTS; i++) {
        const privacy = privacySnaps[i];
        if (privacy.exists && privacy.get('discoverableByName') === false) continue;
        const doc = candidates[i];
        const displayName = typeof doc.get('displayName') === 'string' ? doc.get('displayName') : '';
        if (!displayName) continue;
        // Strip phone number from name search results to protect PII.
        users.push({
          uid: doc.id,
          displayName,
          avatarUrl: typeof doc.get('avatarUrl') === 'string' ? doc.get('avatarUrl') : null,
        });
      }

      return writeJson(response, 200, { users });
    } catch {
      return fail(response, errors.unavailable);
    }
  };
}
