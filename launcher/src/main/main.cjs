'use strict';

const {
  app,
  BrowserWindow,
  clipboard,
  Menu,
  Tray,
  nativeImage: native_image,
  nativeTheme: native_theme,
  ipcMain: ipc_main,
  protocol,
  dialog,
  session,
  safeStorage: safe_storage,
  shell
} = require('electron');
const fs = require('node:fs/promises');
const { existsSync: exists_sync, readFileSync: read_file_sync, renameSync: rename_sync } = require('node:fs');
const path = require('node:path');
const { execFile, spawn } = require('node:child_process');
const { randomUUID: random_uuid } = require('node:crypto');
const { once } = require('node:events');
const {
  defaults,
  versions,
  readPreferences: read_preferences,
  validatePreferences: validate_preferences,
  writePreferences: write_preferences
} = require('./preferences.cjs');
const {
  inspectRuntime: inspect_runtime,
  readRuntimeVersion: read_runtime_version,
  planLaunch: plan_launch,
  publicFailure: public_failure
} = require('./runtime.cjs');
const { remove_launcher_install } = require('./legacy-minecraft-install.cjs');
const { parseDeepLink: parse_deep_link } = require('./deep-link.cjs');
const { verify_ipc_sender } = require('./ipc-origin.cjs');
const { get_build_verification, assert_launch_verified, set_signed_builds } = require('./verification.cjs');
const { create_game_files } = require('./game-files.cjs');
const { create_launcher_update } = require('./launcher-update.cjs');
const { create_verified_state } = require('./verified-state.cjs');
const { open_sign_in_window } = require('./sign-in-window.cjs');
const { link_resource_packs, import_settings, import_from_sapphire, game_has_run, delete_game_files } = require('./player-files.cjs');
const release_keys = require('./release-keys.json');
const { create_account_store } = require('./account-store.cjs');
const { create_microsoft_auth } = require('./microsoft-auth.cjs');
const { create_accounts } = require('./accounts.cjs');
const { create_client_id } = require('./client-id.cjs');
const { create_account_bridge } = require('./account-bridge.cjs');
const { create_skin_cache } = require('./account-skin.cjs');
const { AuthError } = require('./auth-error.cjs');
const { create_warmup } = require('./warmup.cjs');
const { create_words, sentence, supported } = require('./words.cjs');
const { set_game_language } = require('./game-language.cjs');
const auth_config = require('./auth-config.json');

const app_root = path.join(__dirname, '..'),
  ui_root = path.join(app_root, 'ui'),
  origin = 'sapphire-app://launcher',
  user_data_override = process.env.SAPPHIRE_USER_DATA_DIR || '';
// Isolated tests keep launcher settings and Chromium data out of the normal profile.
// A complete root also prevents Windows paths from inheriting the current drive.
if (
  user_data_override &&
  (!path.isAbsolute(user_data_override) ||
    path.parse(path.normalize(user_data_override)).root !==
      path.parse(path.resolve(user_data_override)).root ||
    user_data_override.includes('\0'))
)
  throw new Error('SAPPHIRE_USER_DATA_DIR must be an absolute directory path.');
const game_server = 'https://sapphireclient.com';
const game_channel = process.platform === 'linux' ? 'linux' : 'live';
app.setName('Sapphire');
// The data folder was named SapphireLauncher before the first release: move it over once. If the
// move fails (another copy still has it open), this run keeps using the old folder.
function user_data_root() {
  const root = path.join(app.getPath('appData'), 'Sapphire');
  const former = path.join(app.getPath('appData'), 'SapphireLauncher');
  if (exists_sync(root) || !exists_sync(former)) return root;
  try {
    rename_sync(former, root);
    return root;
  } catch {
    return former;
  }
}
app.setPath('userData', user_data_override || user_data_root());
app.setPath('sessionData', path.join(app.getPath('userData'), 'session'));
app.setAppUserModelId('Sapphire.Launcher');
// Text would otherwise switch to colored edges, and look bolder, the moment an animation ends.
app.commandLine.appendSwitch('disable-lcd-text');

protocol.registerSchemesAsPrivileged([
  {
    scheme: 'sapphire-app',
    privileges: {
      standard: true,
      secure: true,
      supportFetchAPI: true
    }
  }
]);
// What Windows is set to, as a tag such as es-MX. Only the first language counts.
let system_language = '';
const { t, reason } = create_words(read_file_sync(path.join(__dirname, 'words.txt'), 'utf8'), () => language());
let window;
let tray;
let accounts;
let launcher_id;
const account_skin = create_skin_cache();

let quitting = false;
let stop_requested = false;
let launcher_ready = false;

let child = null;
let account_bridge = null;
let launcher_update;
// Whether the system only changes with a restart, such as Bazzite, so that packages cannot be installed right away.
let manual_update = false;
let update_command = '';
let restart_task;
let finishing_quit = false;
// Set once the app is ready when this launcher downloads its game files (always when packaged).
let game_files = null;
let download_controller = null;
const runtime_work = new Set();
// Folders whose files already hashed correctly, so routine checks compare file identities instead.
const verified_state = create_verified_state(path.join(app.getPath('userData'), 'runtime', 'verified.json'));
const game_closures = new WeakMap();
let settings_queue = Promise.resolve();
let inspection_revision = 0;
let reset_revision = 0;
let state_revision = 0;
const pending_links = [];
let model = {
  appVersion: app.getVersion(),
  updateReady: false,
  launcherUpdate: null,
  userData: app.getPath('userData'),
  bundledRoots: {},
  downloadRoots: {},
  downloads: false,
  settings: {
    ...defaults
  },
  settingsError: '',
  verification: get_build_verification(),
  runtime: {
    state: 'checking',
    message: 'checking local runtime.'
  },
  process: {
    state: 'idle',
    message: ''
  },
  notice: '',
  resettingGame: false,
  warmup: { state: 'idle', version: '', progress: { done: 0, total: 0 }, message: '', status: 'unavailable', prompt: false }
};
model.accounts = {
  selected: '',
  profiles: [],
  can_cancel: false,
  operation: { state: 'idle', code: '', message: 'loading accounts.' },
  configuration: { configured: false, code: '', message: '' },
  storage_error: null,
  local_error: null
};

function language() {
  const choice = model.settings.language;
  return choice === 'system' ? supported(system_language) : choice;
}

function snapshot() {
  return {
    ...structuredClone(model), language: language(), systemLanguage: supported(system_language),
    gameSequence: game_files?.index?.sequence, revision: ++state_revision
  };
}

function publish() {
  warmup.observe();
  if (window && !window.isDestroyed()) window.webContents.send('sapphire:state', snapshot());
}

function game_busy() {
  return !!child || model.process.state === 'starting' || model.resettingGame || warmup.running();
}

// Prepare game: a windowless run that builds the game's caches (warmup.cjs). It counts as busy
// wherever a game does.
const warmup = create_warmup({
  user_data: model.userData,
  current: () => ({
    settings: model.settings, runtime: model.runtime, settings_error: model.settingsError,
    process_state: model.process.state
  }),
  plan_launch: (settings, get_profile) => plan_launch(
    runtime_folder(settings), settings, model.userData, get_profile, undefined, verified_state, model.appVersion),
  verify(plan) {
    assert_launch_verified(plan.buildId, plan.contractHash);
    if (downloads_version(model.settings) && !game_files.trusted(plan.buildId, plan.contractHash))
      throw new Error('Game files changed. Check files before optimizing.');
  },
  prepare: (version) => prepare_game_directory(version, { warmup: true }),
  spawn,
  exec_file: execFile,
  gpu_info: () => app.getGPUInfo('basic'),
  game_busy: () => !!child || model.process.state === 'starting' || model.resettingGame,
  external_game: () => external_game_running(),
  publish(value) {
    model.warmup = value;
    publish();
  },
  on_start: () => launcher_update?.suspend(),
  on_end: () => void launcher_update?.check()
});

// Also recognize a Sapphire game started by a previous launcher process.
function external_game_running() {
  if (process.platform !== 'win32') return linux_game_running();
  const powershell = path.join(process.env.SystemRoot, 'System32/WindowsPowerShell/v1.0/powershell.exe');
  const script = String.raw`
    $ErrorActionPreference = 'Stop'
    $games = Get-CimInstance Win32_Process -Filter "Name = 'Sapphire.exe' OR Name = 'javaw.exe' OR Name = 'java.exe'"
    foreach ($game in $games) {
      if ($game.CommandLine -and $game.CommandLine.Replace('/', '\').IndexOf($env:SAPPHIRE_GAME_PATH, [StringComparison]::OrdinalIgnoreCase) -ge 0) { exit 1 }
    }`;
  return new Promise(resolve => {
    execFile(powershell, ['-NoProfile', '-NonInteractive', '-Command', script], {
      windowsHide: true, timeout: 10_000,
      env: { ...process.env, SAPPHIRE_GAME_PATH: path.join(model.userData, 'game') + path.sep }
    }, error => resolve(!!error));
  });
}

// Reads the command line of every process this user can see.
async function linux_game_running() {
  const game = path.join(model.userData, 'game') + path.sep;
  const entries = await fs.readdir('/proc').catch(() => []);
  const running = await Promise.all(entries.filter(entry => /^\d+$/.test(entry)).map(async pid => {
    const [executable = '', ...args] = (await fs.readFile(`/proc/${pid}/cmdline`, 'utf8').catch(() => '')).split('\0');
    return path.basename(executable) === 'java' && [executable, ...args].some(value => value.includes(game));
  }));
  return running.includes(true);
}

// Counts this launcher as one player online while it is open and no game it started is running (the game counts
// itself). Anonymous: a random id for this run only, nothing about the player or the computer.
function start_presence() {
  if (!app.isPackaged || user_data_override) return;
  const id = random_uuid();
  const presence = session.fromPartition('launcher-presence');
  const ping = () => {
    if (child || quitting) return;
    Promise.resolve().then(() => presence.fetch(new URL('/api/v1/launcher', game_server).href, {
      method: 'POST', credentials: 'omit', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id })
    })).catch(() => {});
  };
  ping();
  require('node:timers').setInterval(ping, 120_000).unref();
}

// The installers leave the name of their package manager next to the app.
function linux_package_kind() {
  try {
    const kind = read_file_sync(path.join(process.resourcesPath, 'package-type'), 'utf8').trim();
    return ['deb', 'pacman', 'rpm'].includes(kind) ? kind : '';
  } catch {
    return '';
  }
}

// The desktop asks for the password. Closing that prompt, or a failed install, rejects.
async function install_linux_package(kind, file) {
  update_command = linux_install_command(kind, file);
  const command = {
    deb: ['apt-get', 'install', '-y', '-o', 'DPkg::Lock::Timeout=60', '-o', 'Dpkg::Options::=--force-confold', file],
    pacman: ['pacman', '-U', '--noconfirm', file],
    rpm: exists_sync('/usr/bin/dnf')
      ? ['dnf', 'install', '-y', file]
      : ['zypper', '--non-interactive', 'install', '--allow-unsigned-rpm', file]
  }[kind];
  const [code] = await once(spawn('pkexec', command, { stdio: 'ignore' }), 'exit');
  // the player closed the password prompt
  if (code === 126) update_command = '';
  if (code !== 0) throw new Error(`Installing the update failed (${code}).`);
}

// The same install for a terminal, as small desktops have nothing that asks pkexec's password.
function linux_install_command(kind, file) {
  const install = {
    deb: 'apt install',
    pacman: 'pacman -U',
    rpm: exists_sync('/usr/bin/dnf') ? 'dnf install' : 'zypper install --allow-unsigned-rpm'
  }[kind];
  const quoted = /^[\w./-]+$/.test(file) ? file : `'${file.replaceAll("'", "'\\''")}'`;
  return `sudo ${install} ${quoted}`;
}

function start_launcher_update() {
  if (!app.isPackaged || process.env.SAPPHIRE_DISABLE_UPDATES === '1' || user_data_override) return;
  const exe = app.getPath('exe');
  const linux_package = process.platform === 'linux' ? linux_package_kind() : '';
  if (!linux_package &&
      (process.platform !== 'win32' || !exe || !exists_sync(path.join(path.dirname(exe), 'Uninstall ' + path.basename(exe)))))
    return;
  const channel = linux_package ? `linux-${linux_package}` : game_channel;
  const update_session = session.fromPartition('launcher-updates');
  launcher_update = create_launcher_update({
    base_url: game_server, channel, keys: release_keys.keys, version: model.appVersion,
    fetch_impl: (url, options) => update_session.fetch(url, { ...options, credentials: 'omit' }),
    cache: path.join(model.userData, 'launcher', 'updates', channel),
    busy: () => game_busy() || ['offer', 'download-error', 'install-error'].includes(model.launcherUpdate?.phase),
    external_game: external_game_running,
    progress(value) {
      if (model.launcherUpdate?.phase !== 'downloading') return;
      model.launcherUpdate = { phase: 'downloading', ...value };
      publish();
    },
    publish(ready) { model.updateReady = ready; publish(); },
    async handoff(file) {
      if (linux_package) {
        await install_linux_package(linux_package, file);
        app.relaunch({ execPath: exe, args: [] });
        return;
      }
      const installer = spawn(file, ['--updated', '/currentuser', '--force-run'], {
        detached: true, stdio: 'ignore', cwd: path.dirname(file)
      });
      await once(installer, 'spawn');
      installer.unref();
    }
  });
  model.launcherUpdate = { phase: 'checking' };
  manual_update = !!linux_package && exists_sync('/run/ostree-booted');
  // asks once, as a later check would download the package
  if (manual_update) return Promise.resolve(launcher_update.check({ offerOnly: true })).finally(() => launcher_update?.stop());
  return launcher_update.start({ offerOnly: true });
}

function offer_update(version) {
  if (manual_update) model.launcherUpdate = { phase: 'manual', version };
  else model.launcherUpdate = { phase: 'offer', version, cached: launcher_update.ready };
  publish();
}

async function install_update() {
  const prompt = model.launcherUpdate;
  if (!['offer', 'download-error', 'install-error'].includes(prompt?.phase) || quitting) return;
  if (!launcher_update.ready) {
    model.launcherUpdate = { phase: 'downloading', version: prompt.version, done: 0, total: 0 };
    publish();
    const changed = await launcher_update.check({ acceptedVersion: prompt.version });
    if (!model.launcherUpdate || quitting) return;
    if (changed) return offer_update(changed);
    if (!launcher_update.ready) {
      model.launcherUpdate = { phase: 'download-error', version: prompt.version };
      publish();
      return;
    }
  }
  update_command = '';
  model.launcherUpdate = { phase: 'installing', version: launcher_update.version };
  publish();
  await apply_update();
  if (!finishing_quit && !quitting) {
    model.launcherUpdate = { phase: 'install-error', version: prompt.version, command: update_command };
    publish();
  }
}

function defer_update() {
  if (!model.launcherUpdate || ['checking', 'installing'].includes(model.launcherUpdate.phase)) return;
  launcher_update.stop();
  launcher_update = null;
  model.updateReady = false;
  model.launcherUpdate = null;
  publish();
  return start_game_files();
}

function apply_update() {
  if (!launcher_update) return;
  return restart_task ||= settings_queue.catch(() => {}).then(() => launcher_update.apply()).then(applied => {
    if (applied || quitting) {
      finishing_quit = true;
      app.quit();
    }
  }).finally(() => { restart_task = null; });
}

function show(route) {
  if (!window || window.isDestroyed()) return;
  if (window.isMinimized()) window.restore();
  window.show();
  window.focus();
  if (route) window.webContents.send('sapphire:route', route);
}

// A folder the player chose, then a client packaged with the launcher (developer packages), then the
// downloaded build.
function runtime_folder(settings) {
  return (
    settings.runtimeRoots[settings.version] ||
    model.bundledRoots[settings.version] ||
    model.downloadRoots[settings.version] ||
    ''
  );
}

function downloads_version(settings) {
  return !!game_files && !settings.runtimeRoots[settings.version] && !model.bundledRoots[settings.version];
}

function update_download_roots() {
  model.downloadRoots = {};
  for (const version of versions) {
    const build = game_files?.build_for(version);
    if (build) model.downloadRoots[version] = game_files.folder(build);
  }
}

function megabytes(bytes) {
  return Math.max(0, Math.round(bytes / 1e6)).toLocaleString('en-US');
}

function download_failure(error) {
  if (error.code === 'cancelled')
    return { state: 'unavailable', code: 'download-cancelled', message: 'Download cancelled.' };
  console.warn(`Game file download failed (${error.code || 'error'}): ${error.message}`);
  const message =
    error.code === 'network'
      ? 'Could not download the game files. Check your connection.'
      : error.code === 'damaged'
        ? 'A downloaded file was damaged. Try again.'
        : 'The game files are not available right now.';
  return { state: 'error', code: 'download-failed', message };
}

// Builds the index named when this launcher started stay until the next start, so a game started
// from one keeps its files; prune itself leaves any folder a running game has open.
const startup_builds = new Set();
function track_runtime_work(task) {
  runtime_work.add(task);
  return task.finally(() => runtime_work.delete(task));
}

function prune_builds() {
  return model.resettingGame ? Promise.resolve() : track_runtime_work(game_files.prune([...startup_builds]));
}

// The selected version's downloaded build, when its folder is exactly as it was last verified.
async function downloaded_ready(version) {
  const build = game_files?.build_for(version);
  if (!build) return null;
  const result = await inspect_runtime(game_files.folder(build), version, { state: verified_state, quick: true });
  return result?.state === 'ready' ? result : null;
}

// Fetches what the selected version's build is missing, then checks the folder. A changed file is
// found by the check and replaced by a second pass that hashes every file. full: Check files, which
// hashes everything even when nothing changed.
async function download_runtime(version, revision, full) {
  download_controller?.abort();
  const controller = new AbortController();
  download_controller = controller;
  let last = 0;
  // The button says Downloading only while bytes arrive; looking for missing files is a check.
  const progress = ({ done, total }) => {
    const time = Date.now();
    if (!total || revision !== inspection_revision || (time - last < 250 && done < total)) return;
    last = time;
    model.runtime = {
      state: 'downloading',
      code: 'downloading',
      version,
      message: `Downloading ${megabytes(done)} of ${megabytes(total)} MB.`,
      progress: { done, total }
    };
    publish();
  };
  try {
    if (!game_files.index) {
      try {
        await game_files.refresh_index({ signal: controller.signal });
      } catch (error) {
        return download_failure(error);
      }
      update_download_roots();
    }
    const build = game_files.build_for(version);
    if (!build)
      return { state: 'unavailable', code: 'not-available', message: `Minecraft ${version} is not available yet.` };
    let result;
    for (const repair of [false, true]) {
      try {
        await game_files.install(build, { repair, signal: controller.signal, progress });
      } catch (error) {
        return download_failure(error);
      }
      if (revision !== inspection_revision) return null;
      // A pass that downloaded or replaced files hashes them all; otherwise unchanged files pass.
      result = await inspect_runtime(game_files.folder(build), version, {
        state: verified_state,
        full: full || repair
      });
      if (!['hash-mismatch', 'missing-file'].includes(result.code)) break;
    }
    if (result.state === 'ready' && !child && !warmup.running()) await prune_builds().catch(() => {});
    return result;
  } finally {
    if (download_controller === controller) download_controller = null;
  }
}

// full: Check files, which hashes every file. Otherwise a folder unchanged since its last check is
// ready at once, without a Checking state.
function refresh_runtime(options) {
  if (model.launcherUpdate || model.resettingGame) return Promise.resolve(snapshot());
  return track_runtime_work(check_runtime(options));
}

async function check_runtime({ full = false } = {}) {
  download_controller?.abort();
  const revision = ++inspection_revision;
  const { version } = model.settings;
  const downloaded = downloads_version(model.settings);
  if (downloaded && !full) {
    const ready = await downloaded_ready(version).catch(() => null);
    if (revision !== inspection_revision) return snapshot();
    if (ready) {
      model.runtime = ready;
      publish();
      return snapshot();
    }
  }
  model.runtime = {
    state: 'checking',
    message: 'verifying local runtime files.'
  };
  publish();
  const result = downloaded
    ? await download_runtime(version, revision, full)
    : await inspect_runtime(runtime_folder(model.settings), version, { state: verified_state, full });
  if (revision !== inspection_revision || !result) return snapshot();
  model.runtime = result;
  publish();
  return snapshot();
}

async function refresh_game_index() {
  try {
    const { changed } = await game_files.refresh_index({ signal: AbortSignal.timeout(6000) });
    update_download_roots();
    return changed;
  } catch (error) {
    if (error.code !== 'network') console.warn(`Game file index refresh failed (${error.code}): ${error.message}`);
    return false;
  }
}

async function start_game_files() {
  if (quitting || finishing_quit) return;
  // Select the current build before starting any transfer from a cached index.
  if (game_files?.index) {
    const reset = reset_revision;
    const revision = inspection_revision;
    if (downloads_version(model.settings)) {
      await refresh_game_index();
      if (reset !== reset_revision || revision !== inspection_revision || quitting || game_busy()) return;
    } else {
      // A local runtime can be checked while the download list refreshes.
      void refresh_game_index().then(changed => {
        if (changed && reset === reset_revision && !quitting && !game_busy() && downloads_version(model.settings))
          return refresh_runtime();
        publish();
      }).catch(() => {});
    }
  }
  await refresh_runtime();
  if (game_files && !child && !warmup.running()) await prune_builds().catch(() => {});
}

async function check_updates() {
  const check = game_files && start_launcher_update();
  if (check) {
    const version = await check;
    if (quitting) return;
    if (version || launcher_update.ready) return offer_update(version || launcher_update.version);
    model.launcherUpdate = null;
    publish();
  }
  return start_game_files();
}

// An isolated test can point at a copy of the official launcher's folder.
function minecraft_directory() {
  const override = (user_data_override && process.env.SAPPHIRE_MINECRAFT_DIR) || '';
  if (override) return path.isAbsolute(override) ? override : '';
  if (process.platform === 'linux') return path.join(app.getPath('home'), '.minecraft');
  return process.platform === 'win32' && process.env.APPDATA
    ? path.join(process.env.APPDATA, '.minecraft')
    : '';
}

// Ends the first-run checklist on Home for good once the game has started.
function finish_setup() {
  if (model.settings.setupDone || model.settingsError) return;
  const settings = { ...model.settings, setupDone: true };
  model.settings = settings;
  // A quick exit can unlock settings before this first save finishes.
  settings_queue = settings_queue.catch(() => {})
    .then(() => write_preferences(model.userData, settings))
    .catch(() => {});
  publish();
}

// The window's own ground, seen before the page paints and at the edges while resizing. It
// matches --bg in sapphire.css for the saved theme; System follows Windows.
function window_background() {
  const { theme } = model.settings;
  const dark = theme === 'system' ? native_theme.shouldUseDarkColors : theme !== 'light';
  return dark ? '#08090c' : '#f5f6f8';
}

function apply_window_background() {
  if (window && !window.isDestroyed()) window.setBackgroundColor(window_background());
}

// The player's own .minecraft for resource packs and first-run settings. An isolated run uses only
// the folder it names, never the player's.
function player_minecraft_directory() {
  return user_data_override && !process.env.SAPPHIRE_MINECRAFT_DIR ? '' : minecraft_directory();
}

async function prepare_game_directory(version, options) {
  const game_directory = path.join(model.userData, 'game', version);
  const peer = path.join(model.userData, 'game', versions.find((item) => item !== version));
  const minecraft = player_minecraft_directory();
  try {
    await import_from_sapphire(game_directory, peer, options);
    await import_settings(game_directory, minecraft);
  } catch (error) {
    console.warn(`Copying Minecraft settings for ${version} failed: ${error.message}`);
  }
  if (!options?.warmup)
    await set_game_language(game_directory, model.settings.language, system_language).catch((error) =>
      console.warn(`Setting the game language for ${version} failed: ${error.message}`));
  await link_resource_packs(game_directory, minecraft).catch((error) =>
    console.warn(`Linking resource packs for ${version} failed: ${error.message}`));
}

// Launchers before 0.1.6 installed Sapphire into the official Minecraft launcher. This removes that
// install once; an isolated run only touches the folder SAPPHIRE_MINECRAFT_DIR names.
async function remove_old_launcher_install() {
  try {
    await remove_launcher_install({
      minecraft: player_minecraft_directory(),
      user_data: model.userData,
      game_directories: versions.map((version) => path.join(model.userData, 'game', version))
    });
  } catch (error) {
    console.warn(`Removing the old Minecraft launcher install failed: ${error.message}`);
  }
}

function handle(channel, callback) {
  ipc_main.handle(channel, async (event, ...args) => {
    verify_ipc_sender(event, window);
    try {
      return {
        ok: true,
        value: await callback(...args)
      };
    } catch (error) {
      return {
        ok: false,
        error: reason(error.message, error.code)
      };
    }
  });
}

function enqueue_settings(callback) {
  // A failed write must not poison later edits in the queue.
  const task = settings_queue
    .catch(() => {})
    .then(async () => {
      if (child || model.process.state === 'starting')
        throw new Error('settings are locked while Java is active.');
      if (warmup.running()) throw new Error('settings are locked while the game is being optimized.');
      return callback();
    });
  settings_queue = task;
  return task;
}

async function launch() {
  if (model.launcherUpdate || restart_task || finishing_quit || quitting) return snapshot();
  if (model.resettingGame) throw new Error('Wait for the game files to finish deleting.');
  assert_launch_verified(model.runtime.buildId, model.runtime.contractHash);
  if (warmup.running()) throw new Error('Wait for optimizing to finish, or cancel it.');
  if (child || model.process.state === 'starting')
    throw new Error('a Sapphire process is already active.');
  if (model.settingsError) throw new Error('resolve the settings error before launching.');
  launcher_update?.suspend();
  model.process = {
    state: 'starting',
    stage: 'files',
    message: 'verifying the runtime before starting Java.'
  };
  ++inspection_revision;
  stop_requested = false;
  publish();
  // The step a start is in, for the Launch button: files, account, then java.
  const stage = (value) => {
    if (model.process.state !== 'starting' || model.process.stage === value) return;
    model.process = { ...model.process, stage: value };
    publish();
  };
  try {
    await settings_queue.catch(() => {});
    const launch_settings = structuredClone(model.settings);
    const downloaded = downloads_version(launch_settings);
    if (downloaded) {
      // A launcher left open still picks up a game-only release. Offline play uses the last signed index.
      try {
        await game_files.refresh_index({ signal: AbortSignal.timeout(6000) });
      } catch {}
      update_download_roots();
      if (!game_files.trusted(model.runtime.buildId, model.runtime.contractHash)) {
        await refresh_runtime();
        if (model.runtime.state !== 'ready') {
          model.process = { state: 'idle', message: '' };
          publish();
          return snapshot();
        }
      }
    }
    const plan = await plan_launch(
      runtime_folder(launch_settings),
      launch_settings,
      model.userData,
      accounts.launch_session,
      stage,
      verified_state,
      model.appVersion
    );
    assert_launch_verified(plan.buildId, plan.contractHash);
    stage('java');
    await fs.mkdir(plan.gameDirectory, {
      recursive: true
    });
    await prepare_game_directory(launch_settings.version);
    const live_accounts = ['local', 'microsoft', 'profile'].includes(plan.accountMode);
    const launch_id = random_uuid();
    const client_id = await launcher_id.saved();
    const launch_marker = `-Dsapphire.launchInstance=${launch_id}`;
    if (downloaded && !game_files.trusted(plan.buildId, plan.contractHash))
      throw new Error('Game files changed. Check files before launching.');
    const args = [...plan.args];
    if (live_accounts) args.unshift('-Dsapphire.accountBridge=stdio');
    args.unshift(launch_marker);
    child = spawn(plan.executable, args, {
      cwd: plan.cwd,
      env: {
        ...plan.env,
        SAPPHIRE_CLIENT_ID: client_id,
        // A Linux desktop finds the icon of the game's window through the launcher's desktop file.
        ...(process.platform === 'linux' && { SDL_APP_ID: 'sapphire' })
      },
      shell: false,
      detached: false,
      windowsHide: false,
      stdio: live_accounts ? ['pipe', 'pipe', 'ignore'] : 'ignore'
    });
    const launched = child;
    game_closures.set(launched, {
      launch_marker,
      request_file: plan.closeRequest ? path.join(plan.gameDirectory, `sapphire-close-${launch_id}.request`) : null
    });
    let has_spawned = false;
    launched.once('spawn', () => {
      if (child !== launched) return;
      has_spawned = true;
      if (live_accounts) {
        account_bridge = create_account_bridge(launched, accounts, launch_settings.version, plan.accountMode,
          (uuid) => account_skin.head(uuid, native_image), open_sign_in_link);
      }
      model.process = {
        state: 'running',
        message: 'Java process started; game readiness is unverified.',
        buildId: plan.buildId
      };
      if (launch_settings.launchAction === 'minimize') window?.minimize();
      if (launch_settings.launchAction === 'hide') window?.hide();
      if (model.settings.setupDone) publish();
      else finish_setup();
    });
    launched.on('error', () => {
      if (child !== launched) return;
      if (has_spawned) {
        stop_requested = false;
        model.process = {
          ...model.process,
          state: 'running',
          message: 'Java process control failed; waiting for exit.'
        };
      } else {
        child = null;
        account_bridge = null;
        model.process = {
          state: 'error',
          code: 'start',
          message: 'could not start Java. Check the selected runtime.'
        };
      }
      show();
      publish();
    });
    launched.once('exit', (code, signal) => finish_game(launched, code, signal));
  } catch (error) {
    // An account error leaves the checked client ready, so the next launch needs no new file check.
    if (!(error instanceof AuthError)) model.runtime = public_failure(error);
    model.process = {
      state: 'error',
      code: error instanceof AuthError ? 'account' : 'files',
      message: error.message
    };
    publish();
  }
  return snapshot();
}

function finish_game(launched, code, signal) {
  if (child !== launched) return;
  const stopped = stop_requested;
  account_bridge?.close();
  account_bridge = null;
  child = null;
  if (quitting) return;
  model.process = stopped
    ? { state: 'stopped', message: 'Java stopped after the stop request.' }
    : code === 0
      ? { state: 'exited', message: 'Java exited with code 0; game readiness was not verified.' }
      : { state: 'error', code: 'crash', message: signal ? `Java stopped (${signal}).` : `Java exited with code ${code}.` };
  show();
  publish();
  void launcher_update?.check();
}

async function request_game_close(launched, request_file) {
  try {
    await fs.writeFile(request_file, '', { flag: 'wx' });
  } catch (error) {
    if (error.code !== 'EEXIST') throw new Error('Could not send the Minecraft close request.');
  }
  try {
    if (child === launched && launched.exitCode == null && launched.signalCode == null)
      await once(launched, 'exit', { signal: AbortSignal.timeout(30000) });
  } catch (error) {
    if (error.name === 'AbortError') throw new Error('Minecraft is still closing. Check the game window.');
    throw new Error('Could not confirm that Minecraft closed.');
  } finally {
    await fs.rm(request_file, { force: true }).catch(() => {});
  }
}

function close_game(launched) {
  const { launch_marker, request_file } = game_closures.get(launched) || {};
  if (!Number.isSafeInteger(launched.pid) || launched.pid <= 0 || !launch_marker)
    throw new Error('Wait for Minecraft to start, then try again.');
  if (request_file) return request_game_close(launched, request_file);
  if (process.platform !== 'win32') {
    if (!launched.kill()) throw new Error('Could not close the Minecraft process.');
    return;
  }
  const system_root = process.env.SystemRoot;
  if (!system_root || !path.win32.isAbsolute(system_root))
    throw new Error('Windows could not send the Minecraft close request.');
  const powershell = path.join(system_root, 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe');
  const command = `
    $ErrorActionPreference = 'Stop'
    $game = Get-Process -Id ${launched.pid} -ErrorAction SilentlyContinue
    if ($null -eq $game) { exit 0 }
    try {
      $null = $game.Handle
      if ($game.HasExited) { exit 0 }
      $instance = Get-CimInstance -ClassName Win32_Process -Filter 'ProcessId = ${launched.pid}'
      if ($null -eq $instance -or -not $instance.CommandLine -or -not $instance.CommandLine.Contains('${launch_marker}')) {
        if ($game.HasExited) { exit 0 }
        exit 4
      }
      $startup = [System.Diagnostics.Stopwatch]::StartNew()
      do {
        $game.Refresh()
        if ($game.HasExited) { exit 0 }
        if ($game.CloseMainWindow()) {
          if ($game.WaitForExit(25000)) { exit 0 }
          exit 2
        }
        Start-Sleep -Milliseconds 150
      } while ($startup.ElapsedMilliseconds -lt 10000)
      exit 3
    } catch {
      if ($game.HasExited) { exit 0 }
      throw
    } finally {
      $game.Dispose()
    }`;
  return new Promise((resolve, reject) => {
    execFile(powershell, ['-NoLogo', '-NoProfile', '-NonInteractive', '-Command', command],
      { windowsHide: true, timeout: 40000 }, (error) => {
        if (!error) return resolve();
        if (error.code === 2) return reject(new Error('Minecraft is still closing. Check the game window.'));
        if (error.code === 3) return reject(new Error('Wait for the Minecraft window, then try again.'));
        if (error.code === 4) return reject(new Error('Windows could not match the running Minecraft instance.'));
        reject(new Error('Windows could not send the Minecraft close request.'));
      });
  });
}

async function use_link(value) {
  try {
    const action = parse_deep_link(value);
    if (action.version) {
      await enqueue_settings(async () => {
        model.settings = await write_preferences(model.userData, {
          ...model.settings,
          version: action.version
        });
        await refresh_runtime();
      });
    }
    model.notice = action.message || '';
    publish();
    show(action.route);
  } catch (error) {
    model.notice = error.message;
    publish();
    show();
  }
}

function dispatch_link(value) {
  if (!window || window.isDestroyed() || !launcher_ready) pending_links.push(value);
  else void use_link(value);
}

function confirm_game_reset() {
  if (game_busy()) throw new Error('Close Minecraft before deleting the game files.');
  const task = enqueue_settings(async () => {
    model.resettingGame = true;
    publish();
    try {
      const { response } = await dialog.showMessageBox(window, {
        type: 'warning',
        title: t('Delete game files'),
        message: t('Delete Sapphire’s game files for both versions?'),
        detail: t('This permanently deletes Sapphire’s downloaded game files, cache, worlds, and game settings.'),
        buttons: [t('Cancel'), t('Delete game files')],
        defaultId: 0,
        cancelId: 0
      });
      if (response !== 1) return;
      if (await external_game_running())
        throw new Error('Close Minecraft before deleting the game files.');
      // Index requests can finish after deletion. Only a new check may start another download.
      ++reset_revision;
      ++inspection_revision;
      download_controller?.abort();
      await Promise.allSettled(runtime_work);
      await verified_state.clear();
      try {
        const results = await Promise.allSettled([delete_game_files(model.userData), warmup.clear_prepared()]);
        const failure = results.find((result) => result.status === 'rejected');
        if (failure) throw failure.reason;
        model.notice = 'Game files deleted.';
      } catch (error) {
        console.warn(`Deleting the game files failed: ${error.message}`);
        throw new Error('Some game files could not be deleted.');
      } finally {
        model.runtime = { state: 'unavailable', code: 'game-files-deleted', message: 'Check files before you play.' };
        model.process = { state: 'idle', message: '' };
      }
    } finally {
      model.resettingGame = false;
      publish();
    }
  });
  return task.then(snapshot);
}

// Copies a device sign-in code and opens Microsoft's page for it. microsoft-auth checked the address.
function open_sign_in_link({ code, uri }) {
  clipboard.writeText(code);
  void shell.openExternal(uri).catch(() => {});
}

function register_ipc() {
  const account_action = async (callback) => {
    if (child || model.process.state === 'starting') throw new AuthError('account-locked');
    await callback();
    return snapshot();
  };
  handle('sapphire:bootstrap', () => snapshot());
  // Keep the full signed history out of frequent progress snapshots.
  handle('sapphire:changelog', () => game_files?.index?.changelog || []);
  handle('sapphire:apply-update', () => model.launcherUpdate ? undefined : apply_update());
  handle('sapphire:install-update', install_update);
  handle('sapphire:defer-update', defer_update);
  handle('sapphire:copy-update-command', () => clipboard.writeText(update_command));
  handle('sapphire:open-download-page', () => {
    void shell.openExternal(`${game_server}/download`).catch(() => {});
    return defer_update();
  });
  handle('sapphire:account-sign-in', (method) =>
    account_action(() => accounts.sign_in(method === 'link' ? 'link' : undefined)));
  handle('sapphire:account-link-open', () => {
    const link = model.accounts?.operation?.link;
    if (link) open_sign_in_link(link);
    return snapshot();
  });
  handle('sapphire:account-cancel', () => account_action(() => accounts.cancel()));
  handle('sapphire:account-refresh', () => account_action(() => accounts.refresh()));
  handle('sapphire:account-select', (id) => account_action(() => accounts.select(id)));
  handle('sapphire:account-remove', (id) => account_action(() => accounts.remove(id)));
  handle('sapphire:copy-client-id', async () => {
    const id = await launcher_id.get();
    clipboard.writeText(id);
    return id;
  });
  handle('sapphire:inspect-runtime', async () => {
    if (model.launcherUpdate) return snapshot();
    if (game_busy()) throw new Error('wait for Java to exit before checking another runtime.');
    // Check files also picks up a newer build; offline, the files already here are checked.
    if (downloads_version(model.settings) && game_files.index) {
      const reset = reset_revision;
      try {
        await game_files.refresh_index({ signal: AbortSignal.timeout(15000) });
        update_download_roots();
      } catch {}
      if (reset !== reset_revision || game_busy()) return snapshot();
    }
    return refresh_runtime({ full: true });
  });
  handle('sapphire:cancel-download', () => {
    download_controller?.abort();
    return snapshot();
  });
  handle('sapphire:save-settings', (value) =>
    enqueue_settings(async () => {
      // Apply each edit to the last completed write, even if the page has not received it yet.
      const settings = validate_preferences(value, model.settings);
      settings.setupDone = model.settings.setupDone;
      // Runtime roots are selected through the native folder picker, never supplied by page content.
      if (versions.some((version) => settings.runtimeRoots[version] !== model.settings.runtimeRoots[version]))
        throw new Error('choose runtime folders with the folder picker.');
      const old_version = model.settings.version;
      model.settings = await write_preferences(model.userData, settings);
      model.settingsError = '';
      if (old_version !== model.settings.version) await refresh_runtime();
      apply_window_background();
      update_tray_menu();
      publish();
      return snapshot();
    })
  );
  handle('sapphire:select-runtime', async () => {
    if (game_busy())
      throw new Error('settings are locked while Java is active.');
    const version = model.settings.version;
    const result = await dialog.showOpenDialog(window, {
      title: t('Choose Sapphire client folder for Minecraft %s', version),
      properties: ['openDirectory']
    });
    if (result.canceled) return snapshot();
    return enqueue_settings(async () => {
      const folder = result.filePaths[0];
      const checked = await inspect_runtime(folder, version, { state: verified_state, full: true });
      if (!['ready', 'prepared'].includes(checked.state))
        throw Object.assign(new Error(checked.message), { code: checked.code });
      model.settings = await write_preferences(model.userData, {
        ...model.settings,
        runtimeRoots: { ...model.settings.runtimeRoots, [version]: folder }
      });
      model.settingsError = '';
      if (model.settings.version === version) {
        ++inspection_revision;
        model.runtime = checked;
      }
      publish();
      return snapshot();
    });
  });
  handle('sapphire:use-included-client', () =>
    enqueue_settings(async () => {
      const version = model.settings.version;
      if (!model.bundledRoots[version] && !game_files) throw new Error('This version has no included client.');
      model.settings = await write_preferences(model.userData, {
        ...model.settings,
        runtimeRoots: { ...model.settings.runtimeRoots, [version]: '' }
      });
      model.settingsError = '';
      return refresh_runtime();
    })
  );
  handle('sapphire:reset-settings', () =>
    enqueue_settings(async () => {
      model.settings = await write_preferences(model.userData, {
        ...defaults,
        setupDone: model.settings.setupDone
      });
      model.settingsError = '';
      apply_window_background();
      update_tray_menu();
      return refresh_runtime();
    })
  );
  handle('sapphire:delete-game-files', () => model.launcherUpdate ? snapshot() : confirm_game_reset());
  handle('sapphire:launch', () => launch());
  handle('sapphire:warmup-start', () => {
    if (model.launcherUpdate || restart_task || finishing_quit || model.resettingGame) return snapshot();
    void warmup.start();
    return snapshot();
  });
  handle('sapphire:warmup-cancel', () => {
    warmup.cancel();
    return snapshot();
  });
  handle('sapphire:warmup-later', async () => {
    if (!model.resettingGame) await warmup.later();
    return snapshot();
  });
  handle('sapphire:stop', async () => {
    const closing = child;
    if (!closing) throw new Error('Open Minecraft before trying to close it.');
    if (stop_requested) return snapshot();
    if (model.process.state !== 'running') throw new Error('Wait for Minecraft to start, then try again.');
    stop_requested = true;
    model.process = {
      ...model.process,
      state: 'stopping',
      message: 'Waiting for Minecraft to save and close.'
    };
    publish();
    try {
      await close_game(closing);
    } catch (error) {
      if (child !== closing) return snapshot();
      stop_requested = false;
      model.process = {
        ...model.process,
        state: 'running',
        message: 'Minecraft is still running.'
      };
      publish();
      throw error;
    }
    return snapshot();
  });
  handle('sapphire:window', (action) => {
    if (action === 'minimize') window?.minimize();
    else if (action === 'close') window?.close();
    else if (action === 'quit') {
      quitting = true;
      app.quit();
    } else throw new Error('unknown window action.');
  });
}

// Windows picks the entry that fits each scale from the ICO; other systems take the PNG.
function app_icon() {
  return path.join(app_root, process.platform === 'win32' ? 'assets/sapphire.ico' : 'assets/sapphire.png');
}

function update_tray_menu() {
  tray?.setContextMenu(
    Menu.buildFromTemplate([
      ...[
        ['Home', '/'],
        ['Settings', '/settings'],
        ['About', '/about']
      ].map(([label, route]) => ({
        label: t(label),
        click: () => show(route)
      })),
      {
        type: 'separator'
      },
      {
        label: t('Show launcher'),
        click: () => show()
      },
      {
        label: t('Quit launcher'),
        click: () => {
          quitting = true;
          app.quit();
        }
      }
    ])
  );
}

async function create_window() {
  launcher_ready = false;
  window = new BrowserWindow({
    autoHideMenuBar: true,
    titleBarOverlay: false,
    icon: app_icon(),
    minWidth: 1100,
    minHeight: 700,
    width: 1100,
    height: 700,
    center: true,
    maximizable: false,
    frame: false,
    show: false,
    resizable: true,
    transparent: false,
    fullscreen: false,
    title: 'Sapphire',
    backgroundColor: window_background(),
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      nodeIntegration: false,
      contextIsolation: true,
      sandbox: true,
      webSecurity: true,
      devTools: !app.isPackaged,
      spellcheck: false
    }
  });
  window.webContents.setWindowOpenHandler(() => ({
    action: 'deny'
  }));
  window.webContents.on('will-navigate', (event) => event.preventDefault());
  window.on('close', (event) => {
    if (!quitting && model.settings.closeAction === 'hide') {
      event.preventDefault();
      window.hide();
    }
  });
  const ready = () => {
    if (launcher_ready) return;
    launcher_ready = true;
    if (!process.argv.includes('--hidden')) window.show();
    for (const link of pending_links.splice(0)) void use_link(link);
  };
  window.once('ready-to-show', ready);
  await window.loadURL(`${origin}/index.html`);
  // Wayland never draws a hidden window, so it would wait forever for its first picture.
  if (process.platform === 'linux') ready();
}
if (!app.requestSingleInstanceLock()) app.quit();
else {
  app.on('second-instance', (_, argv) => {
    if (launcher_ready) show();
    const link = argv.find((arg) => arg.startsWith('sapphire://'));
    if (link) dispatch_link(link);
  });
  app.on('open-url', (event, value) => {
    event.preventDefault();
    dispatch_link(value);
  });
  app.on('before-quit', (event) => {
    quitting = true;
    // Linux asks for a password to update, which must not come up when quitting.
    const update_on_quit = process.platform !== 'linux' && !model.launcherUpdate && launcher_update?.ready && !game_busy();
    if (!finishing_quit && (restart_task || update_on_quit)) {
      event.preventDefault();
      void apply_update();
      return;
    }
    launcher_update?.stop();
    accounts?.dispose();
    warmup.dispose();
    account_bridge?.close();
    child?.unref();
  });
  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') app.quit();
  });
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length) show();
    else void create_window();
  });
  app
    .whenReady()
    .then(async () => {
      system_language = app.getPreferredSystemLanguages()[0] || '';
      start_presence();
      if (app.isPackaged && process.resourcesPath) {
        for (const version of versions) {
          const root = path.join(process.resourcesPath, 'clients', version);
          if (exists_sync(root) && (await read_runtime_version(root).catch(() => null)) === version)
            model.bundledRoots[version] = root;
        }
      }
      if (app.isPackaged) {
        game_files = create_game_files({
          root: path.join(model.userData, 'runtime'),
          base_url: game_server,
          channel: game_channel,
          pinned_keys: keys
        });
        set_signed_builds?.(game_files);
        model.downloads = true;
        await game_files.load_cached();
        for (const build of game_files.index?.builds || []) startup_builds.add(build.buildId);
        update_download_roots();
      }
      try {
        model.settings = await read_preferences(model.userData, read_runtime_version, model.downloads);
      } catch (error) {
        model.settingsError = error.message;
      }
      await remove_old_launcher_install();
      // A player from before the checklist existed has the options file the game writes on its
      // first start.
      for (const version of versions)
        if (await game_has_run(path.join(model.userData, 'game', version))) {
          await finish_setup();
          break;
        }
      launcher_id = create_client_id({ root: model.userData });
      accounts = create_accounts({
        store: create_account_store(model.userData, safe_storage),
        auth: create_microsoft_auth({
          client_id: auth_config.client_id,
          open_browser: (url, signal) => {
            open_sign_in_window({
              // In-game sign-in has its own window, even if launching hid or minimized the launcher.
              BrowserWindow, session, shell, parent: child ? undefined : window, url, signal, icon: app_icon(), title: t('Sign in'),
              // Closing the window cancels the sign-in.
              on_closed: () => {
                try {
                  accounts.cancel();
                } catch {}
              }
            });
          }
        }),
        client_id: auth_config.client_id,
        locked: () => !!child || model.process.state === 'starting',
        publish(value) {
          model.accounts = value;
          publish();
        }
      });
      await accounts.initialize();
      protocol.handle('sapphire-app', async (request) => {
        const url = new URL(request.url);
        if (url.hostname !== 'launcher')
          return new Response('Unknown host', {
            status: 403
          });
        const skin = /^\/account-skin\/([a-f0-9]{32})\.png$/.exec(url.pathname);
        if (skin) {
          const uuid = skin[1];
          const saved = model.accounts.profiles.some((profile) => profile.kind === 'microsoft' && profile.uuid === uuid);
          const png = saved && await account_skin(uuid);
          return png ? new Response(png, { headers: { 'Content-Type': 'image/png' } })
            : new Response(null, { status: 404 });
        }
        let filename;
        try {
          filename = path.resolve(ui_root, `.${decodeURIComponent(url.pathname)}`);
        } catch {
          return new Response('Invalid path', {
            status: 400
          });
        }
        const relative = path.relative(ui_root, filename);
        if (relative.startsWith('..') || path.isAbsolute(relative))
          return new Response('Invalid path', {
            status: 403
          });
        const types = {
          '.html': 'text/html',
          '.js': 'text/javascript',
          '.css': 'text/css',
          '.svg': 'image/svg+xml',
          '.png': 'image/png',
          '.woff2': 'font/woff2'
        };
        try {
          return new Response(await fs.readFile(filename), {
            headers: {
              'Content-Type': types[path.extname(filename)] || 'application/octet-stream'
            }
          });
        } catch {
          return new Response('Resource unavailable', {
            status: 404
          });
        }
      });
      session.defaultSession.setPermissionRequestHandler((_, __, callback) => callback(false));
      session.defaultSession.setPermissionCheckHandler(() => false);
      session.defaultSession.webRequest.onBeforeRequest((details, callback) =>
        callback({
          cancel:
            !details.url.startsWith(`${origin}/`) &&
            !details.url.startsWith('data:') &&
            !details.url.startsWith('devtools:')
        })
      );
      register_ipc();
      void warmup.sweep();
      const first_check = check_updates();
      if (launcher_update || downloads_version(model.settings)) first_check.catch(() => {});
      else await first_check;
      Menu.setApplicationMenu(null);
      tray = new Tray(
        process.platform === 'win32'
          ? app_icon()
          : native_image.createFromPath(app_icon()).resize({
              width: 22,
              height: 22
            })
      );
      tray.setToolTip('Sapphire');
      update_tray_menu();
      tray.on('click', () => show());
      native_theme.on('updated', apply_window_background);
      // Isolated tests must not replace the normal launcher's protocol handler.
      if (app.isPackaged && !user_data_override && !app.isDefaultProtocolClient('sapphire'))
        app.setAsDefaultProtocolClient('sapphire');
      const initial_link = process.argv.find((arg) => arg.startsWith('sapphire://'));
      if (initial_link) pending_links.push(initial_link);
      await create_window();
    })
    .catch((error) => {
      dialog.showErrorBox(t('Sapphire could not start'), sentence(reason(error.message, error.code)));
      app.quit();
    });
}
