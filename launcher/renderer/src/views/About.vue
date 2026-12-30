<script setup>
import { ref } from 'vue';
import { state, action } from '../state.js';
import { t } from '../words.js';
import Button from '../components/Button.vue';
import { display_version } from '../changelog.js';

// Copying makes the ID the first time; it is shown once copied.
const client_id = ref('');
async function copy_id() {
  client_id.value = (await action((api) => api.copyClientId())) || '';
}
</script>
<template>
  <section id="about">
    <div class="about-main">
      <img class="about-logo" src="/assets/sapphire.svg" alt="" data-in />
      <h1 data-in style="--i: 1">{{ t('About Sapphire') }}</h1>
      <p class="eyebrow" data-in style="--i: 2">{{ t('Version %s', display_version(state.appVersion)) }}</p>
      <p data-in style="--i: 3">{{ t('Not approved by or associated with Mojang or Microsoft.') }}</p>
      <p data-in style="--i: 4">{{ t('Run independently in Tennessee, United States.') }} <span class="about-contact">help@sapphireclient.com</span></p>
      <p class="about-id runtime-actions" data-in style="--i: 5">
        <Button type="quiet" @click="copy_id">{{ t(client_id ? 'Copied' : 'Copy client ID') }}</Button>
        <code v-if="client_id" class="local-path">{{ client_id }}</code>
      </p>
    </div>
  </section>
</template>
