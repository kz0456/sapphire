<script setup>
import { computed } from 'vue';
import { state, action, busy } from '../../state.js';
import { say, t } from '../../words.js';
import Button from '../../components/Button.vue';

const account_busy = computed(() => ['signing-in', 'refreshing'].includes(state.accounts.operation.state));
const selected = computed(() => state.accounts.profiles.find((profile) => profile.id === state.accounts.selected));
</script>
<template>
  <div class="setting-row account-row">
    <div class="setting-details">
      <div class="setting-title">{{ t('Account') }}</div>
      <p>{{ t('Used when you launch.') }}</p>
    </div>
    <div class="runtime-picker">
      <select
        v-if="state.accounts.profiles.length"
        :aria-label="t('Account')"
        :value="state.accounts.selected"
        :disabled="busy || account_busy"
        @change="action((api) => api.selectAccount($event.target.value))"
      >
        <option value="" disabled>{{ t('Choose an account') }}</option>
        <option v-for="profile in state.accounts.profiles" :key="profile.id" :value="profile.id">
          {{ profile.name }}{{ profile.kind === 'microsoft' ? '' : ' (local name)' }}
        </option>
      </select>
      <div class="runtime-actions account-actions">
        <Button
          v-if="state.accounts.configuration.configured"
          :disabled="busy || account_busy || !!state.accounts.storage_error || !!state.accounts.local_error"
          @click="action((api) => api.signIn())"
        >{{ t('Sign in with Microsoft') }}</Button>
        <Button
          v-if="state.accounts.configuration.configured"
          :disabled="busy || account_busy || !!state.accounts.storage_error || !!state.accounts.local_error"
          @click="action((api) => api.signIn('link'))"
        >{{ t('Sign in with a code') }}</Button>
        <Button v-if="selected?.kind === 'microsoft'" :disabled="busy || account_busy" @click="action((api) => api.refreshAccount())">{{ t('Refresh session') }}</Button>
        <Button v-if="selected?.kind === 'microsoft'" :disabled="busy || account_busy" @click="action((api) => api.removeAccount(selected.id))">{{ t('Sign out') }}</Button>
        <Button v-if="state.accounts.can_cancel" :disabled="busy" @click="action((api) => api.cancelSignIn())">{{ t('Cancel') }}</Button>
      </div>
      <p v-if="state.accounts.configuration.configured" class="service-note">
        {{ t('Microsoft sign-in opens in its own window. With a code, you sign in at microsoft.com/link on any device.') }}
      </p>
    </div>
  </div>
  <p v-if="state.accounts.operation.state !== 'idle'" class="service-note" :role="state.accounts.operation.state === 'error' ? 'alert' : 'status'">
    {{ say(state.accounts.operation.message) }}
  </p>
  <p v-if="state.accounts.storage_error" class="service-note" role="alert">{{ say(state.accounts.storage_error.message) }}</p>
  <p v-if="state.accounts.local_error" class="service-note" role="alert">{{ say(state.accounts.local_error.message) }}</p>
</template>
