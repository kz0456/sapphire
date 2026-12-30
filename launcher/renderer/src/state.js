import { reactive, computed, ref, shallowRef, watch, watchEffect } from 'vue';
import { language, say, t } from './words.js';

export const state = reactive({
  revision: 0,
  loaded: false,
  fatal: '',
  apiError: '',
  appVersion: '',
  updateReady: false,
  launcherUpdate: null,
  userData: '',
  settings: null,
  settingsError: '',
  language: 'en',
  systemLanguage: 'en',
  accounts: {
    selected: '',
    profiles: [],
    can_cancel: false,
    operation: { state: 'idle', code: '', message: 'Loading accounts…' },
    configuration: { configured: false, code: '', message: '' },
    storage_error: null,
    local_error: null
  },
  verification: {
    launch_allowed: false,
    state: 'unfinished',
    message: ''
  },
  runtime: {
    state: 'checking',
    message: 'Checking client files…'
  },
  process: {
    state: 'idle',
    message: ''
  },
  notice: '',
  resettingGame: false,
  warmup: { state: 'idle', version: '', progress: { done: 0, total: 0 }, message: '', status: 'unavailable', prompt: false }
});
// Prepare game: the windowless run that builds the game's caches. It locks what a game locks.
export const preparing = computed(() => state.warmup?.state === 'running');
export const prepare_percent = computed(() => {
  const { done = 0, total = 0 } = state.warmup?.progress || {};
  return total ? Math.min(100, Math.floor((done / total) * 100)) : 0;
});
export const busy = computed(() =>
  ['starting', 'running', 'stopping'].includes(state.process.state) || preparing.value || state.resettingGame
);
export const runtime_folder = computed(() => state.settings &&
  (state.settings.runtimeRoots[state.settings.version] || state.bundledRoots?.[state.settings.version] ||
    state.downloadRoots?.[state.settings.version]));
// The selected version's files come from Sapphire's server rather than a folder.
export const downloaded_client = computed(() => !!state.settings &&
  !state.settings.runtimeRoots[state.settings.version] && !state.bundledRoots?.[state.settings.version] &&
  (!!state.downloadRoots?.[state.settings.version] || ['downloading', 'download-failed', 'download-cancelled',
    'not-available', 'game-files-deleted'].includes(state.runtime.code)));
export const downloading = computed(() => state.runtime.state === 'downloading');
// Whole percent of the running download, 0 while it is being prepared.
export const download_percent = computed(() => {
  const { done = 0, total = 0 } = state.runtime.progress || {};
  return total ? Math.min(100, Math.floor((done / total) * 100)) : 0;
});
const can_launch = computed(
  () =>
    state.verification.launch_allowed &&
    state.runtime.state === 'ready' &&
    !busy.value &&
    !state.settingsError &&
    (!['local', 'microsoft', 'profile'].includes(state.runtime.accountMode) ||
      state.accounts.profiles.some(
        (profile) =>
          profile.id === state.accounts.selected &&
          (state.runtime.accountMode === 'profile' || profile.kind === state.runtime.accountMode)
      ))
);
export { can_launch as canLaunch };

// A press during a check or download applies only to the selected version and account.
export function queued_launch(on_ready) {
  const queued = ref(false);
  watch([() => state.settings.version, () => state.accounts.selected], () => {
    queued.value = false;
  }, { flush: 'sync' });
  watch(() => state.runtime.state, (value) => {
    if (value === 'checking' || value === 'downloading' || !queued.value) return;
    queued.value = false;
    if (can_launch.value) on_ready();
  });
  return queued;
}

// Whether there is no account that the selected client accepts.
export const signed_out = computed(
  () =>
    !state.accounts.profiles.some(
      (profile) =>
        profile.id === state.accounts.selected &&
        (!['local', 'microsoft'].includes(state.runtime.accountMode) || profile.kind === state.runtime.accountMode)
    )
);

// The first-run checklist on Home. Once the main process marks it finished it is gone for good;
// when a first launch finishes it, it stays, fully ticked, until that game closes.
const first_game = ref(false);
watch(() => state.settings?.setupDone, (done, before) => {
  if (done && before === false && busy.value) first_game.value = true;
});
watch(busy, (value) => {
  if (!value) first_game.value = false;
});
export const show_setup = computed(() => !!state.settings && (!state.settings.setupDone || first_game.value));

// Changing version or folder re-checks the client files, which takes about a second. The interface
// keeps its settled wording and controls for that long, so a routine check does not flicker. The
// first check, a check the player asked for and a check that runs long are announced.
const SLOW_CHECK = 2500;
const announced = ref(false);
let settled = false;
let requested = false;
let slow_timer;
watch(() => state.runtime.state, (value) => {
  clearTimeout(slow_timer);
  announced.value = value === 'checking' && (!settled || requested);
  if (value === 'checking') slow_timer = setTimeout(() => { announced.value = true; }, SLOW_CHECK);
  else {
    settled = true;
    requested = false;
  }
}, { immediate: true, flush: 'sync' });

export const checking = computed(() => state.runtime.state === 'checking' && announced.value);
export const quiet_check = computed(() => state.runtime.state === 'checking' && !announced.value);

export async function check_files() {
  if (state.runtime.state === 'checking') return;
  requested = true;
  await action((api) => api.inspectRuntime());
  requested = false;
}

// The getter's value, held while a routine check runs.
export function steady(getter) {
  const value = shallowRef(getter());
  watchEffect(() => {
    const next = getter();
    if (!quiet_check.value) value.value = next;
  }, { flush: 'sync' });
  return value;
}

const live_runtime_message = computed(() => {
  if (state.runtime.state === 'checking' || !state.settings) return t('Checking client files…');
  if (downloaded_client.value && !['ready', 'prepared'].includes(state.runtime.state))
    return say(state.runtime.message, state.runtime.code);
  if (!runtime_folder.value) return t('Choose a client folder for Minecraft %s.', state.settings.version);
  if (state.runtime.code === 'not-configured')
    return t('The selected client folder could not be found. Choose another folder.');
  if (['ready', 'prepared'].includes(state.runtime.state)) {
    if (!state.verification.launch_allowed) return t('This client is not ready to launch.');
    if (!can_launch.value && !busy.value && !state.settingsError)
      return t('Sign in to launch.');
    return t('Client files checked.');
  }
  return say(state.runtime.message, state.runtime.code);
});
export const runtime_message = steady(() => live_runtime_message.value);
export const steady_launch = steady(() => can_launch.value);

export const process_message = computed(() => {
  const messages = {
    starting: 'Starting client…',
    running: 'Client process is running.',
    stopping: 'Closing client…',
    stopped: 'Client closed.',
    exited: 'Client process exited.'
  };
  return t(messages[state.process.state]) || say(state.process.message);
});

function apply_snapshot(value) {
  if (value?.revision >= state.revision) {
    Object.assign(state, value);
    language.value = value.language || 'en';
  }
}

export async function action(callback) {
  state.apiError = '';
  try {
    const value = await callback(window.sapphire);
    apply_snapshot(value);
    return value;
  } catch (error) {
    state.apiError = error.message;
  }
}

export function save(changes) {
  return action((api) => api.saveSettings(changes));
}

export async function initialize(router) {
  if (!window.sapphire) {
    state.fatal =
      'Open Sapphire from the desktop launcher.';
    return;
  }
  window.sapphire.onState((value) => {
    // Vue's reactive proxy cannot be returned through the context bridge.
    apply_snapshot(value);
  });
  window.sapphire.onRoute((route) => {
    void router.push(route);
  });
  try {
    apply_snapshot(await window.sapphire.bootstrap());
    state.loaded = true;
  } catch (error) {
    state.fatal = error.message;
  }
}
