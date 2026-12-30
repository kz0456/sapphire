<script setup>
import { computed, ref, watch } from 'vue';
import { state, save, busy, action, preparing, prepare_percent } from '../../state.js';
import { say, t } from '../../words.js';
import Button from '../../components/Button.vue';
import Segments from '../../components/Segments.vue';

// Show optimization once the selected client is ready.
const prepare_shown = computed(() => preparing.value || (state.warmup && state.warmup.status !== 'unavailable'));
const prepare_status = computed(() => {
  if (preparing.value) return prepare_percent.value ? t('Optimizing %s%.', prepare_percent.value) : t('Optimizing.');
  if (state.warmup.state === 'error' && state.warmup.version === state.settings.version) return say(state.warmup.message);
  return t({ prepared: 'Optimized.', stale: 'Optimization is out of date.' }[state.warmup.status] || 'Not optimized yet.');
});
const info_open = ref(false);

// Follows the slider while it is dragged. The setting is saved on release.
const ram = ref(state.settings.ram);
watch(() => state.settings.ram, (value) => { ram.value = value; });

const versions = [
  { label: '1.7.10', value: '1.7.10' },
  { label: '1.8.9', value: '1.8.9' }
];

function number(key, value) {
  return save({
    [key]: Number(value)
  });
}
</script>
<template>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Game version') }}</div>
      <p>{{ t('Each version keeps its own settings and worlds.') }}</p>
    </div>
    <Segments
      class="numeric"
      :label="t('Minecraft version')"
      :items="versions"
      :value="state.settings.version"
      :disabled="busy"
      @select="$event !== state.settings.version && save({ version: $event })"
    />
  </div>
  <div v-if="prepare_shown" class="setting-row">
    <div class="setting-details">
      <div class="setting-title setting-title-row">
        {{ t('Optimize for your PC') }}
        <span class="recommended-badge">{{ t('Recommended') }}</span>
        <span class="info-anchor" @mouseenter="info_open = true" @mouseleave="info_open = false">
          <button
            class="info-button"
            type="button"
            :aria-label="t('About Optimize for your PC')"
            :aria-expanded="info_open"
            aria-controls="optimize-info"
            @click="info_open = !info_open"
            @focus="info_open = true"
            @blur="info_open = false"
            @keydown.esc="info_open = false"
          >i</button>
          <Transition name="hint">
            <span v-show="info_open" id="optimize-info" class="info-popover" role="tooltip">
              {{ t('Runs every effect, item and menu once in the background, about a minute, and saves the result, so nothing stutters the first time it shows up in a match.') }}
            </span>
          </Transition>
        </span>
      </div>
      <p :role="state.warmup.state === 'error' ? 'alert' : 'status'">{{ prepare_status }}</p>
    </div>
    <Button v-if="preparing" @click="action((api) => api.cancelWarmup())">{{ t('Cancel') }}</Button>
    <Button v-else :disabled="busy" @click="action((api) => api.startWarmup())">
      {{ t(state.warmup.status === 'prepared' ? 'Optimize again' : 'Optimize') }}
    </Button>
  </div>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Memory allocation') }}</div>
      <p>{{ t('Maximum memory available to the game.') }}</p>
    </div>
    <input
      class="memory-range"
      :aria-label="t('Memory allocation')"
      type="range"
      min="2048"
      max="32768"
      step="512"
      :value="ram"
      :disabled="busy"
      @input="ram = Number($event.target.value)"
      @change="number('ram', $event.target.value)"
    />
    <input
      class="local-input ram-value"
      :aria-label="t('Memory in MiB')"
      type="number"
      min="2048"
      max="32768"
      step="512"
      :value="ram"
      :disabled="busy"
      @change="number('ram', $event.target.value)"
    />
    <span class="unit">{{ t('MiB') }}</span>
  </div>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Preallocate memory') }}</div>
      <p>{{ t('Reserve the full amount when the game starts.') }}</p>
    </div>
    <input
      type="checkbox"
      :aria-label="t('Preallocate')"
      :checked="state.settings.preallocate"
      :disabled="busy"
      @change="save({ preallocate: $event.target.checked })"
    />
  </div>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Resolution') }}</div>
      <p>{{ t('Game window size in pixels.') }}</p>
    </div>
    <input
      class="local-input resolution-value"
      :aria-label="t('Window width')"
      type="number"
      min="640"
      max="7680"
      :disabled="busy || state.settings.fullscreen"
      :value="state.settings.width"
      @change="number('width', $event.target.value)"
    />
    <span class="unit">×</span>
    <input
      class="local-input resolution-value"
      :aria-label="t('Window height')"
      type="number"
      min="480"
      max="4320"
      :disabled="busy || state.settings.fullscreen"
      :value="state.settings.height"
      @change="number('height', $event.target.value)"
    />
  </div>
  <div class="setting-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Fullscreen') }}</div>
      <p>{{ t('Ignores the resolution above.') }}</p>
    </div>
    <input
      type="checkbox"
      :aria-label="t('Fullscreen')"
      :checked="state.settings.fullscreen"
      :disabled="busy"
      @change="save({ fullscreen: $event.target.checked })"
    />
  </div>
  <div
    v-if="state.settings.advanced"
    class="setting-row"
  >
    <div class="setting-details">
      <div class="setting-title">{{ t('Game folder') }}</div>
      <p>{{ t('Sapphire keeps game settings in its own folder.') }}</p>
    </div>
    <code class="local-path">{{ state.userData }}/game/{{ state.settings.version }}</code>
  </div>
</template>
