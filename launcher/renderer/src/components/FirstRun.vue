<script setup>
import { computed } from 'vue';
import { useRouter as use_router } from 'vue-router';
import {
  state, action, busy, check_files, checking, signed_out, steady, runtime_folder, downloaded_client, downloading
} from '../state.js';
import { first_run_steps } from '../first-run.js';
import { t } from '../words.js';
import Button from './Button.vue';

const router = use_router();
const profile = computed(() => state.accounts.profiles.find((item) => item.id === state.accounts.selected));
// Held through a routine check, so switching version does not untick the step for a second.
const files = steady(() => {
  const runtime = state.runtime.state;
  if (runtime === 'checking') return 'checking';
  if (downloading.value) return 'downloading';
  if (!runtime_folder.value && !downloaded_client.value) return 'missing';
  return ['ready', 'prepared'].includes(runtime) ? 'ready' : 'failed';
});
const steps = computed(() => {
  const operation = state.accounts.operation.state;
  return first_run_steps({
    account_name: signed_out.value ? '' : profile.value?.name || '',
    signing_in: operation === 'signing-in',
    can_cancel: state.accounts.can_cancel,
    can_sign_in:
      state.accounts.configuration.configured && !state.accounts.storage_error && !state.accounts.local_error,
    sign_in_failed: operation === 'error',
    version: state.settings.version,
    files: files.value,
    download_note: downloading.value ? t(state.runtime.message).replace(/[.。]$/, '') : '',
    launched: state.settings.setupDone && busy.value
  });
});
const words = { done: 'Done', next: 'Next', optional: 'Optional' };

function run(name) {
  if (name === 'sign-in') return action((api) => api.signIn());
  if (name === 'sign-in-link') return action((api) => api.signIn('link'));
  if (name === 'cancel') return action((api) => api.cancelSignIn());
  if (name === 'accounts') return router.push('/settings?tab=accounts');
  if (name === 'settings') return router.push('/settings');
  if (name === 'choose') return action((api) => api.selectRuntime());
  if (name === 'check') return check_files();
  if (name === 'cancel-download') return action((api) => api.cancelDownload());
}
</script>
<template>
  <ol class="stats todo" :style="{ '--steps': steps.length }" :aria-label="t('Getting started')">
    <li
      v-for="(step, index) in steps"
      :key="step.key"
      class="stat"
      :class="step.status"
      data-in
      :style="{ '--i': index + 4 }"
    >
      <span class="stat-label">
        <span>{{ String(index + 1).padStart(2, '0') }} {{ t(step.label) }}</span>
        <span v-if="step.status" class="todo-status">{{ t(words[step.status]) }}</span>
      </span>
      <h2>{{ step.key === 'account' && step.status === 'done' ? step.title : t(step.title) }}</h2>
      <p>{{ t(step.note) }}</p>
      <div v-if="step.actions.length" class="runtime-actions">
        <Button
          v-for="item in step.actions"
          :key="item.label"
          :type="item.accent ? 'accent' : item.quiet ? 'quiet' : 'primary'"
          :disabled="busy || (item.run === 'check' && checking)"
          @click="run(item.run)"
        >
          {{ t(item.label) }}
        </Button>
      </div>
    </li>
  </ol>
</template>
