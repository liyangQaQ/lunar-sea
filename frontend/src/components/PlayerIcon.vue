<script setup lang="ts">
type IconName =
  | 'play'
  | 'pause'
  | 'next'
  | 'volume'
  | 'muted'
  | 'fullscreen'
  | 'exit-fullscreen'
  | 'check'

withDefaults(
  defineProps<{
    name: IconName
    size?: number
  }>(),
  { size: 22 },
)
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.8"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
  >
    <template v-if="name === 'play'">
      <path d="M8 5.2v13.6c0 .7.8 1.1 1.4.7l10.3-6.8a.8.8 0 0 0 0-1.4L9.4 4.5C8.8 4.1 8 4.5 8 5.2Z" fill="currentColor" stroke="none" />
    </template>
    <template v-else-if="name === 'pause'">
      <rect x="6.5" y="5" width="3.6" height="14" rx="1" fill="currentColor" stroke="none" />
      <rect x="13.9" y="5" width="3.6" height="14" rx="1" fill="currentColor" stroke="none" />
    </template>
    <template v-else-if="name === 'next'">
      <path d="M4.5 6.2v11.6c0 .7.8 1.1 1.4.7l7.8-5.8a.8.8 0 0 0 0-1.4L5.9 5.5c-.6-.4-1.4 0-1.4.7Z" fill="currentColor" stroke="none" />
      <path d="M18.7 5.3v13.4" stroke-width="2.4" />
    </template>
    <template v-else-if="name === 'volume'">
      <path d="M4 9.5v5h3.4l4 3.4V6.1l-4 3.4H4Z" fill="currentColor" stroke="none" />
      <path d="M15 8.6a4.9 4.9 0 0 1 0 6.8" />
      <path d="M17.8 5.8a8.9 8.9 0 0 1 0 12.4" />
    </template>
    <template v-else-if="name === 'muted'">
      <path d="M4 9.5v5h3.4l4 3.4V6.1l-4 3.4H4Z" fill="currentColor" stroke="none" />
      <path d="m15.5 9.5 5 5M20.5 9.5l-5 5" />
    </template>
    <template v-else-if="name === 'fullscreen'">
      <path d="M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5" />
    </template>
    <template v-else-if="name === 'exit-fullscreen'">
      <path d="M9 4v5H4M20 9h-5V4M15 20v-5h5M4 15h5v5" />
    </template>
    <template v-else-if="name === 'check'">
      <path d="m5 12.5 4.5 4.5L19 6.5" />
    </template>
  </svg>
</template>
