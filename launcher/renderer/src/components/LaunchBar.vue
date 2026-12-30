<script setup>
import { computed } from 'vue';
import { useRouter as use_router } from 'vue-router';
import {
  state, action, busy, checking, check_files, steady, runtime_folder, runtime_message, process_message,
  downloaded_client, downloading
} from '../state.js';
import { t } from '../words.js';
import Button from './Button.vue';

const router = use_router();
const profile = computed(() => state.accounts.profiles.find((item) => item.id === state.accounts.selected));
const failed = steady(() => state.runtime.state === 'error' || state.process.state === 'error');
const status = computed(() => process_message.value || runtime_message.value);
const title = computed(() => {
  if (state.settings.runtimeRoots[state.settings.version]) return t('Custom folder');
  if (state.bundledRoots?.[state.settings.version]) return t('Included client');
  if (downloaded_client.value) {
    if (downloading.value) return t('Downloading');
    return t(['ready', 'prepared'].includes(state.runtime.state) ? 'Installed' : 'Not installed');
  }
  return t('No folder');
});
</script>
<template>
  <div class="stats">
    <div class="stat" data-in style="--i: 4">
      <span class="stat-label">{{ t('Client installation') }}</span>
      <h2>{{ title }}</h2>
      <Transition name="swap" mode="out-in">
        <p id="client-status" :key="status" :role="failed ? 'alert' : 'status'">
          {{ status }}
        </p>
      </Transition>
      <code v-if="runtime_folder && !downloaded_client" class="local-path" :title="runtime_folder">{{ runtime_folder }}</code>
      <div class="runtime-actions">
        <Button v-if="downloading" type="quiet" @click="action((api) => api.cancelDownload())">{{ t('Cancel') }}</Button>
        <template v-else>
          <Button v-if="!downloaded_client" type="quiet" :disabled="busy" @click="action((api) => api.selectRuntime())">
            {{ t(runtime_folder ? 'Change folder' : 'Choose folder') }}
          </Button>
          <Button
            v-if="runtime_folder || downloaded_client"
            type="quiet"
            :disabled="busy || checking"
            @click="check_files"
          >
            {{ t('Check files') }}
          </Button>
        </template>
      </div>
    </div>
    <div class="stat" data-in style="--i: 5">
      <span class="stat-label">{{ t('Account') }}</span>
      <h2>{{ profile?.name || t('Signed out') }}</h2>
      <p>{{ t(profile ? (profile.kind === 'microsoft' ? 'Microsoft account' : 'Local name') : 'Sign in to play') }}</p>
      <div class="runtime-actions">
        <Button type="quiet" @click="router.push('/settings?tab=accounts')">
          {{ t(profile ? 'Manage accounts' : 'Sign in') }}
        </Button>
      </div>
    </div>
    <div class="stat" data-in style="--i: 6">
      <span class="stat-label">{{ t('Game') }}</span>
      <h2>Vulkan</h2>
      <p>{{ t('%s MiB memory', state.settings.ram) }}</p>
      <div class="runtime-actions">
        <Button type="quiet" @click="router.push('/settings')">{{ t('Game settings') }}</Button>
      </div>
    </div>
  </div>
</template>
