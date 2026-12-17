// Lightweight fixed-window rate limiter backed by Firestore transactions (Vercel-safe).
export async function checkRateLimit(firebase, { uid, bucket, limit, windowMs, now = Date.now }) {
  const ref = firebase.db.collection('rateLimits').doc(`${uid}_${bucket}`);
  const currentMs = now();
  return firebase.db.runTransaction(async tx => {
    const snap = await tx.get(ref);
    const data = snap.exists ? snap.data() : null;
    const windowStartMs = typeof data?.windowStartMs === 'number' ? data.windowStartMs : 0;
    const count = typeof data?.count === 'number' ? data.count : 0;

    if (!snap.exists || currentMs - windowStartMs >= windowMs) {
      tx.set(ref, { uid, bucket, windowStartMs: currentMs, count: 1 });
      return { allowed: true, remaining: Math.max(0, limit - 1), retryAfterSeconds: 0 };
    }

    if (count >= limit) {
      const retryAfterMs = Math.max(1000, windowStartMs + windowMs - currentMs);
      return { allowed: false, remaining: 0, retryAfterSeconds: Math.ceil(retryAfterMs / 1000) };
    }

    tx.set(ref, { uid, bucket, windowStartMs, count: count + 1 });
    return { allowed: true, remaining: Math.max(0, limit - count - 1), retryAfterSeconds: 0 };
  });
}
