'use strict';

// Prepare game uses Astatine's headless mode to build graphics, class and texture caches.
// The run plays in a temporary game folder filled from the player's own and writes its
// caches straight into the player's game folder (-Dsapphire.cacheRoot). Each success is stamped
// with a key of the build, the GPU and its driver, and the resource packs.

const fs = require('node:fs/promises');
const path = require('node:path');
const { createHash: create_hash, randomBytes: random_bytes } = require('node:crypto');
const { local_profile, create_session } = require('./account-profile.cjs');

const TIMEOUT = 6 * 60 * 1000;
const PROFILE_NAME = 'Player';
const SKIPPED_CONFIG = /^(?:sapphire-staff-keys\.txt|sapphire-profile-.*)$/i;
const CACHE_FILES = Object.freeze(['pipelines.bin', 'pipelines.bin.keys']);
const GENERIC_FAILURE = 'Could not optimize the game.';
const DYNAMIC_FPS_OFF = '{"enabled": false, "download_natives": false}\n';

class WarmupError extends Error {}

// ---- Cache key -------------------------------------------------------------------------------

/** The active GPU (or the first) from app.getGPUInfo('basic'), or 'unknown'. */
function gpu_identity(info) {
  const devices = Array.isArray(info?.gpuDevice) ? info.gpuDevice : [];
  const device = devices.find((item) => item?.active) || devices[0];
  if (!device || device.vendorId === undefined || device.deviceId === undefined) return 'unknown';
  return `${device.vendorId}:${device.deviceId}:${device.driverVersion || ''}`;
}

/** The resourcePacks:[...] list of an options.txt, in order. */
function read_pack_names(options_text) {
  const line = String(options_text || '')
    .split(/\r?\n/)
    .find((item) => item.startsWith('resourcePacks:'));
  if (!line) return [];
  try {
    const names = JSON.parse(line.slice('resourcePacks:'.length));
    return Array.isArray(names) ? names.filter((name) => typeof name === 'string') : [];
  } catch {
    return [];
  }
}

/** Each named pack with its size and mtimeMs from the folder; a missing pack is its name only. */
async function pack_set(folder, names, stat = (file) => fs.stat(file)) {
  const packs = [];
  for (const name of names) {
    const file = name.replace(/^file\//, '');
    if (!file || file.includes('..') || path.isAbsolute(file) || file.includes('\0')) {
      packs.push({ name });
      continue;
    }
    try {
      const info = await stat(path.join(folder, file));
      packs.push({ name, size: info.size, mtimeMs: info.mtimeMs });
    } catch {
      packs.push({ name });
    }
  }
  return packs;
}

function warmup_key({ build_id, gpu, packs }) {
  return create_hash('sha256')
    .update(JSON.stringify({ build: String(build_id || ''), gpu: gpu || 'unknown', packs: packs || [] }))
    .digest('hex');
}

// ---- Stamp file ------------------------------------------------------------------------------

function empty_store() {
  return { prepared: {}, dismissed: {} };
}

function plain(value) {
  return !!value && typeof value === 'object' && !Array.isArray(value);
}

async function read_store(file) {
  let value;
  try {
    value = JSON.parse(await fs.readFile(file, 'utf8'));
  } catch {
    return empty_store();
  }
  const store = empty_store();
  if (!plain(value)) return store;
  if (plain(value.prepared))
    for (const [version, stamp] of Object.entries(value.prepared))
      if (plain(stamp) && typeof stamp.key === 'string')
        store.prepared[version] = { key: stamp.key, at: typeof stamp.at === 'string' ? stamp.at : '' };
  if (plain(value.dismissed))
    for (const [version, key] of Object.entries(value.dismissed))
      if (typeof key === 'string') store.dismissed[version] = key;
  return store;
}

async function write_store(file, store) {
  await fs.mkdir(path.dirname(file), { recursive: true });
  const temporary = path.join(path.dirname(file), 'warmup.next.json');
  await fs.writeFile(temporary, JSON.stringify(store, null, 2) + '\n', { mode: 0o600 });
  await fs.rename(temporary, file);
}

/** prepared | stale | none | unavailable for one version. */
function warmup_status({ available, key, store, version }) {
  if (!available || !key) return 'unavailable';
  const stamp = store?.prepared?.[version];
  if (!stamp) return 'none';
  return stamp.key === key ? 'prepared' : 'stale';
}

function should_prompt({ status, store, version, declined = false }) {
  return status === 'none' && !Object.hasOwn(store.dismissed, version) && !declined;
}

// ---- The run ---------------------------------------------------------------------------------

/** The player's options with sound off, windowed and no pause on lost focus. */
function rewrite_options(text) {
  const source = String(text || '');
  const newline = source.includes('\r\n') ? '\r\n' : '\n';
  const lines = source ? source.split(/\r?\n/) : [];
  if (lines.length && lines[lines.length - 1] === '') lines.pop();
  const seen = new Set();
  const result = lines.map((line) => {
    const name = line.slice(0, line.indexOf(':'));
    if (line.indexOf(':') < 0) return line;
    if (/^soundCategory_/.test(name)) {
      seen.add('sound');
      if (name === 'soundCategory_master') seen.add('master');
      return `${name}:0.0`;
    }
    if (name === 'fullscreen' || name === 'pauseOnLostFocus') {
      seen.add(name);
      return `${name}:false`;
    }
    return line;
  });
  if (!seen.has('master')) result.push('soundCategory_master:0.0');
  if (!seen.has('fullscreen')) result.push('fullscreen:false');
  if (!seen.has('pauseOnLostFocus')) result.push('pauseOnLostFocus:false');
  return result.join(newline) + newline;
}

/** The normal launch plan, moved to the temporary folder and switched to the headless warm-up. */
function transform_plan(plan, { game_directory, cache_root }) {
  const args = [...plan.args];
  const game_dir = args.indexOf('--gameDir');
  const class_path = args.indexOf('-cp');
  if (game_dir < 0 || game_dir + 1 >= args.length || class_path < 0 || class_path > game_dir)
    throw new Error('The launch plan has no game folder or class path.');
  args[game_dir + 1] = game_directory;
  args.splice(
    class_path,
    0,
    '-Dsapphire.headless=true',
    '-Dsapphire.warmup=true',
    `-Dsapphire.cacheRoot=${cache_root}`
  );
  return {
    executable: plan.executable,
    args,
    cwd: game_directory,
    env: { ...plan.env, ALSOFT_DRIVERS: 'null', SDL_AUDIO_DRIVER: 'dummy' }
  };
}

/** One stdout line: { type: step, done, total, label } | { type: done } | { type: failed, reason } | null. */
function parse_line(line) {
  // The game's console may prefix the line (time, thread, logger), so the marker can sit anywhere.
  const match = /\[warmup\] (?:step (\d+)\/(\d+)(?: (.*))?|(done)|failed(?: (.*))?)\s*$/.exec(String(line));
  if (!match) return null;
  if (match[4]) return { type: 'done' };
  if (match[1] !== undefined) {
    const done = Number(match[1]),
      total = Number(match[2]);
    if (!Number.isSafeInteger(done) || !Number.isSafeInteger(total) || total <= 0) return null;
    return { type: 'step', done: Math.min(done, total), total, label: (match[3] || '').trim() };
  }
  return { type: 'failed', reason: (match[5] || '').trim() };
}

async function kind(file) {
  try {
    const stat = await fs.lstat(file);
    if (stat.isSymbolicLink()) return 'link';
    return stat.isDirectory() ? 'directory' : stat.isFile() ? 'file' : 'other';
  } catch (error) {
    if (error.code === 'ENOENT') return '';
    throw error;
  }
}

/** Fills a new temporary game folder from the player's. The player's own files are never written. */
async function fill_game_directory(temp, game_directory) {
  await fs.mkdir(temp, { recursive: true });
  let options = '';
  try {
    options = await fs.readFile(path.join(game_directory, 'options.txt'), 'utf8');
  } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  await fs.writeFile(path.join(temp, 'options.txt'), rewrite_options(options));
  if ((await kind(path.join(game_directory, 'optionsof.txt'))) === 'file')
    await fs.copyFile(path.join(game_directory, 'optionsof.txt'), path.join(temp, 'optionsof.txt'));
  if ((await kind(path.join(game_directory, 'config'))) === 'directory')
    await fs.cp(path.join(game_directory, 'config'), path.join(temp, 'config'), {
      recursive: true,
      filter: (source) => !SKIPPED_CONFIG.test(path.basename(source))
    });
  // Dynamic FPS (1.8.9) drops to 1 fps without focus, and the windowless run never has focus.
  const dynamic_fps = path.join(temp, 'config', 'dynamic_fps.json');
  if ((await kind(dynamic_fps)) === 'file') await fs.writeFile(dynamic_fps, DYNAMIC_FPS_OFF);
  // Packs can be large: a junction to the real folder, never a copy.
  let packs = '';
  try {
    packs = await fs.realpath(path.join(game_directory, 'resourcepacks'));
  } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  if (packs && (await fs.stat(packs)).isDirectory())
    await fs.symlink(packs, path.join(temp, 'resourcepacks'), 'junction');
}

// Deletes a folder without ever following a link: links are unlinked, never walked into.
async function remove_tree(folder) {
  for (const name of await fs.readdir(folder)) {
    const file = path.join(folder, name);
    const found = await kind(file);
    if (found === 'link') await fs.unlink(file);
    else if (found === 'directory') await remove_tree(file);
    else if (found) await fs.rm(file, { force: true, maxRetries: 3 });
  }
  await fs.rmdir(folder);
}

/** Removes one temporary folder under root. The resourcepacks junction goes first, as a link. */
async function remove_game_directory(temp, root) {
  const relative = path.relative(root, temp);
  if (!relative || relative.startsWith('..') || path.isAbsolute(relative) || relative.includes(path.sep))
    throw new Error('Refusing to remove a folder outside the warm-up folder.');
  if (!(await kind(temp))) return;
  if ((await kind(temp)) !== 'directory') throw new Error('The warm-up folder is not a folder.');
  const packs = path.join(temp, 'resourcepacks');
  if ((await kind(packs)) === 'link') {
    await fs.unlink(packs);
    if (await kind(packs)) throw new Error('Could not remove the resource pack link.');
  }
  await remove_tree(temp);
}

/** Older games ignore cacheRoot and write the pipeline cache into the temporary folder. */
async function copy_back(temp, cache_root) {
  const source = path.join(temp, 'astatine');
  if ((await kind(path.join(source, 'pipelines.bin'))) !== 'file') return false;
  const target = path.join(cache_root, 'astatine');
  await fs.mkdir(target, { recursive: true });
  for (const name of CACHE_FILES) {
    if ((await kind(path.join(source, name))) !== 'file') continue;
    const next = path.join(target, `${name}.next`);
    await fs.copyFile(path.join(source, name), next);
    await fs.rename(next, path.join(target, name));
  }
  return true;
}

/**
 * options:
 *   user_data: the launcher's data folder.
 *   current(): { settings, runtime, settings_error, process_state } of the launcher.
 *   plan_launch(settings, get_profile): the normal launch plan (runtime.cjs planLaunch).
 *   verify(plan): throws when the planned build may not start.
 *   prepare(version): prepare the game directory for the launch.
 *   spawn, exec_file: node:child_process.
 *   gpu_info(): app.getGPUInfo('basic').
 *   game_busy(): a game is starting or running. external_game(): one from another launcher.
 *   publish(view): the new model.warmup. on_start(), on_end(): around each run.
 */
function create_warmup(options) {
  const {
    user_data,
    current,
    plan_launch,
    verify = () => {},
    prepare = async () => {},
    spawn,
    exec_file,
    gpu_info = async () => null,
    game_busy = () => false,
    external_game = async () => false,
    publish = () => {},
    on_start = () => {},
    on_end = () => {},
    platform = process.platform,
    system_root = process.env.SystemRoot || 'C:\\Windows',
    timeout_ms = TIMEOUT,
    random = () => random_bytes(6).toString('hex'),
    now = () => Date.now(),
    log = console
  } = options;
  const store_file = path.join(user_data, 'launcher', 'warmup.json');
  const temp_root = path.join(user_data, 'warmup');
  let view = {
    state: 'idle',
    version: '',
    progress: { done: 0, total: 0 },
    message: '',
    status: 'unavailable',
    prompt: false
  };
  let run = null;
  const offered = new Set();
  const declined = new Set();
  let store_queue = Promise.resolve();
  let gpu = null;
  let refresh_revision = 0;
  let signature = '';

  function set(changes) {
    view = { ...view, ...changes };
    publish(structuredClone(view));
  }

  function available(value) {
    const { settings, runtime } = value;
    return (
      !!settings && !value.settings_error && runtime?.state === 'ready' &&
      runtime.version === settings.version && !!runtime.supportsWarmup && !!runtime.buildId
    );
  }

  async function compute_key(version, build_id) {
    gpu ||= Promise.resolve()
      .then(gpu_info)
      .then(gpu_identity, () => 'unknown');
    const game_directory = path.join(user_data, 'game', version);
    let text = '';
    try {
      text = await fs.readFile(path.join(game_directory, 'options.txt'), 'utf8');
    } catch {}
    const packs = await pack_set(path.join(game_directory, 'resourcepacks'), read_pack_names(text));
    return warmup_key({ build_id, gpu: await gpu, packs });
  }

  function remember_prompt(version) {
    const task = store_queue.then(async () => {
      const store = await read_store(store_file);
      if (Object.hasOwn(store.dismissed, version)) return;
      store.dismissed[version] = 'seen';
      await write_store(store_file, store);
    });
    store_queue = task.catch((error) => log.warn(`Saving the optimization choice failed: ${error.message}`));
    return store_queue;
  }

  function dismiss(version) {
    offered.delete(version);
    declined.add(version);
    return remember_prompt(version);
  }

  async function refresh() {
    const revision = ++refresh_revision;
    await null;
    const value = current();
    const version = value.settings?.version;
    let status = 'unavailable',
      prompt = false;
    try {
      if (version && available(value)) {
        const key = await compute_key(version, value.runtime.buildId);
        const store = await read_store(store_file);
        status = warmup_status({ available: true, key, store, version });
        if (status === 'none' && !run && !game_busy()) {
          if (!offered.has(version) && should_prompt({ status, store, version, declined: declined.has(version) })) {
            offered.add(version);
            await remember_prompt(version);
          }
          prompt = offered.has(version);
        }
      }
    } catch (error) {
      log.warn(`Checking the game preparation failed: ${error.message}`);
    }
    if (revision === refresh_revision) set({ status, prompt });
  }

  // Called on every publish: recomputes the status when anything it depends on changed.
  function observe() {
    const value = current();
    const next = JSON.stringify([
      value.settings?.version, value.runtime?.state, value.runtime?.version, value.runtime?.buildId,
      !!value.runtime?.supportsWarmup, !!value.settings_error, value.process_state
    ]);
    if (next === signature) return;
    signature = next;
    void refresh();
  }

  function kill(child) {
    if (platform === 'win32' && Number.isSafeInteger(child.pid) && child.pid > 0) {
      exec_file(
        path.join(system_root, 'System32', 'taskkill.exe'),
        ['/T', '/F', '/PID', String(child.pid)],
        { windowsHide: true, timeout: 15000 },
        (error) => {
          if (error) {
            try {
              child.kill();
            } catch {}
          }
        }
      );
    } else {
      try {
        child.kill();
      } catch {}
    }
  }

  function run_child(state, launch) {
    return new Promise((resolve) => {
      let done = false,
        reason = '',
        buffer = '',
        errors = '',
        settled = false;
      const child = spawn(launch.executable, launch.args, {
        cwd: launch.cwd,
        env: launch.env,
        shell: false,
        detached: false,
        windowsHide: true,
        stdio: ['ignore', 'pipe', 'pipe']
      });
      state.child = child;
      const timer = setTimeout(() => {
        state.timed_out = true;
        kill(child);
      }, timeout_ms);
      timer.unref?.();
      const finish = (code, signal, error) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        state.child = null;
        resolve({ code, signal, done, reason, error, errors });
      };
      const line = (text) => {
        const event = parse_line(text);
        if (!event) return;
        if (event.type === 'step') {
          if (!state.cancelled) set({ progress: { done: event.done, total: event.total } });
        } else if (event.type === 'done') {
          done = true;
          if (!state.cancelled && view.progress.total)
            set({ progress: { done: view.progress.total, total: view.progress.total } });
        } else reason = event.reason || 'unknown';
      };
      child.stdout?.setEncoding?.('utf8');
      child.stdout?.on('data', (chunk) => {
        buffer += chunk;
        for (let end = buffer.indexOf('\n'); end >= 0; end = buffer.indexOf('\n')) {
          line(buffer.slice(0, end));
          buffer = buffer.slice(end + 1);
        }
        if (buffer.length > 65536) buffer = buffer.slice(-4096);
      });
      child.stderr?.setEncoding?.('utf8');
      child.stderr?.on('data', (chunk) => {
        errors = (errors + chunk).slice(-4000);
      });
      child.on('error', (error) => {
        // Without a pid Java never started; otherwise wait for it to close.
        if (!child.pid) finish(null, null, error);
      });
      child.on('close', (code, signal) => {
        if (buffer) line(buffer);
        buffer = '';
        finish(code, signal);
      });
      if (state.cancelled) kill(child);
    });
  }

  async function execute(state, settings) {
    let temp = '';
    const check = () => {
      if (state.cancelled) throw new WarmupError('');
    };
    try {
      await dismiss(state.version);
      check();
      if (platform === 'win32' && (await external_game()))
        throw new WarmupError('Close Minecraft before optimizing.');
      check();
      await prepare(state.version);
      check();
      // Always a local offline profile: the player's Microsoft session never reaches this run.
      const plan = await plan_launch(settings, () => create_session(local_profile(PROFILE_NAME)));
      verify(plan);
      check();
      const key = await compute_key(state.version, plan.buildId);
      const cache_root = plan.gameDirectory;
      temp = path.join(temp_root, `${state.version}-${random()}`);
      await fill_game_directory(temp, cache_root);
      check();
      const result = await run_child(state, transform_plan(plan, { game_directory: temp, cache_root }));
      check();
      if (state.timed_out) throw new WarmupError('Optimizing took too long.');
      if (result.error || result.code !== 0 || !result.done) {
        log.warn(
          `Game preparation failed (exit ${result.code ?? result.signal ?? result.error?.message}` +
            `${result.reason ? `, ${result.reason}` : ''}). ${result.errors.trim().slice(-600)}`
        );
        throw new WarmupError(GENERIC_FAILURE);
      }
      await copy_back(temp, cache_root);
      const store = await read_store(store_file);
      store.prepared[state.version] = { key, at: new Date(now()).toISOString() };
      await write_store(store_file, store);
      return { state: 'done', message: '' };
    } catch (error) {
      if (state.cancelled) return { state: 'idle', message: '' };
      if (!(error instanceof WarmupError)) log.warn(`Game preparation failed: ${error.message}`);
      return { state: 'error', message: error instanceof WarmupError ? error.message : GENERIC_FAILURE };
    } finally {
      if (temp)
        await remove_game_directory(temp, temp_root).catch((error) =>
          log.warn(`Removing the warm-up folder failed: ${error.message}`)
        );
    }
  }

  return {
    observe,
    refresh,
    running: () => !!run,
    view: () => structuredClone(view),

    /** Starts a run for the selected version; resolves once it has begun. */
    start() {
      if (run) throw new Error('The game is already being optimized.');
      if (game_busy()) throw new Error('Close the game before optimizing.');
      const value = current();
      if (value.settings_error) throw new Error('Resolve the settings error before optimizing.');
      if (!available(value)) throw new Error('Optimizing needs Vulkan and checked game files.');
      const settings = { ...structuredClone(value.settings), fullscreen: false };
      const state = { version: settings.version, child: null, cancelled: false, timed_out: false };
      run = state;
      set({ state: 'running', version: state.version, progress: { done: 0, total: 0 }, message: '', prompt: false });
      on_start();
      state.promise = execute(state, settings).then(async (outcome) => {
        run = null;
        set(outcome);
        await refresh();
        on_end();
      }).catch((error) => {
        run = null;
        log.warn(`Game preparation failed: ${error.message}`);
      });
      return state.promise;
    },

    /** Stops a run without marking the version as optimized. */
    cancel() {
      if (!run || run.cancelled) return;
      run.cancelled = true;
      if (run.child) kill(run.child);
    },

    /** Later: leave future runs up to the player. */
    async later() {
      const value = current();
      const version = value.settings?.version;
      if (version && available(value)) await dismiss(version);
      set({ prompt: false });
      await refresh();
    },

    async clear_prepared() {
      await store_queue;
      const store = await read_store(store_file);
      if (Object.keys(store.prepared).length) await write_store(store_file, { ...store, prepared: {} });
      set({ state: 'idle', version: '', message: '', progress: { done: 0, total: 0 } });
    },

    /** The launcher is quitting: a run must not outlive it. */
    dispose() {
      if (!run) return;
      run.cancelled = true;
      const child = run.child;
      if (!child) return;
      kill(child);
      try {
        child.kill();
      } catch {}
    },

    /** Removes temporary folders a closed launcher left behind. */
    async sweep() {
      if (run) return;
      let names = [];
      try {
        names = await fs.readdir(temp_root);
      } catch {
        return;
      }
      for (const name of names)
        await remove_game_directory(path.join(temp_root, name), temp_root).catch(() => {});
    }
  };
}

module.exports = {
  create_warmup,
  gpu_identity,
  read_pack_names,
  pack_set,
  warmup_key,
  read_store,
  write_store,
  warmup_status,
  should_prompt,
  rewrite_options,
  transform_plan,
  parse_line,
  fill_game_directory,
  remove_game_directory,
  copy_back,
  TIMEOUT
};
