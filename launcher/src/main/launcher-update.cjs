'use strict';

const fs = require('node:fs/promises');
const { createReadStream, createWriteStream } = require('node:fs');
const { createHash } = require('node:crypto');
const { Readable, Transform } = require('node:stream');
const { pipeline } = require('node:stream/promises');
const path = require('node:path');
const { signed_by_pinned_key } = require('./game-files.cjs');

const interval = 30 * 60_000;
// Linux has a channel for each kind of package, every other channel holds the Windows installer.
const packages = {
  'linux-deb': { kind: 'deb-package', name: 'sapphire.deb' },
  'linux-pacman': { kind: 'pacman-package', name: 'sapphire.pkg.tar.zst' },
  'linux-rpm': { kind: 'rpm-package', name: 'sapphire.rpm' }
};
const installer_for = (channel) => packages[channel] || { kind: 'nsis-installer', name: 'sapphire-setup.exe' };
const timestamp = /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$/;

function compare_versions(left, right) {
  const parts = (value) => {
    if (typeof value !== 'string' || !/^\d+\.\d+\.\d+$/.test(value)) throw new Error('Invalid launcher version');
    return value.split('.').map(BigInt);
  };
  const a = parts(left);
  const b = parts(right);
  for (let i = 0; i < a.length; i++) {
    if (a[i] !== b[i]) return a[i] < b[i] ? -1 : 1;
  }
  return 0;
}

function verify_manifest(bytes, signature, keys, channel) {
  if (!signed_by_pinned_key(bytes, signature, keys)) throw new Error('Invalid release signature');
  const manifest = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(bytes));
  const { download, version, minimumVersion } = manifest.launcher;
  const installer = installer_for(channel);
  const directory = channel === 'live' ? 'downloads' : 'downloads/' + channel;
  if (manifest.schema !== 1 || manifest.channel !== channel ||
      !Number.isSafeInteger(manifest.sequence) || manifest.sequence < 1 ||
      ![manifest.issued, manifest.expires].every(time => timestamp.test(time) && Number.isFinite(Date.parse(time))) ||
      Date.parse(manifest.expires) <= Date.parse(manifest.issued) ||
      ![manifest.notes, manifest.builds, manifest.revokedBuilds].every(Array.isArray) ||
      compare_versions(version, minimumVersion) < 0 || download.kind !== installer.kind ||
      download.name !== installer.name || download.path !== directory + '/' + installer.name ||
      !Number.isSafeInteger(download.size) || download.size < 1 || download.size > 2 ** 31 ||
      typeof download.sha256 !== 'string' || !/^[0-9a-f]{64}$/.test(download.sha256))
    throw new Error('Invalid launcher manifest');
  return manifest;
}

function current(manifest) {
  return Date.parse(manifest.issued) <= Date.now() + 600_000 && Date.parse(manifest.expires) > Date.now();
}

async function verified_file(file, download) {
  try {
    if ((await fs.stat(file)).size !== download.size) return false;
    const hash = createHash('sha256');
    for await (const bytes of createReadStream(file)) hash.update(bytes);
    return hash.digest('hex') === download.sha256;
  } catch {
    return false;
  }
}

function create_launcher_update({ base_url, channel, keys, version, cache, busy, external_game = async () => false,
  handoff, publish, progress = () => {}, fetch_impl = fetch }) {
  const base = new URL(base_url);
  if ((base.origin !== 'https://sapphireclient.com' &&
      !(base.protocol === 'http:' && ['127.0.0.1', '[::1]', 'localhost'].includes(base.hostname))) ||
      !/^[a-z][a-z0-9-]{0,31}$/.test(channel)) throw new Error('Invalid update server or channel');
  const file = path.join(cache, installer_for(channel).name);
  const receipt = path.join(cache, 'release.json');
  const partial = file + '.part';
  let latest, ready, checking, timer, controller;
  let stopped = false;
  let applying = false;

  async function response(relative, timeout, signal) {
    const result = await fetch_impl(new URL(relative, base.origin).href, {
      redirect: 'error', cache: 'no-store', signal: AbortSignal.any([signal, AbortSignal.timeout(timeout)])
    });
    if (!result.ok || !result.body) {
      await result.body?.cancel();
      throw new Error('Release unavailable');
    }
    return result.body;
  }

  async function small(relative, limit, signal) {
    const chunks = [];
    let size = 0;
    for await (const chunk of Readable.fromWeb(await response(relative, 6000, signal))) {
      size += chunk.length;
      if (size > limit) throw new Error('Release metadata too large');
      chunks.push(chunk);
    }
    return Buffer.concat(chunks);
  }

  function set_ready(value) {
    if (ready === value) return;
    ready = value;
    publish(!!value);
  }

  function newer(manifest) {
    return current(manifest) && compare_versions(manifest.launcher.version, version) > 0;
  }

  async function download_installer(download, signal) {
    const hash = createHash('sha256');
    let size = 0;
    let last = 0;
    const report = () => progress({ version: latest.launcher.version, done: size, total: download.size });
    report();
    const measure = new Transform({ transform(chunk, encoding, done) {
      size += chunk.length;
      if (size > download.size) return done(new Error('Installer too large'));
      hash.update(chunk);
      if (!signal.aborted && (size === download.size || Date.now() - last >= 150)) {
        last = Date.now();
        report();
      }
      done(null, chunk);
    } });
    try {
      const body = await response(download.path, 15 * 60_000, signal);
      await pipeline(Readable.fromWeb(body), measure, createWriteStream(partial, { mode: 0o600 }), { signal });
      if (size !== download.size || hash.digest('hex') !== download.sha256) throw new Error('Invalid installer');
      await fs.rename(partial, file);
    } finally {
      await fs.rm(partial, { force: true });
    }
  }

  async function refresh(signal, offerOnly, acceptedVersion) {
    if (await external_game() || busy() || signal.aborted) return;
    if (!latest) {
      // The signed receipt also preserves the highest accepted sequence across restarts.
      let record;
      try {
        record = JSON.parse(await fs.readFile(receipt, 'utf8'));
        latest = verify_manifest(Buffer.from(record.manifest), Buffer.from(record.signature), keys, channel);
      } catch (error) {
        if (error.code && error.code !== 'ENOENT') throw error;
        // A missing or unreadable signature can be repaired by a fresh signed release.
      }
      if (latest && newer(latest) && await verified_file(file, latest.launcher.download) && !signal.aborted)
        set_ready(latest);
    }
    if (signal.aborted || applying) return;
    const relative = 'releases/' + channel + '/manifest.json';
    const [bytes, signature] = await Promise.all([
      small(relative, 1024 * 1024, signal), small(relative + '.sig', 64 * 1024, signal)
    ]);
    const next = verify_manifest(bytes, signature, keys, channel);
    if (!current(next) || compare_versions(next.launcher.version, version) < 0 ||
        (latest && (next.sequence < latest.sequence ||
          compare_versions(next.launcher.version, latest.launcher.version) < 0 ||
          (next.sequence === latest.sequence && JSON.stringify(next) !== JSON.stringify(latest))))) return;
    if (signal.aborted || applying) return;
    if (!latest || next.sequence > latest.sequence) {
      set_ready(null);
      await fs.mkdir(cache, { recursive: true, mode: 0o700 });
      await fs.writeFile(receipt + '.tmp', JSON.stringify({ manifest: bytes.toString(), signature: signature.toString() }));
      await fs.rename(receipt + '.tmp', receipt);
      latest = next;
    }
    if (!newer(latest)) {
      set_ready(null);
      await fs.rm(file, { force: true });
      await fs.rm(partial, { force: true });
      return;
    }
    if (busy() || signal.aborted) return;
    if (offerOnly || (acceptedVersion && latest.launcher.version !== acceptedVersion)) return latest.launcher.version;
    if (ready) return;
    const { download } = latest.launcher;
    if (!await verified_file(file, download)) await download_installer(download, signal);
    if (!signal.aborted && !busy() && newer(latest)) set_ready(latest);
  }

  function check({ offerOnly = false, acceptedVersion } = {}) {
    if (ready && !current(ready)) set_ready(null);
    if (busy() || stopped || applying || checking) return checking;
    controller = new AbortController();
    checking = refresh(controller.signal, offerOnly, acceptedVersion).catch(() => {}).finally(() => {
      controller.abort();
      controller = null;
      checking = null;
    });
    return checking;
  }

  return {
    check,
    start(options) {
      timer = setInterval(check, interval);
      timer.unref();
      return check(options);
    },
    suspend() { controller?.abort(); },
    stop() { stopped = true; clearInterval(timer); controller?.abort(); },
    get ready() { return !!ready && newer(ready); },
    get version() { return ready?.launcher.version; },
    get applying() { return applying; },
    async apply() {
      if (!this.ready || busy() || stopped || applying) return false;
      applying = true;
      controller?.abort();
      try {
        const candidate = ready;
        if (!await verified_file(file, candidate.launcher.download)) {
          set_ready(null);
          return false;
        }
        if (await external_game() || busy() || stopped || candidate !== ready || !newer(candidate)) return false;
        await handoff(file);
        return true;
      } catch {
        return false;
      } finally {
        applying = false;
      }
    }
  };
}

module.exports = { compare_versions, verify_manifest, create_launcher_update };
