<script setup lang="ts">
type IconName =
  | 'arrow-right'
  | 'arrow-up-right'
  | 'arrow-left'
  | 'search'
  | 'menu'
  | 'close'
  | 'star'
  | 'chevron-left'
  | 'chevron-right'
  | 'spark'
  | 'user'
  | 'shield'
  | 'mail'
  | 'eye'
  | 'eye-off'
  | 'camera'
  | 'upload'
  | 'settings'
  | 'log-out'
  | 'trash'
  | 'check'
  | 'lock'
  | 'download'
  | 'expand'
  | 'chevron-down'
  | 'image'

withDefaults(
  defineProps<{
    name: IconName
    size?: number
    strokeWidth?: number
  }>(),
  {
    size: 18,
    strokeWidth: 1.7,
  },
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
    <template v-if="name === 'arrow-right'">
      <path d="M4 12h15" />
      <path d="m13.5 6.5 5.5 5.5-5.5 5.5" />
    </template>
    <template v-else-if="name === 'arrow-up-right'">
      <path d="M7 17 17 7" />
      <path d="M8.5 7H17v8.5" />
    </template>
    <template v-else-if="name === 'arrow-left'">
      <path d="M20 12H5" />
      <path d="m10.5 6.5-5.5 5.5 5.5 5.5" />
    </template>
    <template v-else-if="name === 'search'">
      <circle cx="10.8" cy="10.8" r="6.4" />
      <path d="m15.6 15.6 4.9 4.9" />
    </template>
    <template v-else-if="name === 'menu'">
      <path d="M4 7.5h16" />
      <path d="M4 12h16" />
      <path d="M4 16.5h10" />
    </template>
    <template v-else-if="name === 'close'">
      <path d="m6 6 12 12" />
      <path d="M18 6 6 18" />
    </template>
    <template v-else-if="name === 'star'">
      <path
        d="m12 3.6 2.55 5.17 5.7.83-4.12 4.02.97 5.68L12 16.62 6.9 19.3l.97-5.68L3.75 9.6l5.7-.83L12 3.6Z"
        fill="currentColor"
        stroke="none"
      />
    </template>
    <template v-else-if="name === 'chevron-left'">
      <path d="m14.5 5-7 7 7 7" />
    </template>
    <template v-else-if="name === 'chevron-right'">
      <path d="m9.5 5 7 7-7 7" />
    </template>
    <template v-else-if="name === 'spark'">
      <path d="M12 2.8c.6 5.1 3 7.5 8.2 8.2-5.2.7-7.6 3.1-8.2 8.2-.6-5.1-3-7.5-8.2-8.2 5.2-.7 7.6-3.1 8.2-8.2Z" />
    </template>
    <template v-else-if="name === 'user'">
      <circle cx="12" cy="8" r="3.5" />
      <path d="M5 20c.7-3.6 3.3-5.5 7-5.5s6.3 1.9 7 5.5" />
    </template>
    <template v-else-if="name === 'shield'">
      <path d="M12 3 5 6v5.2c0 4.3 2.8 7.7 7 9.8 4.2-2.1 7-5.5 7-9.8V6l-7-3Z" />
      <path d="m9 12 2 2 4-4" />
    </template>
    <template v-else-if="name === 'mail'">
      <rect x="3" y="5" width="18" height="14" rx="2" />
      <path d="m3.5 7 8.5 6 8.5-6" />
    </template>
    <template v-else-if="name === 'eye'">
      <path d="M2.8 12S6.2 5.8 12 5.8 21.2 12 21.2 12 17.8 18.2 12 18.2 2.8 12 2.8 12Z" />
      <circle cx="12" cy="12" r="3" />
    </template>
    <template v-else-if="name === 'eye-off'">
      <path d="m4 4 16 16" />
      <path d="M9.8 5.2A9 9 0 0 1 12 4.9c5.4 0 8.7 4.8 9.2 5.7a15 15 0 0 1-2.3 3.1" />
      <path d="M6.4 6.7A15.5 15.5 0 0 0 2.8 12s3.4 6.1 9.2 6.1c1.5 0 2.9-.4 4.2-1" />
      <path d="M9.9 9.9a3 3 0 0 0 4.2 4.2" />
    </template>
    <template v-else-if="name === 'camera'">
      <path d="M4 8h3l1.6-2.4h6.8L17 8h3a1 1 0 0 1 1 1v9.5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1Z" />
      <circle cx="12" cy="13.5" r="3.2" />
    </template>
    <template v-else-if="name === 'upload'">
      <path d="M12 16V4" />
      <path d="m7 9 5-5 5 5" />
      <path d="M4 20h16" />
    </template>
    <template v-else-if="name === 'settings'">
      <path d="M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3" />
      <path d="M1.5 14h5M9.5 8h5M17.5 16h5" />
    </template>
    <template v-else-if="name === 'log-out'">
      <path d="M10 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4" />
      <path d="m15 17 5-5-5-5" />
      <path d="M20 12H9" />
    </template>
    <template v-else-if="name === 'trash'">
      <path d="M4 7h16" />
      <path d="M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2" />
      <path d="M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12" />
      <path d="M10 11v6M14 11v6" />
    </template>
    <template v-else-if="name === 'check'">
      <path d="m5 12.5 4.5 4.5L19 6.5" />
    </template>
    <template v-else-if="name === 'lock'">
      <rect x="5" y="10.5" width="14" height="9.5" rx="2" />
      <path d="M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5" />
      <path d="M12 14.5v2" />
    </template>
    <template v-else-if="name === 'download'">
      <path d="M12 4v11" />
      <path d="m7.5 11 4.5 4.5 4.5-4.5" />
      <path d="M5 20h14" />
    </template>
    <template v-else-if="name === 'expand'">
      <path d="M9 4H4v5" />
      <path d="m4 4 5.5 5.5" />
      <path d="M15 20h5v-5" />
      <path d="m20 20-5.5-5.5" />
    </template>
    <template v-else-if="name === 'chevron-down'">
      <path d="m5 9.5 7 7 7-7" />
    </template>
    <template v-else-if="name === 'image'">
      <rect x="3" y="4" width="18" height="16" rx="2" />
      <circle cx="8.3" cy="9.3" r="1.4" />
      <path d="m4 17 4.8-4.8 3.6 3.6 2.6-2.6L20 18" />
    </template>
  </svg>
</template>
