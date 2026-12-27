<script setup lang="ts">
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import { CATEGORIES, CHANNEL_ORDER } from '@/config/catalog'

const categories = CHANNEL_ORDER.map((type) => CATEGORIES[type])
</script>

<template>
  <section class="not-found">
    <div class="container not-found__inner">
      <p class="eyebrow">Lost at sea / 404</p>

      <h1>
        这一页，<br />
        <span>沉进了海里。</span>
      </h1>

      <p class="not-found__text">
        你要找的故事不在这里。也许它换了一个名字，或者还没有被写下。<br />
        不如回到岸边，重新挑一个开头。
      </p>

      <div class="not-found__actions">
        <RouterLink class="btn btn--primary" to="/">
          回到首页
          <AppIcon name="arrow-right" :size="16" />
        </RouterLink>
        <RouterLink class="btn btn--ghost" to="/books">
          去阅海书房
        </RouterLink>
      </div>

      <nav class="not-found__links" aria-label="浏览频道">
        <span class="not-found__links-label">或者从这里开始</span>
        <RouterLink
          v-for="category in categories"
          :key="category.type"
          class="not-found__link"
          :style="{ '--tone': category.color }"
          :to="{ path: '/browse', query: { type: category.type } }"
        >
          <span class="not-found__link-dot" aria-hidden="true"></span>
          {{ category.label }}
          <span class="not-found__link-en">{{ category.englishLabel }}</span>
        </RouterLink>
      </nav>
    </div>
  </section>
</template>

<style scoped>
.not-found {
  position: relative;
  display: flex;
  align-items: center;
  min-height: calc(100vh - var(--header-height));
  overflow: hidden;
  padding-block: clamp(56px, 8vw, 100px);
}

.not-found__inner .eyebrow {
  color: var(--accent);
}

.not-found h1 {
  max-width: 760px;
  margin-top: 16px;
  font-size: clamp(34px, 5vw, 64px);
  font-weight: 650;
  line-height: 1.16;
  letter-spacing: -0.015em;
}

.not-found h1 span {
  color: var(--accent);
}

.not-found__text {
  max-width: 540px;
  margin-top: clamp(18px, 2.4vw, 28px);
  color: var(--paper-muted);
  font-size: 14px;
  line-height: 1.85;
  text-wrap: pretty;
}

.not-found__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: clamp(24px, 3vw, 32px);
}

.not-found__links {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 20px;
  max-width: 720px;
  margin-top: clamp(40px, 6vw, 64px);
  padding-top: 16px;
  border-top: 1px solid var(--line);
}

.not-found__links-label {
  width: 100%;
  margin-bottom: 4px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.04em;
}

.not-found__link {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  color: var(--paper-soft);
  font-family: var(--font-display);
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0;
  transition: color var(--duration-fast) var(--ease-soft);
}

.not-found__link:hover {
  color: var(--tone);
}

.not-found__link-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--tone);
}

.not-found__link-en {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-style: normal;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

@media (max-width: 700px) {
  .not-found h1 {
    font-size: clamp(30px, 8vw, 42px);
  }
}
</style>
