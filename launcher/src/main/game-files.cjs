'use strict';

// Game files are not part of the installer. A signed index on Sapphire's server names one build per
// Minecraft version; each build's file list says where every file comes from: Mojang's own servers for
// Mojang's files, Sapphire's server (files/<sha256>) for the rest. Files land once in a content store
// and are hard-linked into a runtime folder per build, which the normal runtime contract check then
// verifies like any other client folder.
//
// <root>/game.json, game.json.sig   the last index whose signature checked, kept for offline starts
// <root>/manifests/<buildId>.json   build file lists, each pinned by the SHA-256 in the index
// <root>/objects/<aa>/<sha256>      downloaded files (.part while incomplete)
// <root>/builds/<buildId>/          runtime folders

const fs = require('node:fs/promises');
const { createReadStream: create_read_stream, createWriteStream: create_write_stream } = require('node:fs');
const path = require('node:path');
const { createHash: create_hash, createPublicKey: create_public_key, verify } = require('node:crypto');
const { createGunzip: create_gunzip } = require('node:zlib');
const { pipeline } = require('node:stream/promises');
const { Readable, Transform } = require('node:stream');
const { safeRelativePath: safe_relative_path, ContractError } = require('./runtime.cjs');

const SCHEMA = 1;
const CLOCK_TOLERANCE_MS = 10 * 60 * 1000;
const TIMESTAMP = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/;
const SHA256 = /^[0-9a-f]{64}$/;
const SHA1 = /^[0-9a-f]{40}$/;
const BUILD_ID = /^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/;
// Mojang's files come only from Mojang's own hosts.
const MOJANG_HOSTS = new Set([
  'libraries.minecraft.net',
  'resources.download.minecraft.net',
  'launcher.mojang.com',
  'piston-data.mojang.com',
  'piston-meta.mojang.com'
]);
const MAX_FILE = 2 * 1024 * 1024 * 1024;
const PARALLEL = 6;
const IDLE_MS = 30000;
const ATTEMPTS = 3;
const PRUNING = '.pruning-';

function fail(code, message) {
  throw new ContractError(code, message);
}

// The same checks, in the same order, as the reference verifier release_manifest_verify.mjs.
function signed_by_pinned_key(manifest_bytes, signature_bytes, pinned_keys) {
  let envelope;
  try {
    envelope = JSON.parse(Buffer.from(signature_bytes).toString('utf8'));
  } catch {
    return false;
  }
  if (!envelope || envelope.schema !== SCHEMA || !Array.isArray(envelope.signatures)) return false;
  for (const entry of envelope.signatures.slice(0, 8)) {
    if (!entry || entry.algorithm !== 'ed25519' || typeof entry.signature !== 'string') continue;
    const pinned = pinned_keys.find((key) => key.keyId === entry.keyId);
    if (!pinned) continue;
    const signature = Buffer.from(entry.signature, 'base64');
    const raw = Buffer.from(pinned.publicKey, 'base64');
    if (signature.length !== 64 || raw.length !== 32) continue;
    const key = create_public_key({
      key: { kty: 'OKP', crv: 'Ed25519', x: raw.toString('base64url') },
      format: 'jwk'
    });
    if (verify(null, manifest_bytes, key, signature)) return true;
  }
  return false;
}

function timestamp(value, field) {
  if (typeof value !== 'string' || !TIMESTAMP.test(value) || Number.isNaN(Date.parse(value)))
    fail('index-format', `Invalid ${field} timestamp`);
  return Date.parse(value);
}

function size_value(value) {
  return Number.isSafeInteger(value) && value >= 0 && value <= MAX_FILE;
}

/**
 * The signed index. fresh: the copy just fetched, which must be in date; a cached copy only needs its
 * signature, so files already downloaded still start offline.
 */
function verify_game_index({
  index_bytes, signature_bytes, pinned_keys, channel, last_sequence = 0, now = Date.now(), fresh = true
}) {
  if (!signed_by_pinned_key(index_bytes, signature_bytes, pinned_keys))
    fail('index-signature', 'Game file index is not signed by a pinned release key');
  let index;
  try {
    index = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(index_bytes));
  } catch {
    fail('index-format', 'Game file index is not valid JSON');
  }
  if (!index || typeof index !== 'object' || index.schema !== SCHEMA || index.kind !== 'sapphire-game')
    fail('index-format', 'Unknown game file index schema');
  if (channel && index.channel !== channel) fail('index-channel', 'Game file index is for a different channel');
  if (!Number.isSafeInteger(index.sequence) || index.sequence < 1) fail('index-format', 'Invalid sequence');
  if (index.sequence < last_sequence)
    fail('index-sequence', `Game file index sequence ${index.sequence} is older than ${last_sequence}`);
  const issued = timestamp(index.issued, 'issued');
  const expires = timestamp(index.expires, 'expires');
  if (fresh && issued > now + CLOCK_TOLERANCE_MS) fail('index-issued', 'Game file index is dated in the future');
  if (fresh && expires <= now) fail('index-expired', 'Game file index has expired');
  if (!Array.isArray(index.builds) || !Array.isArray(index.revokedBuilds) || index.builds.length > 64)
    fail('index-format', 'Invalid game file index lists');
  const manifest_path = new RegExp(`^releases/${index.channel}/game-[A-Za-z0-9._-]+\\.json$`);
  const versions = new Set();
  for (const build of index.builds) {
    if (
      !build ||
      typeof build.minecraftVersion !== 'string' ||
      !/^\d+\.\d+(?:\.\d+)?$/.test(build.minecraftVersion) ||
      versions.has(build.minecraftVersion) ||
      !BUILD_ID.test(build.buildId) ||
      !SHA256.test(build.contractSha256) ||
      typeof build.manifest !== 'string' ||
      !manifest_path.test(build.manifest) ||
      !size_value(build.size) ||
      !SHA256.test(build.sha256)
    )
      fail('index-format', 'Invalid build in the game file index');
    versions.add(build.minecraftVersion);
  }
  if (!index.revokedBuilds.every((id) => typeof id === 'string' && BUILD_ID.test(id)))
    fail('index-format', 'Invalid revoked build list');
  return index;
}

/** A build's file list, checked against the entry the signed index gives for it. */
function parse_build_manifest(bytes, build) {
  if (bytes.length !== build.size || create_hash('sha256').update(bytes).digest('hex') !== build.sha256)
    fail('manifest-hash', 'The build file list does not match the signed index');
  const manifest = JSON.parse(bytes.toString('utf8'));
  if (
    !manifest ||
    manifest.schema !== SCHEMA ||
    manifest.buildId !== build.buildId ||
    manifest.minecraftVersion !== build.minecraftVersion ||
    manifest.contractSha256 !== build.contractSha256 ||
    !Array.isArray(manifest.files) ||
    !manifest.files.length ||
    manifest.files.length > 100000
  )
    fail('manifest-format', 'Invalid build file list');
  const seen = new Set();
  for (const [index, file] of manifest.files.entries()) {
    const name = `files[${index}]`;
    if (!file || typeof file !== 'object') fail('manifest-format', `${name} must be an object`);
    safe_relative_path(file.path, `${name}.path`);
    const key = file.path.toLowerCase();
    if (seen.has(key)) fail('manifest-format', `${name} repeats ${file.path}`);
    seen.add(key);
    if (!size_value(file.size) || !SHA256.test(file.sha256)) fail('manifest-format', `${name} needs a size and SHA-256`);
    if (file.source === 'mojang') {
      let url;
      try {
        url = new URL(file.url);
      } catch {
        fail('manifest-format', `${name} has an invalid address`);
      }
      if (
        url.protocol !== 'https:' ||
        !MOJANG_HOSTS.has(url.hostname) ||
        url.port ||
        url.username ||
        url.password ||
        url.search ||
        url.hash ||
        !SHA1.test(file.sha1)
      )
        fail('manifest-format', `${name} must come from Mojang's servers`);
      if (file.encoding !== undefined) fail('manifest-format', `${name} has an unsupported encoding`);
    } else if (file.source === 'sapphire') {
      if (file.encoding !== undefined && (file.encoding !== 'gzip' || !size_value(file.transferSize)))
        fail('manifest-format', `${name} has an unsupported encoding`);
    } else fail('manifest-format', `${name} has an unknown source`);
  }
  const descriptor = manifest.files.find((file) => file.path === 'sapphire-runtime.json');
  if (!descriptor || descriptor.sha256 !== build.contractSha256)
    fail('manifest-format', 'The build file list must contain its runtime contract');
  return manifest;
}

function blob_path(file) {
  return `files/${file.sha256.slice(0, 2)}/${file.sha256}${file.encoding === 'gzip' ? '.gz' : ''}`;
}

function transfer_size(file) {
  return file.encoding === 'gzip' ? file.transferSize : file.size;
}

async function digest(filename) {
  const hash = create_hash('sha256');
  for await (const chunk of create_read_stream(filename)) hash.update(chunk);
  return hash.digest('hex');
}

async function file_size(filename) {
  try {
    const stat = await fs.stat(filename);
    return stat.isFile() ? stat.size : -1;
  } catch (error) {
    if (error.code === 'ENOENT' || error.code === 'ENOTDIR') return -1;
    throw error;
  }
}

class DownloadError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}

function abort_error(signal) {
  return signal?.reason instanceof DownloadError ? signal.reason : new DownloadError('cancelled', 'Download cancelled.');
}

/**
 * root: the runtime folder under the launcher's data folder. base_url: Sapphire's server.
 * pinned_keys: [{keyId, publicKey}] compiled into the launcher (or a test override).
 */
function create_game_files({
  root,
  base_url,
  channel,
  pinned_keys,
  fetch_impl = globalThis.fetch,
  now = () => Date.now(),
  link = fs.link,
  rename = fs.rename,
  in_use = null,
  parallel = PARALLEL,
  idle_ms = IDLE_MS
}) {
  const base = base_url.replace(/\/+$/, '');
  const index_file = path.join(root, 'game.json');
  const signature_file = path.join(root, 'game.json.sig');
  let index = null;
  let index_error = '';
  let index_queue = Promise.resolve();

  async function request(url, { signal, headers = {}, accept_partial = false } = {}) {
    const idle = new AbortController();
    const combined = signal ? AbortSignal.any([signal, idle.signal]) : idle.signal;
    let timer = setTimeout(() => idle.abort(new DownloadError('network', 'The server stopped responding.')), idle_ms);
    const touch = () => {
      clearTimeout(timer);
      timer = setTimeout(() => idle.abort(new DownloadError('network', 'The server stopped responding.')), idle_ms);
    };
    let response;
    try {
      response = await fetch_impl(url, { signal: combined, headers, redirect: 'follow', cache: 'no-store' });
    } catch (error) {
      clearTimeout(timer);
      if (signal?.aborted) throw abort_error(signal);
      if (idle.signal.aborted) throw idle.signal.reason;
      throw new DownloadError('network', `Could not reach ${new URL(url).hostname}.`);
    }
    if (!(response.ok || (accept_partial && response.status === 416))) {
      clearTimeout(timer);
      await response.body?.cancel().catch(() => {});
      throw new DownloadError(response.status === 404 ? 'missing' : 'server', `${new URL(url).hostname} answered ${response.status}.`);
    }
    return { response, touch, done: () => clearTimeout(timer), signal: combined, idle };
  }

  async function read_bytes(url, limit, signal) {
    const { response, touch, done, idle } = await request(url, { signal });
    const chunks = [];
    let total = 0;
    try {
      for await (const chunk of Readable.fromWeb(response.body)) {
        touch();
        total += chunk.length;
        if (total > limit) fail('index-format', 'The server sent a file that is too large');
        chunks.push(chunk);
      }
    } catch (error) {
      if (signal?.aborted) throw abort_error(signal);
      if (idle.signal.aborted) throw idle.signal.reason;
      if (error instanceof ContractError) throw error;
      throw new DownloadError('network', 'The download was interrupted.');
    } finally {
      done();
    }
    return Buffer.concat(chunks);
  }

  function accept(next) {
    index = next;
    index_error = '';
  }

  async function load_cached() {
    try {
      const [index_bytes, signature_bytes] = await Promise.all([fs.readFile(index_file), fs.readFile(signature_file)]);
      accept(verify_game_index({ index_bytes, signature_bytes, pinned_keys, channel, now: now(), fresh: false }));
    } catch (error) {
      if (error.code !== 'ENOENT') index_error = error.message;
    }
    return index;
  }

  // Fetches the index; keeps the cached one when the server is unreachable or offers an older one.
  function refresh_index({ signal } = {}) {
    // Startup, Play and Check files can overlap. Commit each signed index before evaluating the next one.
    const task = index_queue.then(() => read_index(signal));
    index_queue = task.catch(() => {});
    return task;
  }

  async function read_index(signal) {
    const url = `${base}/releases/${channel}/game.json`;
    const index_bytes = await read_bytes(url, 1024 * 1024, signal);
    const signature_bytes = await read_bytes(`${url}.sig`, 64 * 1024, signal);
    const next = verify_game_index({
      index_bytes, signature_bytes, pinned_keys, channel, last_sequence: index?.sequence ?? 0, now: now()
    });
    const changed = !index || next.sequence !== index.sequence;
    if (changed) {
      await fs.mkdir(root, { recursive: true });
      await fs.writeFile(`${signature_file}.tmp`, signature_bytes);
      await fs.writeFile(`${index_file}.tmp`, index_bytes);
      await fs.rename(`${signature_file}.tmp`, signature_file);
      await fs.rename(`${index_file}.tmp`, index_file);
    }
    accept(next);
    return { index, changed };
  }

  function build_for(version) {
    const build = index?.builds.find((item) => item.minecraftVersion === version);
    return build && !index.revokedBuilds.includes(build.buildId) ? build : null;
  }

  function folder(build) {
    return path.join(root, 'builds', build.buildId);
  }

  // True when the signed index names this exact build.
  function trusted(build_id, contract_hash) {
    return !!index?.builds.some(
      (build) =>
        build.buildId === build_id && build.contractSha256 === contract_hash && !index.revokedBuilds.includes(build_id)
    );
  }

  function revoked(build_id) {
    return !!index?.revokedBuilds.includes(build_id);
  }

  async function manifest_for(build, signal) {
    const cached = path.join(root, 'manifests', `${build.buildId}.json`);
    try {
      return parse_build_manifest(await fs.readFile(cached), build);
    } catch (error) {
      if (error.code !== 'ENOENT' && !(error instanceof ContractError) && !(error instanceof SyntaxError)) throw error;
    }
    const bytes = await read_bytes(`${base}/${build.manifest}`, 64 * 1024 * 1024, signal);
    const manifest = parse_build_manifest(bytes, build);
    await fs.mkdir(path.dirname(cached), { recursive: true });
    await fs.writeFile(`${cached}.tmp`, bytes);
    await fs.rename(`${cached}.tmp`, cached);
    return manifest;
  }

  function object_path(file) {
    return path.join(root, 'objects', file.sha256.slice(0, 2), file.sha256);
  }

  async function object_ready(file) {
    const filename = object_path(file);
    if ((await file_size(filename)) !== file.size) return false;
    if ((await digest(filename)) === file.sha256) return true;
    await fs.rm(filename, { force: true });
    return false;
  }

  // One attempt: resume the .part file when the server allows it, then check and store the file.
  async function transfer(file, { signal, on_bytes }) {
    const target = object_path(file);
    const gzip = file.encoding === 'gzip';
    const part = `${target}${gzip ? '.gz' : ''}.part`;
    const expected = transfer_size(file);
    await fs.mkdir(path.dirname(target), { recursive: true });
    let have = Math.max(0, await file_size(part));
    if (have > expected) {
      await fs.rm(part, { force: true });
      have = 0;
    }
    if (have < expected || expected === 0) {
      const url = file.source === 'mojang' ? file.url : `${base}/${blob_path(file)}`;
      const headers = have ? { Range: `bytes=${have}-` } : {};
      const { response, touch, done, idle } = await request(url, { signal, headers, accept_partial: true });
      try {
        if (response.status === 416) {
          await response.body?.cancel().catch(() => {});
          await fs.rm(part, { force: true });
          throw new DownloadError('retry', 'The partial download was out of date.');
        }
        const resumed = have > 0 && response.status === 206;
        if (have && !resumed) {
          on_bytes(-have);
          have = 0;
        }
        const counter = new Transform({
          transform(chunk, _, callback) {
            touch();
            have += chunk.length;
            if (have > expected) return callback(new DownloadError('size', 'The server sent more than expected.'));
            on_bytes(chunk.length);
            callback(null, chunk);
          }
        });
        await pipeline(Readable.fromWeb(response.body), counter, create_write_stream(part, { flags: resumed ? 'a' : 'w' }));
      } catch (error) {
        if (signal?.aborted) throw abort_error(signal);
        if (idle.signal.aborted) throw idle.signal.reason;
        if (error instanceof DownloadError) throw error;
        throw new DownloadError('network', 'The download was interrupted.');
      } finally {
        done();
      }
      if (have !== expected) throw new DownloadError('network', 'The download ended early.');
    }
    const temporary = `${target}.tmp`;
    try {
      if (gzip) await pipeline(create_read_stream(part), create_gunzip(), create_write_stream(temporary));
      else await fs.rename(part, temporary);
    } catch {
      await fs.rm(part, { force: true });
      await fs.rm(temporary, { force: true });
      on_bytes(-have);
      throw new DownloadError('damaged', 'A downloaded file was damaged.');
    }
    if ((await file_size(temporary)) !== file.size || (await digest(temporary)) !== file.sha256) {
      await fs.rm(part, { force: true });
      await fs.rm(temporary, { force: true });
      on_bytes(-have);
      throw new DownloadError('damaged', 'A downloaded file was damaged.');
    }
    await fs.rename(temporary, target);
    await fs.rm(part, { force: true });
  }

  async function fetch_object(file, options) {
    let last;
    for (let attempt = 0; attempt < ATTEMPTS; attempt += 1) {
      if (options.signal?.aborted) throw abort_error(options.signal);
      try {
        return await transfer(file, options);
      } catch (error) {
        last = error;
        if (options.signal?.aborted || error.code === 'cancelled') throw error;
        if (['missing', 'server'].includes(error.code) && attempt) throw error;
      }
    }
    throw last;
  }

  async function place(file, destination) {
    const target = path.join(destination, ...file.path.split('/'));
    await fs.mkdir(path.dirname(target), { recursive: true });
    await fs.rm(target, { force: true });
    try {
      await link(object_path(file), target);
    } catch {
      await fs.copyFile(object_path(file), target);
    }
  }

  /**
   * Makes the build's runtime folder complete. repair: also hash every file already there and replace
   * what changed. progress({done, total}) reports bytes to transfer.
   */
  async function install(build, { repair = false, signal, progress = () => {} } = {}) {
    const manifest = await manifest_for(build, signal);
    const destination = folder(build);
    await fs.mkdir(destination, { recursive: true });
    const needed = [];
    for (const file of manifest.files) {
      if (signal?.aborted) throw abort_error(signal);
      const target = path.join(destination, ...file.path.split('/'));
      const size = await file_size(target);
      if (size === file.size && (!repair || (await digest(target)) === file.sha256)) continue;
      needed.push(file);
    }
    // The runtime contract goes in last, so an unfinished folder never looks complete.
    needed.sort((a, b) =>
      (a.path === 'sapphire-runtime.json') - (b.path === 'sapphire-runtime.json') || transfer_size(b) - transfer_size(a)
    );
    const descriptor = needed.at(-1)?.path === 'sapphire-runtime.json' ? needed.pop() : null;
    if (descriptor) await fs.rm(path.join(destination, 'sapphire-runtime.json'), { force: true });
    // Files shared between builds, or listed twice, are fetched once.
    const missing = [];
    const checked = new Set();
    for (const file of needed) {
      if (checked.has(file.sha256)) continue;
      checked.add(file.sha256);
      if (!(await object_ready(file))) missing.push(file);
    }
    let total = 0;
    let done = 0;
    for (const file of missing) {
      total += transfer_size(file);
      const part = `${object_path(file)}${file.encoding === 'gzip' ? '.gz' : ''}.part`;
      done += Math.min(Math.max(0, await file_size(part)), transfer_size(file));
    }
    progress({ done, total });
    const queue = [...missing];
    const on_bytes = (count) => {
      done += count;
      progress({ done, total });
    };
    // The first failure stops the others from taking new files.
    const worker = async () => {
      while (queue.length) {
        const file = queue.shift();
        try {
          await fetch_object(file, { signal, on_bytes });
        } catch (error) {
          queue.length = 0;
          throw error;
        }
      }
    };
    const workers = Array.from({ length: Math.min(parallel, queue.length) }, worker);
    const failed = (await Promise.allSettled(workers)).find((result) => result.status === 'rejected');
    if (failed) throw failed.reason;
    for (const file of needed) await place(file, destination);
    if (descriptor) {
      if (!(await object_ready(descriptor))) await fetch_object(descriptor, { signal, on_bytes: () => {} });
      await place(descriptor, destination);
    }
    return { folder: destination, downloaded: missing.length, bytes: total };
  }

  // True when a program from the folder is running: Windows refuses to open a running program or a
  // loaded library (a game's java.exe and jvm.dll) for writing, though it may let the folder move.
  async function running_from(folder) {
    if (in_use) return in_use(folder);
    const pending = [folder];
    while (pending.length) {
      const current = pending.pop();
      for (const entry of await fs.readdir(current, { withFileTypes: true }).catch(() => [])) {
        const filename = path.join(current, entry.name);
        if (entry.isDirectory()) pending.push(filename);
        else if (entry.isFile() && /\.(?:exe|dll)$/i.test(entry.name)) {
          try {
            await (await fs.open(filename, 'r+')).close();
          } catch (error) {
            if (['EBUSY', 'EPERM', 'EACCES'].includes(error.code)) return true;
          }
        }
      }
    }
    return false;
  }

  // Moves a folder aside before deleting it. A folder a game is running from, or one Windows will not
  // move because a file in it is open, stays for a later prune.
  async function remove_unused(folder) {
    if (await running_from(folder)) return false;
    const aside = path.join(path.dirname(folder), `${PRUNING}${path.basename(folder).replace(/^\.pruning-/, '')}`);
    if (aside !== folder) {
      try {
        await rename(folder, aside);
      } catch {
        return false;
      }
    }
    await fs.rm(aside, { recursive: true, force: true }).catch(() => {});
    return true;
  }

  /**
   * Removes runtime folders the index no longer names and files no current build uses. keep: build
   * folders to leave, such as builds something outside the launcher still points at.
   */
  async function prune(keep = []) {
    if (!index) return;
    const current = new Set([...index.builds.map((build) => build.buildId), ...keep]);
    const builds_root = path.join(root, 'builds');
    for (const entry of await fs.readdir(builds_root, { withFileTypes: true }).catch(() => []))
      if (entry.isDirectory() && !current.has(entry.name)) await remove_unused(path.join(builds_root, entry.name));
    const used = new Set();
    for (const build of index.builds) {
      try {
        const manifest = parse_build_manifest(await fs.readFile(path.join(root, 'manifests', `${build.buildId}.json`)), build);
        for (const file of manifest.files) used.add(file.sha256);
      } catch {
        return; // a build whose list is not here yet may still need what is stored
      }
    }
    for (const name of await fs.readdir(path.join(root, 'manifests')).catch(() => []))
      if (!current.has(name.replace(/\.json$/, '')))
        await fs.rm(path.join(root, 'manifests', name), { force: true });
    const objects = path.join(root, 'objects');
    for (const prefix of await fs.readdir(objects).catch(() => []))
      for (const name of await fs.readdir(path.join(objects, prefix)).catch(() => []))
        if (SHA256.test(name) && !used.has(name)) await fs.rm(path.join(objects, prefix, name), { force: true });
  }

  return {
    load_cached,
    refresh_index,
    build_for,
    folder,
    trusted,
    revoked,
    install,
    prune,
    get index() {
      return index;
    },
    get index_error() {
      return index_error;
    }
  };
}

module.exports = {
  signed_by_pinned_key,
  create_game_files,
  verify_game_index,
  parse_build_manifest,
  blob_path,
  DownloadError,
  MOJANG_HOSTS
};
