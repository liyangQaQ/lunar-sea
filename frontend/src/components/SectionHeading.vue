<script setup lang="ts">
import { RouterLink, type RouteLocationRaw } from 'vue-router'

import AppIcon from './AppIcon.vue'

defineProps<{
  index: string
  kicker: string
  linkText?: string
  linkTo?: RouteLocationRaw
}>()
</script>

<template>
  <header v-reveal class="section-heading">
    <div class="section-heading__rail">
      <span class="section-heading__index">{{ index }}</span>
      <span class="section-heading__line" aria-hidden="true"></span>
      <span class="section-heading__kicker">{{ kicker }}</span>
    </div>

    <div class="section-heading__row">
      <div class="section-heading__title">
        <slot name="title" />
      </div>

      <div class="section-heading__aside">
        <slot name="aside">
          <RouterLink v-if="linkTo && linkText" class="link-arrow" :to="linkTo">
            {{ linkText }}
            <AppIcon name="arrow-right" :size="15" />
          </RouterLink>
        </slot>
      </div>
    </div>
  </header>
</template>

<style scoped>
.section-heading {
  margin-bottom: clamp(24px, 3.2vw, 40px);
}

.section-heading__rail {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
  color: var(--paper-faint);
  font-size: 11px;
  letter-spacing: 0.04em;
}

.section-heading__index {
  color: var(--accent);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
  font-style: normal;
  letter-spacing: 0;
}

.section-heading__line {
  width: 22px;
  height: 1px;
  background: var(--line-strong);
}

.section-heading__kicker {
  font-family: var(--font-mono);
  font-size: 11px;
  font-style: normal;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.section-heading__row {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
}

.section-heading__title :deep(h2) {
  max-width: 760px;
  font-size: clamp(26px, 3.2vw, 40px);
  font-weight: 600;
  line-height: 1.25;
  letter-spacing: -0.01em;
}

.section-heading__title :deep(em) {
  color: var(--accent);
  font-family: inherit;
  font-size: inherit;
  font-style: normal;
  font-weight: 600;
  letter-spacing: inherit;
}

.section-heading__aside {
  flex: 0 0 auto;
  padding-bottom: 2px;
}

@media (max-width: 720px) {
  .section-heading__row {
    align-items: flex-start;
    flex-direction: column;
    gap: 20px;
  }

  .section-heading__aside {
    padding-bottom: 0;
  }
}
</style>
