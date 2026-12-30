<script setup>
import { computed, nextTick, ref, watch } from 'vue';
import { useRouter as use_router } from 'vue-router';
import {
  state, action, save, busy, queued_launch, checking, check_files, quiet_check, steady, steady_launch,
  signed_out, runtime_folder, downloaded_client, downloading, download_percent, preparing, prepare_percent
} from '../state.js';
import { launch_view } from '../launch-state.js';
import { say, t } from '../words.js';
import Button from './Button.vue';
import Segments from './Segments.vue';

// The checklist already names the way to play, so Home hides the line that repeats it.
defineProps({ hideNote: Boolean });

const router = use_router();
// Signed out, the button leads to sign-in whatever the client files' state.
const blocked = steady(() => signed_out.value && !busy.value);
const files_ready = steady(() => ['ready', 'prepared'].includes(state.runtime.state));

const queued = queued_launch(launch);
const download_state = computed(() => {
  if (downloading.value) return 'running';
  if (!downloaded_client.value) return '';
  return { 'download-failed': 'failed', 'download-cancelled': 'cancelled', 'not-available': 'unavailable' }[
    state.runtime.code] || '';
});

const view = computed(() =>
  launch_view({
    process: state.process,
    signed_out: blocked.value,
    queued: queued.value,
    checking: checking.value,
    can_launch: steady_launch.value,
    has_folder: !!runtime_folder.value,
    files_ready: files_ready.value,
    settings_error: !!state.settingsError,
    needs_account: ['local', 'microsoft', 'profile'].includes(state.runtime.accountMode),
    download: download_state.value,
    percent: download_percent.value,
    download_line: state.runtime.message,
    preparing: preparing.value,
    prepare_percent: prepare_percent.value,
    prepare_failed: state.warmup?.state === 'error' ? state.warmup.message : ''
  })
);
const working = computed(() => ['progress', 'checking', 'closing'].includes(view.value.phase));
const fill = computed(() => {
  if (view.value.phase !== 'progress') return '';
  if (view.value.percent !== undefined) return `${view.value.percent}%`;
  return `${Math.round(((view.value.step - 0.5) / view.value.steps) * 100)}%`;
});
const versions = [
  { label: '1.7.10', value: '1.7.10' },
  { label: '1.8.9', value: '1.8.9' }
];

function launch() {
  if (quiet_check.value || downloading.value) {
    queued.value = true;
    return;
  }
  return action((api) => api.launch());
}

function run(name) {
  if (name === 'launch') return launch();
  if (name === 'accounts') return router.push('/settings?tab=accounts');
  if (name === 'settings') return router.push('/settings');
  if (name === 'choose') return action((api) => api.selectRuntime());
  if (name === 'check') return check_files();
}

// Closing the game from here takes a second press, on a control that is not the big button.
const confirming = ref(false);
const keep = ref(null);
watch(() => state.process.state, () => { confirming.value = false; });
async function ask_close() {
  confirming.value = true;
  await nextTick();
  keep.value?.$el.focus();
}
function close_game() {
  confirming.value = false;
  return action((api) => api.stop());
}
</script>
<template>
  <div class="launch">
    <div class="launch-actions">
      <span
        v-if="view.phase === 'playing' || view.phase === 'closing'"
        class="launch-primary"
        :class="view.phase"
        role="status"
        :aria-busy="working"
      >
        <span>{{ t(view.label) }}</span>
      </span>
      <button
        v-else
        class="launch-primary"
        :class="view.phase"
        aria-describedby="client-status"
        :aria-busy="working"
        :aria-disabled="!view.press"
        @click="run(view.press)"
      >
        <i v-if="fill" class="launch-fill" :style="{ width: fill }" />
        <span>{{ t(view.label) }}</span>
      </button>
      <Segments
        class="numeric"
        :label="t('Minecraft version')"
        :items="versions"
        :value="state.settings.version"
        :item-class="(item, selected) => (selected ? '' : 'launch-toggle')"
        :disabled="busy"
        @select="$event !== state.settings.version && save({ version: $event })"
      />
    </div>
    <div v-if="view.phase === 'playing'" class="launch-line" @keydown.esc="confirming = false">
      <Transition name="inline" @before-leave="el => el.inert = true">
        <div v-if="confirming" class="confirm-close">
          <span>{{ t('Close the game?') }}</span>
          <Button type="quiet danger" @click="close_game">{{ t('Close game') }}</Button>
          <Button ref="keep" type="quiet" @click="confirming = false">{{ t('Keep playing') }}</Button>
        </div>
        <Button v-else type="quiet" @click="ask_close">{{ t('Close game') }}</Button>
      </Transition>
    </div>
    <p v-else-if="view.line" class="launch-line" :class="{ alert: view.phase === 'failed' }" role="alert">
      <span>{{ say(view.line) }}</span>
      <Button v-if="view.detail === 'check'" type="quiet" :disabled="checking" @click="check_files">{{ t('Check files') }}</Button>
      <Button v-if="view.detail === 'cancel-prepare'" type="quiet" @click="action((api) => api.cancelWarmup())">
        {{ t('Cancel') }}
      </Button>
      <Button v-if="view.detail === 'accounts'" type="quiet" @click="router.push('/settings?tab=accounts')">
        {{ t('Manage accounts') }}
      </Button>
    </p>
  </div>
</template>
