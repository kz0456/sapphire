<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { t } from '../words.js';
import Icon from './Icon.vue';

const props = defineProps({ releases: { type: Array, required: true } });
const emit = defineEmits(['close']);
const dialog = ref(null);
const list = ref(null);
const nav = ref(null);
const search = ref(null);
const query = ref('');
const active = ref(0);
const moreBelow = ref(false);
const term = computed(() => query.value.trim().toLowerCase());
const matches = computed(() => {
  const q = term.value;
  if (!q) return props.releases;
  return props.releases.map(entry => {
    if ((entry.version + ' ' + entry.date).toLowerCase().includes(q)) return entry;
    return { ...entry, full: entry.full.filter(line => line.toLowerCase().includes(q)) };
  }).filter(entry => entry.full.length);
});

function highlight(line) {
  const start = term.value ? line.toLowerCase().indexOf(term.value) : -1;
  if (start < 0) return [line];
  const end = start + term.value.length;
  return [line.slice(0, start), line.slice(start, end), line.slice(end)];
}

function scrollToRelease(index) {
  const pane = list.value;
  const top = pane.children[index].offsetTop;
  const smooth = !window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  pane.scrollTo({ top, behavior: smooth ? 'smooth' : 'instant' });
}

function syncSelection() {
  const pane = list.value;
  moreBelow.value = pane.scrollHeight - pane.scrollTop - pane.clientHeight > 2;
  let index = 0;
  while (index + 1 < matches.value.length && pane.children[index + 1].offsetTop <= pane.scrollTop + 2) index++;
  if (active.value === index) return;
  active.value = index;
  nav.value.children[index]?.scrollIntoView({ block: 'nearest' });
}

function showFirst() {
  list.value.scrollTo({ top: 0, behavior: 'instant' });
  nav.value.scrollTo({ top: 0, behavior: 'instant' });
  active.value = 0;
  syncSelection();
}

// Keep the native modal, backdrop and focus trap alive until the exit finishes.
// A higher-priority prompt can still unmount the dialog immediately.
async function dismiss() {
  const el = dialog.value;
  if (!el?.open || el.classList.contains('leaving')) return;
  el.classList.add('leaving');
  await Promise.allSettled(el.getAnimations().map(animation => animation.finished));
  if (el.open) el.close();
}

function keydown(event) {
  if (event.key === 'Escape') {
    event.preventDefault();
    dismiss();
  } else if ((event.key === 'f' && (event.ctrlKey || event.metaKey)) ||
      (event.key === '/' && event.target !== search.value)) {
    event.preventDefault();
    search.value.focus();
    search.value.select();
  }
}

watch(term, showFirst, { flush: 'post' });
// The verified game index can arrive after the player starts reading.
// Refresh the selection without resetting the scrollbar or search.
watch(() => props.releases, syncSelection, { flush: 'post' });
onMounted(async () => {
  dialog.value.showModal();
  await nextTick();
  if (list.value) showFirst();
});
onBeforeUnmount(() => dialog.value?.close());
</script>

<template>
  <Teleport to="body">
    <dialog ref="dialog" class="history-dialog" aria-labelledby="history-title" autofocus
      @close="emit('close')" @cancel.prevent="dismiss" @keydown="keydown" @click.self="dismiss">
      <div class="history-panel">
        <header>
          <span class="history-icon">
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor"
              stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M7 3h7l5 5v11a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM14 3v5h5M9 12h6m-6 4h4" />
            </svg>
          </span>
          <h2 id="history-title">{{ t('Changelog') }}</h2>
          <label class="history-search">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor"
              stroke-width="2" stroke-linecap="round" aria-hidden="true">
              <circle cx="10.7" cy="10.7" r="6.9" /><path d="m16 16 5 5" />
            </svg>
            <input ref="search" v-model="query" type="search" :aria-label="t('Search changes')"
              :placeholder="t('Search changes')" autocomplete="off" />
          </label>
          <button type="button" class="history-close" :aria-label="t('Close changelog')" @click="dismiss">
            <Icon name="close" :size="18" />
          </button>
        </header>
        <nav ref="nav" :aria-label="t('Releases')">
          <button v-for="(entry, i) in matches" :key="entry.version" type="button"
            :aria-current="active === i" @click="scrollToRelease(i)">
            {{ entry.version }}
            <time>{{ entry.date }}</time>
          </button>
        </nav>
        <div ref="list" class="history-list" :class="{ 'more-below': moreBelow }" role="region"
          :aria-label="t('Release notes')" tabindex="0" @scroll="syncSelection">
          <section v-for="entry in matches" :key="entry.version">
            <h3>{{ entry.version }} <time>{{ entry.date }}</time></h3>
            <ul>
              <li v-for="line in entry.full" :key="line">
                <template v-for="(part, i) in highlight(line)" :key="i"><mark v-if="i === 1">{{ part }}</mark><template v-else>{{ part }}</template></template>
              </li>
            </ul>
          </section>
          <p v-if="!matches.length" role="status">{{ t('No changes found') }}</p>
        </div>
      </div>
    </dialog>
  </Teleport>
</template>
