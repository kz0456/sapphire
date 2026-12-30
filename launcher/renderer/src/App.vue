<script setup>
import { computed, nextTick, watch, watchEffect } from 'vue';
import { state, busy, action } from './state.js';
import { language, locales, say, t } from './words.js';
import { leave } from './leave.js';
import Header from './components/Header.vue';
import Icon from './components/Icon.vue';
import PrepareDialog from './components/PrepareDialog.vue';
import LauncherUpdateDialog from './components/LauncherUpdateDialog.vue';
import LinkDialog from './components/LinkDialog.vue';

const update = computed(() => state.launcherUpdate?.phase === 'checking' ? null : state.launcherUpdate);
const linking = computed(() =>
  state.accounts.operation.state === 'signing-in' && state.accounts.operation.method === 'link');
const prompting = computed(() => !!update.value || (!state.launcherUpdate && !!state.warmup?.prompt && !busy.value));

// A prompt may replace an open changelog. Return to its trigger rather than
// an element inside the discarded dialog, unless the player moved focus.
let previous;
watch(prompting, async (showing) => {
  if (showing) {
    const focused = document.activeElement;
    previous = focused?.closest('.history-dialog') ? document.querySelector('.rail-history') : focused;
    return;
  }
  const target = previous;
  previous = null;
  await nextTick();
  if (!target?.isConnected || prompting.value) return;
  if (document.activeElement === document.body || document.activeElement?.closest('.prompt-leave-active')) {
    target.focus({ preventScroll: true });
  }
});

watchEffect(() => {
  document.documentElement.dataset.theme = state.settings?.theme || 'dark';
  document.documentElement.lang = locales[language.value];
});
</script>
<template>
  <div class="launcher">
    <div v-if="state.loaded" class="launcher-shell">
      <Header :navigation-disabled="!!update" />
      <Transition name="strip">
        <button
          v-if="state.updateReady && !state.launcherUpdate && !busy"
          class="update-notice"
          @click="action(api => api.applyUpdate())"
        >{{ t('Update ready.') }} <strong>{{ t('Click to restart') }}</strong></button>
      </Transition>
      <Transition name="strip">
        <div
          v-if="!update && (state.settingsError || state.apiError || state.notice)"
          class="message-strip"
          role="alert"
        >
          {{ say(state.settingsError || state.apiError || state.notice) }}
          <button
            v-if="!state.settingsError && (state.apiError || state.notice)"
            :aria-label="t('Dismiss message')"
            @click="
              state.apiError = '';
              state.notice = '';
            "
          >
            <Icon name="close" :size="14" />
          </button>
        </div>
      </Transition>
      <main class="launcher-content" :inert="!!update">
        <RouterView v-slot="{ Component }">
          <Transition name="page" @before-leave="leave">
            <component :is="Component" />
          </Transition>
        </RouterView>
      </main>
      <Transition name="prompt" appear>
        <LauncherUpdateDialog v-if="update" :update="update" />
      </Transition>
      <PrepareDialog v-if="!state.launcherUpdate" />
      <Transition name="prompt" appear>
        <LinkDialog v-if="linking && !update" />
      </Transition>
    </div>
    <div
      v-else
      class="startup-state"
      role="status"
    >
      <img
        src="/assets/sapphire.svg"
        alt=""
      />
      <h1>Sapphire</h1>
      <p>{{ say(state.fatal) || t('Loading…') }}</p>
      <span v-if="!state.fatal" class="startup-bar"><i /></span>
    </div>
  </div>
</template>
