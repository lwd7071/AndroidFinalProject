import { createHash } from 'node:crypto';

export function cloudinarySigning(env) {
  const { CLOUDINARY_CLOUD_NAME: cloud, CLOUDINARY_API_KEY: key, CLOUDINARY_API_SECRET: secret } = env;
  if (!cloud || !/^[a-z0-9_-]+$/i.test(cloud) || !key || !secret) return null;

  function signed(params) {
    const fields = { ...params, timestamp: Math.floor(Date.now() / 1000).toString() };
    const string = Object.keys(fields).sort().map(name => `${name}=${fields[name]}`).join('&');
    const signature = createHash('sha256').update(string + secret).digest('hex');
    return new URLSearchParams({ ...fields, signature, api_key: key });
  }
  return { base: `https://api.cloudinary.com/v1_1/${cloud}`, signed };
}

export function cloudinaryWallpaper(env = process.env, fetcher = fetch) {
  const signing = cloudinarySigning(env);
  if (!signing) return null;
  const { signed } = signing;
  const base = `${signing.base}/image`;

  async function call(method, params) {
    return fetcher(`${base}/${method}`, {
      method: 'POST', body: params, redirect: 'error', signal: AbortSignal.timeout(12_000),
    });
  }

  return {
    async put(id, image) {
      const params = signed({ public_id: id, type: 'authenticated', overwrite: 'false', allowed_formats: 'jpg' });
      const data = new FormData();
      for (const [name, value] of params) data.append(name, value);
      data.append('file', new Blob([image], { type: 'image/jpeg' }), 'wallpaper.jpg');
      const response = await call('upload', data);
      if (!response.ok) throw new Error('Wallpaper upload failed');
      const result = await response.json();
      if (result.type !== 'authenticated' || result.public_id !== id || result.format !== 'jpg'
          || result.width > 1600 || result.height > 1600) throw new Error('Invalid wallpaper response');
    },

    async get(id) {
      const expiry = Math.floor(Date.now() / 1000) + 45;
      const params = signed({ public_id: id, type: 'authenticated', format: 'jpg', expires_at: String(expiry) });
      const response = await fetcher(`${base}/download?${params}`, {
        redirect: 'error', signal: AbortSignal.timeout(10_000),
      });
      if (!response.ok || !response.headers.get('content-type')?.startsWith('image/jpeg')) {
        throw new Error('Wallpaper unavailable');
      }
      return response;
    },

    async remove(id) {
      const response = await call('destroy', signed({ public_id: id, type: 'authenticated', invalidate: 'true' }));
      if (!response.ok) throw new Error('Wallpaper deletion failed');
      const { result } = await response.json();
      if (result !== 'ok' && result !== 'not found') throw new Error('Wallpaper deletion failed');
    },
  };
}
