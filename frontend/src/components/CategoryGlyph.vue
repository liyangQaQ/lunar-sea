<script setup lang="ts">
import type { GlyphName } from '@/config/catalog'

withDefaults(
  defineProps<{
    glyph: GlyphName
    size?: number
  }>(),
  {
    size: 76,
  },
)
</script>

<template>
  <svg
    :width="size"
    :height="size * 0.68"
    viewBox="0 0 100 68"
    fill="none"
    stroke="currentColor"
    stroke-width="1.25"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
  >
    <template v-if="glyph === 'film'">
      <rect x="7" y="15" width="86" height="38" rx="3" />
      <circle cx="50" cy="34" r="11" />
      <circle cx="50" cy="34" r="3.2" fill="currentColor" stroke="none" />
      <circle cx="38" cy="27" r="1.6" fill="currentColor" stroke="none" />
      <circle cx="62" cy="41" r="1.6" fill="currentColor" stroke="none" />
      <g fill="currentColor" stroke="none" opacity=".65">
        <rect x="12" y="19" width="5" height="3" rx=".7" />
        <rect x="22" y="19" width="5" height="3" rx=".7" />
        <rect x="73" y="19" width="5" height="3" rx=".7" />
        <rect x="83" y="19" width="5" height="3" rx=".7" />
        <rect x="12" y="46" width="5" height="3" rx=".7" />
        <rect x="22" y="46" width="5" height="3" rx=".7" />
        <rect x="73" y="46" width="5" height="3" rx=".7" />
        <rect x="83" y="46" width="5" height="3" rx=".7" />
      </g>
      <path d="M7 11h86" opacity=".25" />
    </template>

    <template v-else-if="glyph === 'book'">
      <path d="M9 18c13-5 27-3 41 6 14-9 28-11 41-6v35c-13-4-27-2-41 6-14-8-28-10-41-6V18Z" />
      <path d="M50 24v35" />
      <path d="M19 27c8-1 14 1 21 5M19 35c8-1 14 1 21 5M60 32c7-4 13-6 21-5M60 40c7-4 13-6 21-5" opacity=".45" />
      <path d="M66 6v13l4-3 4 3V6" />
    </template>

    <template v-else-if="glyph === 'screen'">
      <rect x="10" y="9" width="80" height="42" rx="5" />
      <path d="M39 21.5 57 30 39 38.5v-17Z" />
      <path d="M34 58h32M44 51l-5 7M56 51l5 7" />
      <path d="M84 17c3 2 4 5 4 8s-1 6-4 8" opacity=".45" />
      <circle cx="21" cy="19" r="1.6" fill="currentColor" stroke="none" />
      <circle cx="27" cy="19" r="1.6" fill="currentColor" stroke="none" opacity=".5" />
    </template>

    <template v-else-if="glyph === 'frame'">
      <rect x="11" y="8" width="78" height="52" rx="3" />
      <rect x="18" y="15" width="64" height="38" rx="1.5" opacity=".6" />
      <circle cx="64" cy="27" r="6.5" />
      <path d="M20 47c8-8 15-11 22-9 7 2 12 7 17 10 6-7 11-11 17-11 5 0 8 4 10 10" />
      <path d="M11 34H4M11 39H7M89 34h7M89 39h4" opacity=".4" />
      <circle cx="29" cy="25" r="1.4" fill="currentColor" stroke="none" opacity=".65" />
      <circle cx="35" cy="22" r="1" fill="currentColor" stroke="none" opacity=".45" />
    </template>

    <template v-else-if="glyph === 'series'">
      <rect x="12" y="22" width="76" height="34" rx="4" />
      <path d="M 40 22 L 30 8 M 60 22 L 70 8" />
      <circle cx="50" cy="8" r="1.8" fill="currentColor" stroke="none" />
      <path d="M 34 61 H 66 M 42 56 L 38 61 M 58 56 L 62 61" />
      <rect x="20" y="30" width="15" height="18" rx="1.5" opacity=".55" />
      <rect x="42" y="30" width="15" height="18" rx="1.5" fill="currentColor" stroke="none" />
      <rect x="64" y="30" width="15" height="18" rx="1.5" opacity=".55" />
      <path d="M 86 29c3 3 4 6 4 9s-1 6-4 9" opacity=".45" />
    </template>
  </svg>
</template>
