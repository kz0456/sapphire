<script setup>
import { state, show_setup } from '../state.js';
import { t } from '../words.js';
import FirstRun from '../components/FirstRun.vue';
import LaunchBar from '../components/LaunchBar.vue';
import LaunchButton from '../components/LaunchButton.vue';
import WhatsNew from '../components/WhatsNew.vue';
</script>
<template>
  <section class="home" :aria-label="t('Client')">
    <svg class="home-mark" viewBox="0 0 64 64" aria-hidden="true">
      <path d="M32 .5 63.5 32 32 63.5 .5 32z" />
    </svg>
    <div class="home-top">
      <div class="game-intro">
        <p class="eyebrow" data-in>Minecraft <b>/</b> Java Edition</p>
        <h1 :key="state.settings.version" class="version" :aria-label="`Minecraft ${state.settings.version}`">
          <span v-for="(letter, index) in state.settings.version" :key="index" :style="{ '--i': index }" aria-hidden="true">{{ letter }}</span>
        </h1>
        <LaunchButton data-in style="--i: 3" :hide-note="show_setup" />
      </div>
      <WhatsNew data-in style="--i: 4" />
    </div>
    <FirstRun v-if="show_setup" />
    <LaunchBar v-else />
  </section>
</template>
