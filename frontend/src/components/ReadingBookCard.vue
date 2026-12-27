<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

import { readingCategoryMeta } from '@/config/reading'
import type { ReadingBook, ReadingProgress } from '@/types/reading'
import BookCover from './BookCover.vue'
import ReaderIcon from './ReaderIcon.vue'

const props = withDefaults(
  defineProps<{
    book: ReadingBook
    progress?: ReadingProgress | null
    eager?: boolean
  }>(),
  { progress: null, eager: false },
)

const meta = computed(() => readingCategoryMeta(props.book.category))
const progressWidth = computed(() => {
  if (!props.progress) return 0
  return Math.min(100, Math.max(2, props.progress.progressPercent))
})
const finished = computed(() => (props.progress?.progressPercent ?? 0) >= 99.5)
</script>

<template>
  <RouterLink
    class="book-card"
    :style="{ '--card-accent': meta.accent, '--card-tint': meta.tint }"
    :to="{ name: 'book-detail', params: { slug: book.slug } }"
  >
    <div class="book-card__art">
      <BookCover :book="book" :eager="eager" sizes="(max-width: 620px) 44vw, (max-width: 980px) 28vw, 190px" />
      <span class="book-card__category">{{ meta.label }}</span>
      <span v-if="finished" class="book-card__badge book-card__badge--done">
        <ReaderIcon name="check" :size="11" :stroke-width="2" />
        已读完
      </span>
      <span v-else-if="progress" class="book-card__badge">
        {{ Math.round(progress.progressPercent) }}%
      </span>
      <span class="book-card__open" aria-hidden="true">
        <ReaderIcon name="arrow-right" :size="16" />
      </span>
    </div>

    <div class="book-card__copy">
      <h3 class="book-card__title">{{ book.title }}</h3>
      <p class="book-card__author">{{ book.author }}</p>
      <div v-if="progress" class="book-card__track" aria-hidden="true">
        <span :style="{ width: `${progressWidth}%` }"></span>
      </div>
      <p class="book-card__meta">
        <span>{{ book.chapterCount }} 章</span>
        <span class="book-card__dot" aria-hidden="true"></span>
        <span>{{ book.sourceFormat.toUpperCase() }}</span>
      </p>
    </div>
  </RouterLink>
</template>

<style scoped>
.book-card {
  display: flex;
  min-width: 0;
  flex-direction: column;
  border-radius: 5px;
  color: inherit;
  transition: transform 320ms var(--ease-out);
}

.book-card__art {
  position: relative;
  padding: 9px 10px 0;
  transition: transform 360ms var(--ease-out);
}

.book-card:hover .book-card__art,
.book-card:focus-visible .book-card__art {
  transform: translateY(-7px) rotate(-1.2deg);
}

.book-card:hover .book-cover,
.book-card:focus-visible .book-cover {
  box-shadow:
    0 25px 42px -15px rgba(14, 27, 23, 0.46),
    0 3px 8px rgba(14, 27, 23, 0.2);
}

.book-card__category {
  position: absolute;
  top: 18px;
  left: 17px;
  z-index: 2;
  padding: 3px 7px 3px 6px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 2px;
  color: #fff5e3;
  background: rgba(10, 21, 18, 0.56);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  letter-spacing: 0.12em;
  backdrop-filter: blur(5px);
}

.book-card__badge {
  position: absolute;
  right: 16px;
  bottom: -10px;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 8px;
  border: 1px solid var(--paper-edge, #f3ede2);
  border-radius: 2px;
  color: var(--room-deep, #234238);
  background: #f5eee1;
  box-shadow: 0 2px 8px rgba(19, 34, 28, 0.18);
  font-family: var(--font-mono);
  font-size: 10px;
  line-height: 1.2;
}

.book-card__badge--done {
  color: #fff9ea;
  background: var(--card-accent, #2c6855);
}

.book-card__open {
  position: absolute;
  right: 20px;
  bottom: 36px;
  z-index: 3;
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border-radius: 50%;
  color: #243a33;
  background: #f8f1e4;
  box-shadow: 0 5px 13px rgba(10, 20, 17, 0.28);
  opacity: 0;
  transform: translateY(7px) scale(0.9);
  transition:
    opacity 220ms var(--ease-out),
    transform 220ms var(--ease-out);
}

.book-card:hover .book-card__open,
.book-card:focus-visible .book-card__open {
  opacity: 1;
  transform: translateY(0) scale(1);
}

.book-card__copy {
  min-width: 0;
  padding: 22px 10px 0;
}

.book-card__title {
  display: -webkit-box;
  overflow: hidden;
  margin: 0;
  color: #1c2a25;
  font-family: var(--font-reading-serif);
  font-size: 17px;
  font-weight: 650;
  line-height: 1.45;
  letter-spacing: 0.01em;
  text-wrap: balance;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.book-card__author {
  overflow: hidden;
  margin-top: 5px;
  color: #7d7568;
  font-size: 12px;
  letter-spacing: 0.02em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.book-card__track {
  height: 2px;
  margin-top: 12px;
  overflow: hidden;
  border-radius: 2px;
  background: rgba(34, 57, 48, 0.12);
}

.book-card__track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--card-accent);
  transition: width 300ms var(--ease-out);
}

.book-card__meta {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-top: 10px;
  color: #8b8274;
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.04em;
}

.book-card__dot {
  width: 2px;
  height: 2px;
  border-radius: 50%;
  background: currentColor;
}

@media (hover: none) {
  .book-card__open {
    display: none;
  }
}

@media (max-width: 620px) {
  .book-card__art {
    padding: 7px 7px 0;
  }

  .book-card__category {
    top: 14px;
    left: 12px;
    padding: 2px 5px;
    font-size: 9px;
  }

  .book-card__badge {
    right: 11px;
    bottom: -9px;
    font-size: 9px;
  }

  .book-card__copy {
    padding: 18px 7px 0;
  }

  .book-card__title {
    font-size: 15px;
  }

  .book-card__author {
    font-size: 11px;
  }

  .book-card__meta {
    font-size: 9px;
  }
}
</style>
