import { authenticatedUid, fail, isDocumentId, readJson, writeJson } from './http.js';

const REPORT_REASONS = new Set(['SPAM', 'HARASSMENT', 'SCAM', 'INAPPROPRIATE', 'OTHER']);
const MAX_DETAILS_LEN = 500;

const errors = {
  method: [405, 'METHOD_NOT_ALLOWED', 'Use POST for safety actions.'],
  unauthorized: [401, 'UNAUTHENTICATED', 'A valid Firebase ID token is required.'],
  invalid: [400, 'INVALID_PAYLOAD', 'Expected a valid safety action payload.'],
  notFound: [404, 'USER_NOT_FOUND', 'Target user does not exist.'],
  rateLimited: [429, 'RATE_LIMITED', 'Too many report requests. Please try again later.'],
  unavailable: [503, 'TEMPORARY_UNAVAILABLE', 'Safety service is temporarily unavailable.'],
};

function parseBody(body, uid) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) return null;
  const { action, targetUid } = body;
  if (!['block', 'unblock', 'report'].includes(action)) return null;
  if (!isDocumentId(targetUid) || targetUid === uid) return null;

  if (action === 'report') {
    const reason = typeof body.reason === 'string' ? body.reason.trim().toUpperCase() : '';
    if (!REPORT_REASONS.has(reason)) return null;
    const details = typeof body.details === 'string' ? body.details.trim() : '';
    if (details.length > MAX_DETAILS_LEN) return null;
    const conversationId = body.conversationId == null ? null
      : (isDocumentId(body.conversationId) ? body.conversationId : undefined);
    if (conversationId === undefined) return null;
    return { action, targetUid, reason, details, conversationId };
  }

  return { action, targetUid };
}

export function createSafetyHandler(getFirebase, { now = Date.now, rateLimiter = null } = {}) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, errors.method);
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return fail(response, errors.unauthorized);

      const input = parseBody(await readJson(request), uid);
      if (!input) return fail(response, errors.invalid);

      const { db, serverTimestamp } = firebase;

      if (input.action === 'report') {
        if (rateLimiter) {
          const limit = await rateLimiter(firebase, { uid, bucket: 'safety_report', limit: 5, windowMs: 3_600_000, now });
          if (!limit.allowed) {
            response.setHeader('Retry-After', String(limit.retryAfterSeconds));
            return fail(response, errors.rateLimited);
          }
        }
        const target = await db.collection('users').doc(input.targetUid).get();
        if (!target.exists) return fail(response, errors.notFound);
        const reportRef = db.collection('reports').doc();
        await db.runTransaction(async tx => {
          tx.set(reportRef, {
            reporterUid: uid,
            targetUid: input.targetUid,
            reason: input.reason,
            details: input.details,
            ...(input.conversationId ? { conversationId: input.conversationId } : {}),
            status: 'OPEN',
            createdAt: serverTimestamp(),
          });
        });
        return writeJson(response, 200, { ok: true, reportId: reportRef.id });
      }

      const targetRef = db.collection('users').doc(input.targetUid);
      const blockedRef = db.collection('users').doc(uid).collection('blocked').doc(input.targetUid);
      const blockedByRef = db.collection('users').doc(input.targetUid).collection('blockedBy').doc(uid);

      const result = await db.runTransaction(async tx => {
        if (input.action === 'block') {
          const target = await tx.get(targetRef);
          if (!target.exists) return { error: errors.notFound };
          const stamp = serverTimestamp();
          tx.set(blockedRef, { targetUid: input.targetUid, blockedAt: stamp });
          tx.set(blockedByRef, { uid, blockedAt: stamp });
          return { ok: true, blocked: true, targetUid: input.targetUid };
        }
        // unblock is idempotent
        tx.delete(blockedRef);
        tx.delete(blockedByRef);
        return { ok: true, blocked: false, targetUid: input.targetUid };
      });

      if (result.error) return fail(response, result.error);
      return writeJson(response, 200, result);
    } catch {
      return fail(response, errors.unavailable);
    }
  };
}
