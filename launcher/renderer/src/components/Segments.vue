<script setup>
import { ref, watch, onMounted, onBeforeUnmount, nextTick } from 'vue';

const props = defineProps({
  items: {
    type: Array,
    required: true
  },
  value: {
    type: String,
    default: ''
  },
  label: {
    type: String,
    default: undefined
  },
  // 'page' marks the selected item as the current page; 'pressed' as a toggle.
  mode: {
    type: String,
    default: 'pressed'
  },
  itemClass: {
    type: Function,
    default: () => ''
  },
  disabled: Boolean
});
defineEmits(['select']);

const root = ref(null);
const box = ref(null);
let observer;

function measure() {
  const selected = root.value?.querySelector('.segment.on');
  box.value = selected && {
    transform: `translate(${selected.offsetLeft}px, ${selected.offsetTop}px)`,
    width: `${selected.offsetWidth}px`,
    height: `${selected.offsetHeight}px`
  };
}

onMounted(() => {
  measure();
  observer = new ResizeObserver(measure);
  observer.observe(root.value);
});
onBeforeUnmount(() => observer?.disconnect());
watch([() => props.value, () => props.items], () => nextTick(measure));
</script>
<template>
  <div ref="root" class="segments" role="group" :aria-label="label">
    <i v-if="box" class="segment-indicator" :style="box" />
    <button
      v-for="item in items"
      :key="item.value"
      type="button"
      class="segment"
      :class="[{ on: item.value === value }, itemClass(item, item.value === value)]"
      :aria-current="mode === 'page' && item.value === value ? 'page' : undefined"
      :aria-pressed="mode === 'pressed' ? item.value === value : undefined"
      :disabled="disabled"
      @click="$emit('select', item.value)"
    >
      {{ item.label }}
    </button>
  </div>
</template>
