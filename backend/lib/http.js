const invalidTokenCodes = new Set([
  'auth/argument-error', 'auth/invalid-argument', 'auth/invalid-id-token', 'auth/id-token-expired',
  'auth/id-token-revoked', 'auth/user-disabled', 'auth/user-not-found',
]);

export async function authenticatedUid(request, auth) {
  const header = request.headers.authorization;
  const bearer = typeof header === 'string' && /^Bearer ([^\s,]+)$/i.exec(header);
  if (!bearer) return null;
  try {
    const { uid } = await auth.verifyIdToken(bearer[1], true);
    return isDocumentId(uid) ? uid : null;
  } catch (error) {
    if (invalidTokenCodes.has(error?.code)) return null;
    throw error;
  }
}

export function isDocumentId(value) {
  return typeof value === 'string' && value.length > 0 && Buffer.byteLength(value) <= 1500
    && !value.includes('/') && !value.includes('\0') && value !== '.' && value !== '..'
    && !(value.startsWith('__') && value.endsWith('__'));
}

export async function readJson(request, limit = 32 * 1024) {
  const contentType = request.headers['content-type'];
  if (typeof contentType !== 'string' || contentType.split(';')[0].trim().toLowerCase() !== 'application/json') {
    return null;
  }
  if (Number(request.headers['content-length']) > limit) return null;

  try {
    let body = request.body;
    if (body === undefined) {
      const chunks = [];
      let size = 0;
      for await (const chunk of request.iterator({ destroyOnReturn: false })) {
        size += chunk.length;
        if (size > limit) return null;
        chunks.push(chunk);
      }
      body = Buffer.concat(chunks);
    }
    if (Buffer.isBuffer(body) || typeof body === 'string') {
      if (Buffer.byteLength(body) > limit) return null;
      body = JSON.parse(body.toString());
    }
    return body;
  } catch {
    return null;
  }
}

export function writeJson(response, status, body) {
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
  response.end(JSON.stringify(body));
}

export function fail(response, [status, code, message]) {
  writeJson(response, status, { code, message });
}
