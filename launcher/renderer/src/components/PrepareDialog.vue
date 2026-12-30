<script setup>
import { nextTick, ref, watch } from 'vue';
import { state, action, busy } from '../state.js';
import { t } from '../words.js';
import Button from './Button.vue';

const start = ref(null);
const open = ref(false);
watch(() => !!state.warmup?.prompt && !busy.value, async (value) => {
  open.value = value;
  if (!value) return;
  await nextTick();
  start.value?.$el.focus();
}, { immediate: true });

function prepare() {
  if (!open.value) return;
  open.value = false;
  return action((api) => api.startWarmup());
}

function later() {
  if (!open.value) return;
  open.value = false;
  return action((api) => api.warmupLater());
}
</script>
<template>
  <Transition name="prompt" appear>
    <div v-if="open" class="dialog-backdrop" @keydown.esc="later">
      <section class="dialog" role="dialog" aria-modal="true" aria-labelledby="prepare-title" aria-describedby="prepare-text">
        <span class="recommended-badge">{{ t('Recommended') }}</span>
        <h2 id="prepare-title">{{ t('Optimize Sapphire for your PC') }}</h2>
        <p id="prepare-text">
          {{ t('Sapphire runs every effect, item and menu once in the background and saves the result, so nothing stutters the first time it shows up in a match. It takes about a minute.') }}
        </p>
        <div class="dialog-actions">
          <Button type="quiet" @click="later">{{ t('Later') }}</Button>
          <Button ref="start" type="accent" @click="prepare">{{ t('Optimize now') }}</Button>
        </div>
      </section>
    </div>
  </Transition>
</template>
