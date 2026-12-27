<script setup lang="ts">
withDefaults(
  defineProps<{
    size?: number
  }>(),
  {
    size: 38,
  },
)
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 48 48"
    fill="none"
    aria-hidden="true"
    focusable="false"
  >
    <circle cx="21.5" cy="24" r="14.5" fill="var(--brand-fill, var(--accent))" />
    <circle cx="29" cy="19.5" r="12.5" fill="var(--brand-cutout, var(--ink-900))" />
    <path
      d="M7.5 28.5c4.3 8.1 14.8 12.1 25.1 9.5"
      stroke="var(--brand-fill, var(--accent))"
      stroke-opacity=".32"
      stroke-width="1"
    />
    <circle cx="36.2" cy="33.6" r="2.7" fill="var(--brand-dot, var(--gold))" />
  </svg>
</template>
