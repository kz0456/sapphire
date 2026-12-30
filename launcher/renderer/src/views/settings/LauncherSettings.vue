<script setup>
import { computed } from 'vue';
import {
  state, save, action, busy, checking, check_files, runtime_folder, runtime_message, downloaded_client
} from '../../state.js';
import { names, t } from '../../words.js';
import Button from '../../components/Button.vue';
import Segments from '../../components/Segments.vue';

const choices = computed(() => ({
  theme: [
    { value: 'dark', label: t('Dark') },
    { value: 'light', label: t('Light') },
    { value: 'system', label: t('System') }
  ],
  launchAction: [
    { value: 'keep', label: t('Keep open') },
    { value: 'minimize', label: t('Minimize') },
    { value: 'hide', label: t('Hide launcher') }
  ],
  closeAction: [
    { value: 'hide', label: t('Hide launcher') },
    { value: 'close', label: t('Close launcher') }
  ],
  header: [
    { value: 'center', label: t('Centered') },
    { value: 'left', label: t('Left aligned') }
  ]
}));
</script>
<template>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Language') }}</div>
      <p>{{ t('For the launcher and the game.') }}</p>
    </div>
    <select
      :aria-label="t('Language')"
      :value="state.settings.language"
      :disabled="busy"
      @change="save({ language: $event.target.value })"
    >
      <option value="system">{{ t('System (%s)', names[state.systemLanguage]) }}</option>
      <option v-for="(name, code) in names" :key="code" :value="code">{{ name }}</option>
    </select>
  </div>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Client folder') }}</div>
      <p>{{ t('For Minecraft %s.', state.settings.version) }}</p>
    </div>
    <div class="runtime-picker">
      <code class="local-path">
        {{ runtime_folder || t('No folder selected') }}
      </code>
      <div class="runtime-actions">
        <Button
          :disabled="busy"
          @click="action((api) => api.selectRuntime())"
        >
          {{ t('Choose folder') }}
        </Button>
        <Button
          v-if="state.settings.runtimeRoots[state.settings.version] && (state.bundledRoots?.[state.settings.version] || state.downloads)"
          :disabled="busy"
          @click="action((api) => api.useIncludedClient())"
        >
          {{ state.bundledRoots?.[state.settings.version] ? t('Use included client') : t('Use downloaded client') }}
        </Button>
        <Button
          v-if="runtime_folder || downloaded_client"
          :disabled="busy || checking"
          @click="check_files"
        >
          {{ t('Check files') }}
        </Button>
      </div>
      <p
        v-if="runtime_folder || checking || downloaded_client"
        class="service-note"
        role="status"
      >
        {{ runtime_message }}
      </p>
    </div>
  </div>
  <div
    v-for="row in [
      { key: 'theme', title: 'Theme', detail: 'System follows Windows.' },
      { key: 'launchAction', title: 'Launch action', detail: 'What happens to the launcher when the client starts.' },
      { key: 'closeAction', title: 'Close action', detail: 'What happens when you close the launcher.' },
      { key: 'header', title: 'Header layout', detail: 'Position of the main navigation.' }
    ]"
    :key="row.key"
    class="setting-row"
  >
    <div class="setting-details">
      <div class="setting-title">{{ t(row.title) }}</div>
      <p>{{ t(row.detail) }}</p>
    </div>
    <Segments
      :label="t(row.title)"
      :items="choices[row.key]"
      :value="state.settings[row.key]"
      :disabled="busy"
      @select="save({ [row.key]: $event })"
    />
  </div>
  <div
    v-if="state.settings.advanced"
    class="setting-row"
  >
    <div class="setting-details">
      <div class="setting-title">{{ t('Launcher folder') }}</div>
      <p>{{ t('Launcher settings and data.') }}</p>
    </div>
    <code class="local-path">{{ state.userData }}</code>
  </div>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Game data') }}</div>
      <p>{{ t('Includes worlds, settings and cache for both versions.') }}</p>
    </div>
    <Button :disabled="busy" @click="action((api) => api.deleteGameFiles())">
      {{ t(state.resettingGame ? 'Deleting…' : 'Delete game files') }}
    </Button>
  </div>
</template>
