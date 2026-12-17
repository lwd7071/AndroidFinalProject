import { createHash } from 'node:crypto';
import { authenticatedUid, fail, readJson, writeJson } from './http.js';

const invalid = [400, 'INVALID_USERNAME', 'Enter a valid username.'];
const credentials = [401, 'ERROR_INVALID_CREDENTIAL', 'Invalid username or password.'];
const session = [401, 'UNAUTHENTICATED', 'Sign in again.'];
const taken = [409, 'USERNAME_TAKEN', 'This username is already in use.'];
const unavailable = [503, 'ERROR_OPERATION_NOT_ALLOWED', 'Username sign-in is unavailable.'];
const limited = [429, 'ERROR_TOO_MANY_REQUESTS', 'Try again later.'];

function normalize(value) {
  const trimmed = typeof value === 'string' ? value.trim() : '';
  return /^[a-zA-Z][a-zA-Z0-9_]{2,23}$/.test(trimmed) ? trimmed.toLowerCase() : null;
}

function digest(value) {
  return createHash('sha256').update(value).digest('hex');
}

export async function verifyFirebasePassword(email, password) {
  const key = process.env.FIREBASE_WEB_API_KEY;
  if (!key) throw new Error('Missing Firebase web API key');
  const url = new URL('https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword');
  url.searchParams.set('key', key);
  const result = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, returnSecureToken: true }),
    redirect: 'error',
    signal: AbortSignal.timeout(8_000),
  });
  const body = await result.json();
  if (result.ok) return body.idToken && !body.mfaPendingCredential ? body.idToken : null;
  const code = body.error?.message?.split(' : ')[0];
  if (['INVALID_LOGIN_CREDENTIALS', 'INVALID_PASSWORD', 'EMAIL_NOT_FOUND', 'USER_DISABLED'].includes(code)) return null;
  throw new Error('Firebase password verification unavailable');
}

export function createUsernameHandler(getFirebase, rateLimit, verifyPassword) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return fail(response, [405, 'METHOD_NOT_ALLOWED', 'Use POST.']);
    }
    const input = await readJson(request, 4096);
    const action = input?.action;
    if (!['read', 'save', 'signIn'].includes(action)) return fail(response, invalid);
    const username = normalize(input.username);
    if (action !== 'read' && !username) return fail(response, invalid);
    try {
      const firebase = getFirebase();
      const names = firebase.db.collection('loginUsernames');
      const owners = firebase.db.collection('loginUsernameOwners');
      if (action === 'signIn') {
        if (typeof input.password !== 'string' || !input.password || input.password.length > 4096) {
          return fail(response, credentials);
        }
        const forwardedIp = request.headers['x-vercel-forwarded-for'];
        const ip = typeof forwardedIp === 'string' ? forwardedIp : request.socket?.remoteAddress ?? 'unknown';
        const ipLimit = await rateLimit(firebase, { uid: digest(ip), bucket: 'username_ip', limit: 30, windowMs: 60_000 });
        if (!ipLimit.allowed) return fail(response, limited);
        const nameLimit = await rateLimit(firebase, {
          uid: digest(username), bucket: 'username_name', limit: 12, windowMs: 60_000,
        });
        if (!nameLimit.allowed) return fail(response, limited);
        const name = names.doc(username);
        const uid = (await name.get()).data()?.uid;
        if (!uid) return fail(response, credentials);
        const user = await firebase.auth.getUser(uid).catch(error => {
          if (error?.code === 'auth/user-not-found') return null;
          throw error;
        });
        if (!user?.email || user.disabled || !user.providerData.some(item => item.providerId === 'password')
            || user.multiFactor?.enrolledFactors?.length) return fail(response, credentials);
        const token = await verifyPassword(user.email, input.password);
        if (!token) return fail(response, credentials);
        const verified = await firebase.auth.verifyIdToken(token, true);
        if (verified.uid !== uid || verified.firebase?.sign_in_provider !== 'password'
            || (await name.get()).data()?.uid !== uid) return fail(response, credentials);
        return writeJson(response, 200, { customToken: await firebase.auth.createCustomToken(uid) });
      }

      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return fail(response, session);
      const user = await firebase.auth.getUser(uid);
      if (!user.providerData.some(item => item.providerId === 'password')) return fail(response, credentials);
      const owner = owners.doc(uid);
      if (action === 'read') return writeJson(response, 200, { username: (await owner.get()).data()?.username ?? null });

      const saved = await firebase.db.runTransaction(async tx => {
        const name = names.doc(username);
        const previous = (await tx.get(owner)).data()?.username;
        const claimed = (await tx.get(name)).data()?.uid;
        if (claimed && claimed !== uid) return false;
        if (previous && previous !== username) {
          const old = names.doc(previous);
          if ((await tx.get(old)).data()?.uid === uid) tx.delete(old);
        }
        tx.set(name, { uid });
        tx.set(owner, { username });
        return true;
      });
      return saved ? writeJson(response, 200, { username }) : fail(response, taken);
    } catch {
      return fail(response, unavailable);
    }
  };
}
