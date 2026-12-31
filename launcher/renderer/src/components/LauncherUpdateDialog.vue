<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { action, state } from '../state.js';
import { display_version } from '../changelog.js';
import { t } from '../words.js';
import Button from './Button.vue';
import Icon from './Icon.vue';

const props = defineProps({ update: { type: Object, required: true } });
const phase = computed(() => props.update.phase);
const version = computed(() => display_version(props.update.version));
const failed = computed(() => phase.value === 'download-error' || phase.value === 'install-error');
const percent = computed(() => {
  const { done = 0, total } = props.update;
  return total > 0 ? Math.max(0, Math.min(100, Math.floor(done / total * 100))) : null;
});
const title = computed(() => {
  switch (phase.value) {
    case 'downloading': return t('Downloading the launcher update');
    case 'installing': return t('Installing Sapphire %s', version.value);
    case 'download-error': return t('Couldn’t download the update');
    case 'install-error': return t('Couldn’t install the update');
    default: return t(props.update.cached ? 'Launcher update ready' : 'Launcher update available');
  }
});

const dialog = ref(null);
const primary = ref(null);
const later = ref(null);
const deferring = ref(false);
const copied = ref(false);

async function defer() {
  if (phase.value === 'installing' || deferring.value) return;
  deferring.value = true;
  await action((api) => api.deferUpdate());
  deferring.value = false;
}

async function copy() {
  await action((api) => api.copyUpdateCommand());
  copied.value = true;
}

function escape(event) {
  if (event.key === 'Escape' && !event.repeat) defer();
}

onMounted(() => window.addEventListener('keydown', escape));
onBeforeUnmount(() => window.removeEventListener('keydown', escape));
watch(phase, async () => {
  copied.value = false;
  await nextTick();
  (primary.value?.$el || later.value?.$el || dialog.value)?.focus();
}, { immediate: true });
</script>

<template>
  <div class="dialog-backdrop launcher-update">
    <section
      ref="dialog" class="dialog" role="dialog" aria-modal="true" aria-labelledby="update-title"
      aria-describedby="update-text" tabindex="-1"
    >
      <div class="update-heading" :class="{ failed }">
        <span>
          <Icon v-if="phase === 'installing' || (phase === 'offer' && update.cached)" name="refresh" :size="19" />
          <svg v-else width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor"
            stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path v-if="failed" d="M12 7v6m0 3v.1M22 12a10 10 0 1 0-20 0 10 10 0 1 0 20 0" />
            <path v-else d="M12 3v11m-4-4 4 4 4-4M4 15v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3" />
          </svg>
        </span>
        <h2 :key="phase" id="update-title" aria-live="polite">{{ title }}</h2>
      </div>
      <p v-if="phase === 'offer'" id="update-text">
        {{ update.cached
          ? t('Restart Sapphire to install version %s. Choose Later to check your game files now.', version)
          : t('Sapphire will restart after installing version %s. Choose Later to check your game files now.', version) }}
      </p>
      <p v-else-if="phase === 'manual'" id="update-text">
        {{ t('This system can’t install updates from the launcher. Get version %s from the website.', version) }}
      </p>
      <template v-else-if="phase === 'install-error' && update.command">
        <p id="update-text">{{ t('Run this command in a terminal, then restart Sapphire.') }}</p>
        <div class="update-command">
          <code><template v-for="part in update.command.split(/(?<=\/)/)">{{ part }}<wbr></template></code>
          <Button type="quiet" class="copy" @click="copy">
            <span :class="{ hidden: copied }">{{ t('Copy') }}</span>
            <span :class="{ hidden: !copied }">{{ t('Copied') }}</span>
          </Button>
        </div>
      </template>
      <p v-else-if="failed" id="update-text">
        {{ phase === 'download-error'
          ? t('Check your connection and try again, or choose Later to continue with version %s.', display_version(state.appVersion))
          : t('Close any other Sapphire windows and try again, or choose Later to continue with version %s.', display_version(state.appVersion)) }}
      </p>
      <p v-else-if="phase === 'installing'" id="update-text">{{ t('The launcher will restart automatically.') }}</p>
      <p v-else id="update-text" class="update-details">
        {{ t('Version %s', version) }}
        <span v-if="percent !== null">{{ percent }}%</span>
      </p>
      <progress
        v-if="phase === 'downloading' || phase === 'installing'"
        max="100" :value="phase === 'downloading' ? percent : null" aria-labelledby="update-title"
      />
      <div v-if="phase !== 'installing'" class="dialog-actions">
        <Button ref="later" type="quiet" :disabled="deferring" @click="defer">{{ t('Later') }}</Button>
        <Button
          v-if="phase === 'manual'" ref="primary" type="accent" :disabled="deferring"
          @click="action((api) => api.openDownloadPage())"
        >{{ t('Open website') }}</Button>
        <Button
          v-else-if="phase !== 'downloading'" ref="primary" type="accent" :disabled="deferring"
          @click="action((api) => api.installUpdate())"
        >{{ t(failed ? 'Try again' : update.cached ? 'Restart and install' : 'Download and install') }}</Button>
      </div>
    </section>
  </div>
</template>

<style scoped>
/* Keep the title bar draggable and the native window controls reachable. */
.launcher-update {
  top: 56px;
  padding-bottom: 80px;
  backdrop-filter: blur(3px);
}

.update-heading {
  display: flex;
  align-items: center;
  gap: 11px;
  color: var(--accent);
}

.update-heading.failed { color: var(--danger); }
.update-heading h2 { color: var(--text); }
.update-heading span {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: color-mix(in srgb, currentColor 14%, transparent);
}

.update-details { display: flex; justify-content: space-between; }
.update-details span { font: 12px var(--mono); color: var(--text); }
.update-command {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--fill-2);
}
.update-command code {
  flex: 1;
  font: 12px/1.5 var(--mono);
  font-variant-ligatures: none;
  color: var(--text);
  overflow-wrap: anywhere;
  user-select: text;
}
.update-command .copy { display: grid; justify-items: end; margin-right: -4px; padding: 6px 4px; }
/* Both words keep their room, so that the command does not move. */
.update-command .copy span { grid-area: 1 / 1; }
.update-command .hidden { visibility: hidden; }
.dialog-actions .quiet { padding: 6px 4px; }
progress {
  appearance: none;
  width: 100%;
  height: 5px;
  border: none;
  border-radius: 99px;
  overflow: hidden;
}
progress::-webkit-progress-bar { background: transparent; }
progress[value] { background: var(--fill-2); }
progress::-webkit-progress-value {
  background: var(--accent);
  border-radius: 99px;
  transition: width 160ms var(--out);
}
progress:indeterminate {
  background: linear-gradient(var(--accent), var(--accent)) no-repeat center / 33% 100%, var(--fill-2);
  animation: update-progress 1.4s ease-in-out infinite;
}
@keyframes update-progress {
  from { background-position-x: -50%; }
  to { background-position-x: 150%; }
}
@media (prefers-reduced-motion: reduce) {
  progress:indeterminate { animation: none; }
  progress::-webkit-progress-value { transition: none; }
}
</style>
