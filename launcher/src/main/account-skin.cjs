'use strict';

async function download(url, limit, fetch_impl) {
  const response = await fetch_impl(url, { redirect: 'error', signal: AbortSignal.timeout(5000) });
  if (!response.ok || !response.body) {
    await response.body?.cancel();
    return null;
  }
  const reader = response.body.getReader();
  const chunks = [];
  let size = 0;
  for (;;) {
    const { value, done } = await reader.read();
    if (done) return Buffer.concat(chunks, size);
    size += value.byteLength;
    if (size > limit) {
      await reader.cancel();
      return null;
    }
    chunks.push(value);
  }
}

async function minecraft_skin(uuid, fetch_impl) {
  const data = await download(`https://sessionserver.mojang.com/session/minecraft/profile/${uuid}`, 64 * 1024, fetch_impl);
  if (!data) return null;
  const profile = JSON.parse(data);
  if (profile.id !== uuid || !Array.isArray(profile.properties)) return null;
  const encoded = profile.properties.find((property) => property?.name === 'textures')?.value;
  if (typeof encoded !== 'string') return null;
  const url = JSON.parse(Buffer.from(encoded, 'base64'))?.textures?.SKIN?.url;
  if (typeof url !== 'string' || !/^https?:\/\/textures\.minecraft\.net\/texture\/[a-f0-9]{32,64}$/.test(url)) return null;
  const png = await download(url.replace(/^http:/, 'https:'), 256 * 1024, fetch_impl);
  const signature = '89504e470d0a1a0a';
  if (!png || png.length < 24 || png.toString('hex', 0, 8) !== signature || png.toString('ascii', 12, 16) !== 'IHDR')
    return null;
  const width = png.readUInt32BE(16), height = png.readUInt32BE(20);
  return width === 64 && (height === 64 || height === 32) ? png : null;
}

// Windows native images use premultiplied BGRA. Only the face and its hat layer
// are needed by the in-game list, never the rest of the downloaded skin.
function skin_head(png, native_image) {
  if (!png) return null;
  try {
    const image = native_image.createFromBuffer(png);
    const { width, height } = image.getSize();
    if (width !== 64 || (height !== 32 && height !== 64)) return null;
    const pixels = image.toBitmap();
    if (pixels.length !== width * height * 4) return null;
    const face = Buffer.alloc(8 * 8 * 3);
    let i = 0;
    for (let y = 8; y < 16; y++) {
      for (let x = 8; x < 16; x++) {
        const base = (y * width + x) * 4;
        const hat = base + 32 * 4;
        const uncovered = 1 - pixels[hat + 3] / 255;
        for (let c = 2; c >= 0; c--)
          face[i++] = Math.min(255, Math.round(pixels[base + c] * uncovered + pixels[hat + c]));
      }
    }
    return face.toString('hex');
  } catch {
    return null;
  }
}

function create_skin_cache(fetch_impl = globalThis.fetch) {
  const cache = new Map();
  function skin(uuid) {
    if (!/^[a-f0-9]{32}$/.test(uuid)) return null;
    const existing = cache.get(uuid);
    const now = Date.now();
    if (existing?.expires > now) return existing.result;
    if (cache.size >= 32) cache.delete(cache.keys().next().value);
    const entry = { expires: now + 60_000, result: null };
    entry.result = minecraft_skin(uuid, fetch_impl).catch(() => null).then(png => {
      entry.png = png;
      return png;
    });
    cache.set(uuid, entry);
    return entry.result;
  }
  // Opening the game never waits for a skin request or starts a new one.
  skin.head = (uuid, native_image) => skin_head(cache.get(uuid)?.png, native_image);
  return skin;
}

module.exports = { create_skin_cache };
