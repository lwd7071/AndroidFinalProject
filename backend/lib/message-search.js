import { conversationPreference } from './conversation-preferences.js';
import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';

export function normalizeSearch(value) {
  return value.normalize('NFD').toLowerCase().replace(/\p{M}/gu, '').replace(/đ/g, 'd');
}

export function searchSnippet(text, needle) {
  let normalized = '';
  const offsets = [];
  let position = 0;
  for (const char of text) {
    const token = normalizeSearch(char);
    normalized += token;
    for (let i = 0; i < token.length; i++) offsets.push(position);
    position += char.length;
  }
  const found = normalized.indexOf(needle);
  if (found < 0) return null;
  const start = offsets[found];
  const end = offsets[found + needle.length] ?? text.length;
  const prefix = start > 24 ? start - 24 : 0;
  const suffix = Math.min(text.length, end + 32);
  return { text: text.slice(prefix, suffix), start: start - prefix, end: end - prefix };
}

export function createSearchHandler(getFirebase) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' });
    }
    try {
      const { auth, db, documentId } = getFirebase();
      const uid = await authenticatedUid(request, auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const body = await readJson(request);
      if (!body || !isDocumentId(body.id) || typeof body.query !== 'string' || body.query.length > 80
          || body.after != null && !isDocumentId(body.after)) {
        return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      }
      const needle = normalizeSearch(body.query.trim());
      if (!needle) return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      const room = db.collection('conversations').doc(body.id);
      const isMember = async () => (await room.get()).get('participantIds')?.includes(uid);
      if (!await isMember()) return writeJson(response, 403, { code: 'NOT_PARTICIPANT' });

      const messages = room.collection('messages');
      let query = messages.orderBy('createdAt', 'desc').orderBy(documentId(), 'desc');
      if (body.after != null) {
        const cursor = await messages.doc(body.after).get();
        if (!cursor.exists) return writeJson(response, 409, { code: 'SEARCH_CURSOR_EXPIRED' });
        query = query.startAfter(cursor);
      }
      const docs = (await query.limit(100).get()).docs;
      const pref = conversationPreference(db, uid, body.id);
      const cutoff = (await pref.get()).get('hideBeforeMicros') ?? 0;
      const hidden = docs.length ? await db.getAll(...docs.map(doc => pref.collection('hidden').doc(doc.id))) : [];
      const matches = docs.flatMap((doc, index) => {
        const time = doc.get('createdAt');
        if (hidden[index]?.exists || time.seconds * 1_000_000 + Math.floor(time.nanoseconds / 1000) <= cutoff) return [];
        const text = doc.get('text');
        if (doc.get('unsentAt') || doc.get('type') === 'SYSTEM' || typeof text !== 'string') return [];
        const result = searchSnippet(text, needle);
        return result ? [{ id: doc.id, ...result }] : [];
      });
      if (!await isMember()) return writeJson(response, 403, { code: 'NOT_PARTICIPANT' });
      return writeJson(response, 200, { matches, scanned: docs.length,
        after: docs.length === 100 ? docs.at(-1).id : null });
    } catch (error) {
      return error?.code === 8 ? writeJson(response, 429, { code: 'SEARCH_QUOTA_EXCEEDED' })
        : writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
    }
  };
}
