<script setup>
import { computed, ref } from 'vue';
import { useRoute as use_route, useRouter as use_router } from 'vue-router';
import { state, action } from '../state.js';
import { t } from '../words.js';
import Icon from './Icon.vue';
import Segments from './Segments.vue';

defineProps({ navigationDisabled: Boolean });

const route = use_route();
const router = use_router();
const profile = computed(() => state.accounts.profiles.find((item) => item.id === state.accounts.selected));
const failed_skin = ref('');
const skin = computed(() => profile.value?.kind === 'microsoft' && failed_skin.value !== profile.value.uuid
  ? `/account-skin/${profile.value.uuid}.png` : '');
const tabs = computed(() => [
  { label: t('Home'), value: '/' },
  { label: t('Settings'), value: '/settings' },
  { label: t('About'), value: '/about' }
]);
</script>
<template>
  <header class="titlebar" :class="{ 'align-left': state.settings.header === 'left' }">
    <button class="brand" :inert="navigationDisabled" :aria-label="t('Sapphire home')" @click="router.push('/')">
      <img src="/assets/sapphire.svg" alt="" />
      <span>Sapphire</span>
    </button>
    <Segments
      class="nav-tabs bare"
      :inert="navigationDisabled"
      :label="t('Main navigation')"
      mode="page"
      :items="tabs"
      :value="route.path"
      :item-class="() => 'nav-tab'"
      @select="router.push($event)"
    />
    <div class="titlebar-actions">
      <button class="account-button" :inert="navigationDisabled" @click="router.push('/settings?tab=accounts')">
        <i aria-hidden="true">
          {{ profile?.name[0] || '+' }}
          <img v-if="skin" :key="skin" :src="skin" alt="" @error="failed_skin = profile.uuid" />
          <img v-if="skin" :key="`${skin}-hat`" class="hat" :src="skin" alt="" />
        </i>
        <span>{{ profile?.name || t('Sign in') }}</span>
      </button>
      <div class="window-actions">
        <button class="window-button" :title="t('Minimize')" :aria-label="t('Minimize')" @click="action((api) => api.window('minimize'))">
          <Icon name="minus" :size="16" />
        </button>
        <button class="window-button close" :title="t('Close')" :aria-label="t('Close')" @click="action((api) => api.window('close'))">
          <Icon name="close" :size="16" />
        </button>
      </div>
    </div>
  </header>
</template>
