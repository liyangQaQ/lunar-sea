<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import { readingCategoryMeta } from '@/config/reading'
import type { ReadingBook } from '@/types/reading'

const props = withDefaults(
  defineProps<{
    book: Pick<ReadingBook, 'title' | 'author' | 'coverUrl' | 'category'>
    eager?: boolean
    sizes?: string
  }>(),
  { eager: false, sizes: undefined },
)

const failed = ref(false)
const meta = computed(() => readingCategoryMeta(props.book.category))
const coverUrl = computed(() => props.book.coverUrl || '')

watch(coverUrl, () => {
  failed.value = false
})
</script>

<template>
  <div
    class="book-cover"
    :class="{ 'is-fallback': !coverUrl || failed }"
    :style="{ '--cover-accent': meta.accent, '--cover-tint': meta.tint }"
  >
    <img
      v-if="coverUrl && !failed"
      class="book-cover__image"
      :src="coverUrl"
      :alt="`《${book.title}》封面`"
      :loading="eager ? 'eager' : 'lazy'"
      decoding="async"
      :sizes="sizes"
      @error="failed = true"
    />
    <div
      v-else
      class="book-cover__fallback"
      role="img"
      :aria-label="`《${book.title}》文字版封面`"
    >
      <span class="book-cover__imprint">月海阅海</span>
      <span class="book-cover__moon" aria-hidden="true"></span>
      <span class="book-cover__monogram" aria-hidden="true">{{ meta.monogram }}</span>
      <span class="book-cover__title">{{ book.title }}</span>
      <span class="book-cover__author">{{ book.author }}</span>
    </div>
  </div>
</template>

<style scoped>
.book-cover {
  position: relative;
  width: 100%;
  aspect-ratio: 2 / 3;
  overflow: hidden;
  border-radius: 3px 5px 5px 3px;
  background: #e8dfcf;
  box-shadow:
    0 16px 30px -12px rgba(14, 27, 23, 0.36),
    0 2px 5px rgba(14, 27, 23, 0.18);
  container-type: inline-size;
}

.book-cover::after {
  position: absolute;
  inset: 0;
  border-radius: inherit;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.17);
  content: '';
  pointer-events: none;
}

.book-cover__image {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.book-cover__fallback {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  padding: 8cqw;
  overflow: hidden;
  color: #f4ead6;
  background:
    radial-gradient(circle at 78% 24%, color-mix(in srgb, var(--cover-accent) 67%, #ffffff) 0 11%, transparent 11.6%),
    radial-gradient(circle at 78% 24%, transparent 0 16%, color-mix(in srgb, var(--cover-accent) 55%, transparent) 16.5% 17%, transparent 17.5%),
    linear-gradient(150deg, color-mix(in srgb, var(--cover-accent) 68%, #162622) 0%, #162622 64%, #0d1816 100%);
  font-family: var(--font-reading-serif);
}

.book-cover__fallback::before {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 5.5cqw;
  width: 1px;
  background: color-mix(in srgb, var(--cover-accent) 70%, transparent);
  content: '';
}

.book-cover__imprint {
  position: relative;
  z-index: 1;
  font-family: var(--font-reading-sans);
  font-size: 4.2cqw;
  letter-spacing: 0.2em;
  opacity: 0.86;
}

.book-cover__moon {
  position: absolute;
  top: 16%;
  right: 13%;
  width: 23cqw;
  height: 23cqw;
  border: 1px solid color-mix(in srgb, var(--cover-accent) 72%, transparent);
  border-radius: 50%;
}

.book-cover__monogram {
  position: absolute;
  top: 13%;
  right: 8%;
  color: color-mix(in srgb, var(--cover-accent) 58%, #ffffff);
  font-size: 44cqw;
  font-weight: 600;
  line-height: 1;
  opacity: 0.2;
}

.book-cover__title {
  position: relative;
  z-index: 1;
  width: 90%;
  margin-top: auto;
  margin-bottom: 7cqw;
  font-size: 12.5cqw;
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: 0.02em;
  text-wrap: balance;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 4;
  overflow: hidden;
}

.book-cover__author {
  position: relative;
  z-index: 1;
  overflow: hidden;
  color: color-mix(in srgb, var(--cover-accent) 62%, #ffffff);
  font-family: var(--font-reading-sans);
  font-size: 4.8cqw;
  letter-spacing: 0.04em;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
