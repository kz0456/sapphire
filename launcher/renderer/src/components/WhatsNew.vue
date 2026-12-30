<script setup>
import { computed, ref, shallowRef, watch } from 'vue';
import { state } from '../state.js';
import bundled from '../changelog.json';
import { release_history } from '../changelog.js';
import { release_date, t } from '../words.js';
import ChangelogDialog from './ChangelogDialog.vue';

const remote = shallowRef([]);
const history = computed(() => release_history(bundled, remote.value).map((item) => ({
  ...item,
  date: release_date(item),
  changes: item.changes.map(({ text }) => ({ text: t(text) })),
  full: item.full.map((line) => t(line))
})));
const entry = computed(() => history.value[0]);
const open = ref(false);

// The index can change without a launcher update. Only ask for a new copy
// when its signed sequence changes, never on download progress.
watch(() => state.gameSequence, async (sequence, _, onCleanup) => {
  if (!sequence) {
    remote.value = [];
    return;
  }
  let stale = false;
  onCleanup(() => { stale = true; });
  try {
    const entries = await window.sapphire.changelog();
    if (!stale) remote.value = entries;
  } catch {
    // The bundled archive remains available offline.
  }
}, { immediate: true });

watch(() => state.launcherUpdate || state.warmup?.prompt, value => {
  if (value) open.value = false;
});
</script>
<template>
  <aside v-if="entry" class="rail" aria-labelledby="whats-new">
    <header>
      <h2 id="whats-new">{{ t('What’s new') }}</h2>
      <button type="button" class="rail-history" aria-haspopup="dialog" @click="open = true">
        {{ t('View full changelog') }}
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor"
          stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="m9 6 6 6-6 6" />
        </svg>
      </button>
      <span class="eyebrow">{{ entry.version }}</span>
    </header>
    <div v-for="change in entry.changes" :key="change.text" class="rail-item">
      <span class="rail-note">{{ change.text }}</span>
    </div>
    <ChangelogDialog v-if="open" :releases="history" @close="open = false" />
  </aside>
</template>
