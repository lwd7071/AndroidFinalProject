import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { Readable } from 'node:stream';

function makeResponse() {
  const headers = {};
  let status = null;
  let body = null;
  return {
    setHeader(name, value) { headers[name.toLowerCase()] = value; },
    writeHead(code, extra) {
      status = code;
      if (extra) for (const [k, v] of Object.entries(extra)) headers[k.toLowerCase()] = v;
    },
    end(raw) { body = raw ? JSON.parse(raw) : null; },
    result() { return { status, allow: headers.allow ?? null, body }; },
  };
}

test('all backend API endpoints return 405 with Allow header, {code, message} body, and contract docs', async () => {
  const apiDir = new URL('../api/', import.meta.url);
  const contracts = readFileSync(new URL('../../docs/CONTRACTS.md', import.meta.url), 'utf8');
  const readme = readFileSync(new URL('../README.md', import.meta.url), 'utf8');
  const files = readdirSync(apiDir).filter(f => f.endsWith('.js')).sort();
  assert.ok(files.length >= 10);

  for (const file of files) {
    const route = `/api/${file.replace(/\.js$/, '')}`;
    const mod = await import(new URL(file, apiDir));
    const req = Readable.from([]);
    req.method = 'DELETE';
    req.headers = {};
    const res = makeResponse();
    await mod.default(req, res);
    const { status, allow, body } = res.result();
    assert.equal(status, 405, `${route} should return 405`);
    assert.ok(allow && allow.length > 0, `${route} 405 must include Allow header`);
    assert.equal(body?.code, 'METHOD_NOT_ALLOWED', `${route} must return METHOD_NOT_ALLOWED`);
    assert.equal(typeof body?.message, 'string', `${route} 405 body must include message`);
    assert.ok(body.message.length > 0, `${route} 405 message must be non-empty`);
    assert.equal('status' in body, false, `${route} error body must not duplicate HTTP status`);
    assert.ok(contracts.includes(route), `${route} must be documented in docs/CONTRACTS.md`);
    assert.ok(readme.includes(route), `${route} must be documented in backend/README.md`);
  }
});
