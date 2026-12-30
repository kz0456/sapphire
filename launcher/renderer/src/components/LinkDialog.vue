<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { action, state } from '../state.js';
import { around, t } from '../words.js';
import Button from './Button.vue';

// Sign-in with a device code: the player enters the code at microsoft.com/link on any device.
const link = computed(() => state.accounts.operation.link || null);
const page = computed(() => {
  try {
    const url = new URL(link.value.uri);
    return url.host.replace(/^www\./, '') + url.pathname.replace(/\/$/, '');
  } catch {
    return 'microsoft.com/link';
  }
});

const now = ref(Date.now());
const total = ref(0);
let clock;
watch(link, (value, before) => {
  if (value && value.code !== before?.code) total.value = Math.max(1, value.expires_at - Date.now());
}, { immediate: true });
const left = computed(() => Math.max(0, (link.value?.expires_at || 0) - now.value));
const countdown = computed(() => {
  const seconds = Math.ceil(left.value / 1000);
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
});

// The QR code as one path of 1x1 squares, with a four-module quiet zone.
const qr = computed(() => {
  const rows = link.value?.qr;
  if (!Array.isArray(rows) || !rows.length) return null;
  let path = '';
  rows.forEach((row, y) => {
    for (let x = 0; x < row.length; x++) if (row[x] === '1') path += `M${x + 4} ${y + 4}h1v1h-1z`;
  });
  return { size: rows.length + 8, path };
});

const copied = ref(false);
let copied_timer;
async function open() {
  await action((api) => api.openSignInLink());
  copied.value = true;
  clearTimeout(copied_timer);
  copied_timer = setTimeout(() => { copied.value = false; }, 2500);
}

function cancel() {
  action((api) => api.cancelSignIn());
}

function escape(event) {
  if (event.key === 'Escape' && !event.repeat) cancel();
}

const primary = ref(null);
const dialog = ref(null);
onMounted(() => {
  clock = setInterval(() => { now.value = Date.now(); }, 250);
  window.addEventListener('keydown', escape);
});
onBeforeUnmount(() => {
  clearInterval(clock);
  clearTimeout(copied_timer);
  window.removeEventListener('keydown', escape);
});
watch(() => !!link.value, async () => {
  await nextTick();
  (primary.value?.$el || dialog.value)?.focus();
}, { immediate: true });
</script>

<template>
  <div class="dialog-backdrop link-sign-in">
    <section
      ref="dialog" class="dialog" role="dialog" aria-modal="true" aria-labelledby="link-title"
      aria-describedby="link-text" tabindex="-1"
    >
      <h2 id="link-title">{{ t('Sign in with a code') }}</h2>
      <div class="link-body">
        <div class="link-steps">
          <p id="link-text">
            {{ around('On your phone or computer, go to %s and enter this code.')[0] }}<strong>{{ page }}</strong>{{ around('On your phone or computer, go to %s and enter this code.')[1] }}
          </p>
          <div class="link-code" :class="{ waiting: !link }" aria-live="polite">
            <template v-if="link">{{ link.code }}</template>
            <template v-else>{{ t('Getting a code…') }}</template>
          </div>
          <div v-if="link" class="link-expiry">
            <span>{{ left > 0 ? t('Code expires in %s', countdown) : t('Code expired') }}</span>
            <progress max="1" :value="left / total" :aria-label="t('Time left to enter the code')" />
          </div>
        </div>
        <figure class="link-qr" :class="{ waiting: !qr }">
          <svg v-if="qr" :viewBox="`0 0 ${qr.size} ${qr.size}`" shape-rendering="crispEdges" role="img"
            :aria-label="t('QR code for %s', page)">
            <rect :width="qr.size" :height="qr.size" fill="#fff" />
            <path :d="qr.path" fill="#000" />
          </svg>
          <figcaption>{{ t('Or scan to open the page') }}</figcaption>
        </figure>
      </div>
      <div class="dialog-actions">
        <Button type="quiet" @click="cancel">{{ t('Cancel') }}</Button>
        <Button ref="primary" type="accent" :disabled="!link || left <= 0" @click="open">
          {{ t(copied ? 'Code copied' : 'Copy code and open') }}
        </Button>
      </div>
    </section>
  </div>
</template>

<style scoped>
/* Keep the title bar draggable and the native window controls reachable. */
.link-sign-in {
  top: 56px;
  padding-bottom: 80px;
  backdrop-filter: blur(3px);
}

.dialog { width: min(520px, 100%); gap: 14px; }
.link-body {
  display: grid;
  grid-template-columns: 1fr 132px;
  gap: 22px;
  align-items: start;
}

.link-steps { display: grid; gap: 14px; }
.link-steps strong { color: var(--text); font-weight: 600; }

.link-code {
  padding: 12px 0 11px;
  border: 1px solid var(--line-2);
  border-radius: 10px;
  background: var(--fill);
  color: var(--text);
  font: 600 26px/1.2 var(--mono);
  letter-spacing: .16em;
  text-align: center;
  user-select: all;
}

.link-code.waiting {
  color: var(--muted);
  font: 500 14px/1.9 var(--sans);
  letter-spacing: 0;
  user-select: none;
}

.link-expiry { display: grid; gap: 7px; }
.link-expiry span { color: var(--muted); font-size: 12.5px; font-variant-numeric: tabular-nums; }

progress {
  appearance: none;
  width: 100%;
  height: 4px;
  border: none;
  border-radius: 99px;
  overflow: hidden;
  background: var(--fill-2);
}
progress::-webkit-progress-bar { background: transparent; }
progress::-webkit-progress-value {
  background: var(--accent);
  border-radius: 99px;
  transition: width 250ms linear;
}

.link-qr { display: grid; gap: 8px; margin: 0; justify-items: center; }
.link-qr svg, .link-qr.waiting::before {
  width: 132px;
  height: 132px;
  border-radius: 10px;
}
.link-qr.waiting::before {
  content: '';
  background: var(--fill-2);
}
.link-qr figcaption { color: var(--muted); font-size: 11.5px; text-align: center; }

.dialog-actions .quiet { padding: 6px 4px; }

@media (max-width: 520px) {
  .link-body { grid-template-columns: 1fr; }
}
@media (prefers-reduced-motion: reduce) {
  progress::-webkit-progress-value { transition: none; }
}
</style>
