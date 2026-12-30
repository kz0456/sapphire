<script setup>
defineProps({
  type: {
    type: String,
    default: 'primary'
  },
  disabled: Boolean
});
</script>
<template>
  <button
    type="button"
    :class="['action-button', type]"
    :disabled="disabled"
  >
    <slot />
  </button>
</template>
