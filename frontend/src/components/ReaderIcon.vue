<script setup lang="ts">
type ReaderIconName =
  | 'arrow-left'
  | 'arrow-right'
  | 'chevron-left'
  | 'chevron-right'
  | 'chevron-down'
  | 'close'
  | 'list'
  | 'search'
  | 'minus'
  | 'plus'
  | 'check'
  | 'book'

withDefaults(
  defineProps<{
    name: ReaderIconName
    size?: number
    strokeWidth?: number
  }>(),
  { size: 18, strokeWidth: 1.7 },
)
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
  >
    <template v-if="name === 'arrow-left'">
      <path d="M20 12H4.5" />
      <path d="m10 5.5-6.2 6.5 6.2 6.5" />
    </template>
    <template v-else-if="name === 'arrow-right'">
      <path d="M4 12h15.5" />
      <path d="m14 5.5 6.2 6.5-6.2 6.5" />
    </template>
    <template v-else-if="name === 'chevron-left'">
      <path d="m14.5 5-7 7 7 7" />
    </template>
    <template v-else-if="name === 'chevron-right'">
      <path d="m9.5 5 7 7-7 7" />
    </template>
    <template v-else-if="name === 'chevron-down'">
      <path d="m5 9.5 7 7 7-7" />
    </template>
    <template v-else-if="name === 'close'">
      <path d="m6 6 12 12" />
      <path d="M18 6 6 18" />
    </template>
    <template v-else-if="name === 'list'">
      <path d="M9 6.5h11M9 12h11M9 17.5h11" />
      <circle cx="4.2" cy="6.5" r="1" fill="currentColor" stroke="none" />
      <circle cx="4.2" cy="12" r="1" fill="currentColor" stroke="none" />
      <circle cx="4.2" cy="17.5" r="1" fill="currentColor" stroke="none" />
    </template>
    <template v-else-if="name === 'search'">
      <circle cx="10.8" cy="10.8" r="6.3" />
      <path d="m15.6 15.6 4.8 4.8" />
    </template>
    <template v-else-if="name === 'minus'">
      <path d="M5 12h14" />
    </template>
    <template v-else-if="name === 'plus'">
      <path d="M12 5v14M5 12h14" />
    </template>
    <template v-else-if="name === 'check'">
      <path d="m5 12.5 4.4 4.4L19 6.8" />
    </template>
    <template v-else-if="name === 'book'">
      <path d="M12 6.6C10 4.9 7.2 4.4 4 5v13c3.2-.6 6-.1 8 1.6 2-1.7 4.8-2.2 8-1.6V5c-3.2-.6-6-.1-8 1.6Z" />
      <path d="M12 6.6v13" />
    </template>
  </svg>
</template>
