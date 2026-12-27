<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

import { CATEGORIES } from '@/config/catalog'
import type { WorkCard } from '@/types/content'
import { formatScore, workAltText } from '@/utils/format'
import AppIcon from './AppIcon.vue'
import ContentPoster from './ContentPoster.vue'

const props = withDefaults(
  defineProps<{
    work: WorkCard
    eager?: boolean
  }>(),
  {
    eager: false,
  },
)

const category = computed(() => CATEGORIES[props.work.type])
const cardStyle = computed(() => ({
  '--tone': category.value.color,
  '--tone-tint': category.value.tint,
}))
</script>

<template>
  <article class="work-card" :style="cardStyle">
    <RouterLink
      class="work-card__link"
      :to="{ name: 'work-detail', params: { slug: work.slug } }"
      :aria-label="`${work.title}，${work.typeLabel}，评分 ${formatScore(work.rating)}`"
    >
      <div class="work-card__cover">
        <ContentPoster
          :src="work.coverUrl"
          :alt="workAltText(work.title)"
          :loading="eager ? 'eager' : 'lazy'"
        />
      </div>

      <div class="work-card__body">
        <div class="work-card__meta">
          <span class="work-card__type-label">{{ work.typeLabel }}</span>
          <span class="work-card__dot" aria-hidden="true"></span>
          <span>{{ work.releaseYear }}</span>
          <span class="work-card__dot" aria-hidden="true"></span>
          <span class="work-card__creator">{{ work.creator }}</span>
          <span v-if="work.status !== 'completed'" class="work-card__status-wrap">
            <span class="work-card__dot" aria-hidden="true"></span>
            <span class="work-card__status">{{ work.statusLabel }}</span>
          </span>
          <span class="work-card__score">
            <AppIcon name="star" :size="10" />
            {{ formatScore(work.rating) }}
          </span>
        </div>
        <h3 class="work-card__title">{{ work.title }}</h3>
        <p class="work-card__original">{{ work.originalTitle }}</p>
      </div>
    </RouterLink>
  </article>
</template>

<style scoped>
.work-card {
  width: 100%;
}

.work-card__link {
  display: block;
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.work-card__link:hover {
  border-color: var(--tone);
  box-shadow: var(--shadow-md);
}

.work-card__cover {
  position: relative;
  overflow: hidden;
  border-radius: var(--radius-sm);
  background: var(--ink-800);
}

.work-card__cover :deep(.poster img) {
  transition: transform var(--duration-slow) var(--ease-out);
}

.work-card__link:hover :deep(.poster img) {
  transform: scale(1.025);
}

.work-card__body {
  padding: 11px 2px 2px;
}

.work-card__meta {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  margin-bottom: 5px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0;
  line-height: 1.3;
  white-space: nowrap;
}

.work-card__type-label {
  color: var(--tone);
  font-weight: 600;
}

.work-card__status-wrap {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  overflow: hidden;
}

.work-card__status {
  min-width: 0;
  overflow: hidden;
  color: var(--tone);
  font-weight: 600;
  text-overflow: ellipsis;
}

.work-card__creator {
  flex: 0 0 auto;
  max-width: 45%;
  overflow: hidden;
  text-overflow: ellipsis;
}

.work-card__dot {
  flex: 0 0 auto;
  width: 2px;
  height: 2px;
  border-radius: 50%;
  background: currentColor;
}

.work-card__score {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 3px;
  margin-left: auto;
  color: var(--paper-bright);
  font-weight: 600;
}

.work-card__score :deep(svg) {
  color: var(--gold);
}

.work-card__title {
  overflow: hidden;
  color: var(--paper-bright);
  font-size: clamp(16px, 1.3vw, 18px);
  font-weight: 600;
  line-height: 1.4;
  letter-spacing: 0;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition: color var(--duration-fast) var(--ease-soft);
}

.work-card__original {
  margin-top: 2px;
  overflow: hidden;
  color: var(--paper-faint);
  font-size: 12px;
  line-height: 1.45;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.work-card__link:hover .work-card__title {
  color: var(--accent);
}

.work-card__link:focus-visible {
  outline-offset: 2px;
}

@media (max-width: 560px) {
  .work-card__status-wrap {
    display: none;
  }
}
</style>
