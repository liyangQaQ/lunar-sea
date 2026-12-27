<script setup lang="ts">
import { RouterLink } from 'vue-router'

import { CATEGORIES, CHANNEL_ORDER } from '@/config/catalog'
import { useAppStore } from '@/stores/app'
import AppIcon from './AppIcon.vue'
import BrandMark from './BrandMark.vue'

const appStore = useAppStore()
const categories = CHANNEL_ORDER.map((type) => CATEGORIES[type])

function backToTop(): void {
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  window.scrollTo({ top: 0, behavior: reduceMotion ? 'auto' : 'smooth' })
}
</script>

<template>
  <footer class="site-footer">
    <div class="site-footer__inner container">
      <div class="site-footer__main">
        <div class="footer-brand">
          <div class="footer-brand__mark">
            <BrandMark :size="44" />
            <span class="footer-brand__name">月海</span>
          </div>
          <p class="footer-brand__lead">
            电影、电视剧、番剧、阅海、图库，<br />
            五个频道在同一片月海里潮起潮落。
          </p>
          <p class="footer-brand__issue">VOL. 01 — 月海之泪 · 夜间馆藏 · 2026</p>
        </div>

        <div class="footer-links">
          <div class="footer-column">
            <h3 class="footer-column__title">频道</h3>
            <RouterLink
              v-for="category in categories"
              :key="category.type"
              class="footer-column__link"
              :to="{ path: '/browse', query: { type: category.type } }"
            >
              {{ category.label }}
              <span>{{ category.englishLabel }}</span>
            </RouterLink>
          </div>

          <div class="footer-column">
            <h3 class="footer-column__title">发现</h3>
            <RouterLink class="footer-column__link" to="/gallery">图片库</RouterLink>
            <RouterLink class="footer-column__link" to="/books">阅海书房</RouterLink>
            <RouterLink class="footer-column__link" :to="{ path: '/browse', query: { sort: 'rating' } }">评分榜</RouterLink>
            <RouterLink class="footer-column__link" to="/search">搜索故事</RouterLink>
          </div>
        </div>
      </div>

      <div class="site-footer__bottom">
        <p class="site-footer__copy">© 2026 月海 Lunar Sea</p>

        <p v-if="appStore.demoMode" class="site-footer__demo">
          <span aria-hidden="true"></span>
          当前为本地演示数据，后端 API 尚未连接
        </p>
        <p v-else class="site-footer__motto">五种体验，同一片月海。</p>

        <button class="back-to-top" type="button" @click="backToTop">
          回到顶部
          <AppIcon name="arrow-up-right" :size="14" />
        </button>
      </div>
    </div>
  </footer>
</template>

<style scoped>
.site-footer {
  position: relative;
  z-index: 2;
  overflow: hidden;
  border-top: 1px solid var(--line);
  background: var(--surface);
  --brand-cutout: var(--surface);
}

.site-footer__inner {
  position: relative;
  z-index: 1;
  padding-top: clamp(40px, 5vw, 64px);
  padding-bottom: 24px;
}

.site-footer__main {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 40px;
  padding-bottom: clamp(36px, 5vw, 56px);
}

.footer-brand {
  max-width: 400px;
}

.footer-brand__mark {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}

.footer-brand__name {
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 600;
  letter-spacing: 0.06em;
  line-height: 1;
}

.footer-brand__lead {
  color: var(--paper-muted);
  font-family: var(--font-body);
  font-size: 14px;
  line-height: 1.75;
  letter-spacing: 0;
}

.footer-brand__issue {
  margin-top: 14px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  font-style: normal;
  letter-spacing: 0.04em;
}

.footer-links {
  display: flex;
  gap: clamp(32px, 5vw, 72px);
  padding-top: 4px;
}

.footer-column {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  min-width: 112px;
}

.footer-column__title {
  margin-bottom: 4px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 500;
  letter-spacing: 0.06em;
  line-height: 1.4;
  text-transform: uppercase;
}

.footer-column__link {
  display: inline-flex;
  align-items: baseline;
  gap: 8px;
  color: var(--paper-soft);
  font-size: 13px;
  letter-spacing: 0;
  transition: color var(--duration-fast) var(--ease-soft);
}

.footer-column__link span {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-style: normal;
  letter-spacing: 0.04em;
}

.footer-column__link:hover {
  color: var(--accent);
}

.site-footer__bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--line);
  color: var(--paper-faint);
  font-size: 11px;
  letter-spacing: 0;
}

.site-footer__copy {
  white-space: nowrap;
}

.site-footer__motto {
  font-family: var(--font-display);
  font-size: 12px;
  letter-spacing: 0.02em;
}

.site-footer__demo {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--warning);
}

.site-footer__demo span {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.back-to-top {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--paper-muted);
  font-size: 11px;
  letter-spacing: 0;
  white-space: nowrap;
  transition: color var(--duration-fast) var(--ease-soft);
}

.back-to-top :deep(svg) {
  transform: rotate(-45deg);
  transition: transform var(--duration-fast) var(--ease-out);
}

.back-to-top:hover {
  color: var(--accent);
}

.back-to-top:hover :deep(svg) {
  transform: rotate(-45deg) translate(2px, -2px);
}

@media (max-width: 860px) {
  .site-footer__main {
    flex-direction: column;
    gap: 42px;
  }

  .footer-links {
    gap: 56px;
    padding-top: 0;
  }
}

@media (max-width: 640px) {
  .site-footer__bottom {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
  }

  .site-footer__motto,
  .site-footer__demo {
    order: 3;
  }

  .back-to-top {
    position: absolute;
    right: var(--gutter);
    bottom: 28px;
  }

  .site-footer__inner {
    padding-bottom: 88px;
  }
}
</style>
