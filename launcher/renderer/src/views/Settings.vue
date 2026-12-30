<script setup>
import { ref, computed } from 'vue';
import { useRoute as use_route, useRouter as use_router } from 'vue-router';
import { state, action, save, busy } from '../state.js';
import { t } from '../words.js';
import { leave } from '../leave.js';
import Button from '../components/Button.vue';
import Segments from '../components/Segments.vue';
import GameSettings from './settings/GameSettings.vue';
import LauncherSettings from './settings/LauncherSettings.vue';
import AccountSettings from './settings/AccountSettings.vue';

const route = use_route();
const router = use_router();
const tabs = computed(() => [
  { value: 'game', label: t('Game') },
  { value: 'launcher', label: t('Launcher') },
  { value: 'accounts', label: t('Accounts') },
  { value: 'reset', label: t('Reset') }
]);
const tab = computed({
  get: () => ['launcher', 'accounts', 'reset'].includes(route.query.tab) ? route.query.tab : 'game',
  set: (value) => router.replace({ path: '/settings', query: value === 'game' ? {} : { tab: value } })
});
const reset_prompt = ref(false);

async function reset() {
  await action((api) => api.resetSettings());
  reset_prompt.value = false;
}
</script>
<template>
  <section id="settings">
    <div class="settings-top">
      <h1 data-in>{{ t('Settings') }}</h1>
      <Segments
        class="tabs-row vertical bare"
        :label="t('Settings sections')"
        data-in
        style="--i: 1"
        :items="tabs"
        :value="tab"
        @select="
          tab = $event;
          reset_prompt = false;
        "
      />
      <label class="advanced-toggle" data-in style="--i: 2">
        <input
          type="checkbox"
          :checked="state.settings.advanced"
          :disabled="busy"
          @change="save({ advanced: $event.target.checked })"
        />
        {{ t('Show advanced') }}
      </label>
    </div>
    <Transition name="page" @before-leave="leave">
      <div :key="tab" class="settings-component">
        <GameSettings v-if="tab === 'game'" />
        <LauncherSettings v-else-if="tab === 'launcher'" />
        <AccountSettings v-else-if="tab === 'accounts'" />
        <div
          v-else
          class="reset-settings"
        >
          <h2>{{ t('Reset launcher settings') }}</h2>
          <p>
            {{ t('Returns every preference to its default and clears the selected client folders, but keeps your game files.') }}
          </p>
          <Transition name="inline" @before-leave="el => el.inert = true">
            <Button
              v-if="!reset_prompt"
              :disabled="busy"
              type="danger"
              @click="reset_prompt = true"
            >
              {{ t('Reset settings') }}
            </Button>
            <div
              v-else
              class="runtime-actions"
            >
              <Button
                type="danger"
                :disabled="busy"
                @click="reset"
              >
                {{ t('Restore defaults') }}
              </Button>
              <Button @click="reset_prompt = false">{{ t('Cancel') }}</Button>
            </div>
          </Transition>
        </div>
      </div>
    </Transition>
  </section>
</template>
