<script setup lang="ts">
import { computed, ref } from 'vue'

import { resolvePosterUrl } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    src?: string | null
    alt: string
    loading?: 'lazy' | 'eager'
  }>(),
  {
    src: '',
    loading: 'lazy',
  },
)

const failed = ref(false)
const resolvedSrc = computed(() => (failed.value ? '/favicon.svg' : resolvePosterUrl(props.src)))
</script>

<template>
  <div class="poster" :class="{ 'poster--fallback': failed }">
    <img
      :src="resolvedSrc"
      :alt="alt"
      :loading="loading"
      decoding="async"
      draggable="false"
      @error="failed = true"
    />
  </div>
</template>

<style scoped>
.poster {
  position: relative;
  width: 100%;
  aspect-ratio: 2 / 3;
  overflow: hidden;
  background: var(--ink-800);
}

.poster img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform var(--duration-slow) var(--ease-out);
  user-select: none;
}

.poster--fallback img {
  padding: 26%;
  object-fit: contain;
  opacity: 0.55;
}
</style>
