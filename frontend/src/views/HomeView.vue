<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'

import { getHome } from '@/api/content'
import { getGalleryCategories } from '@/api/gallery'
import { getReadingCatalog } from '@/api/reading'
import lunarSeaTearsArt from '@/assets/lunar-sea-tears.svg?raw'
import AppIcon from '@/components/AppIcon.vue'
import CategoryGlyph from '@/components/CategoryGlyph.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import { CATEGORIES, CHANNEL_ORDER, isChannelType } from '@/config/catalog'
import { useAuthStore } from '@/stores/auth'
import type { HomePayload, WorkType } from '@/types/content'

const authStore = useAuthStore()

const home = ref<HomePayload | null>(null)
const loading = ref(true)
const error = ref(false)
const readingTotal = ref<number | null>(null)
const galleryTotal = ref<number | null>(null)

const categoryRows = computed(() => {
  const favoriteTypes = authStore.user?.preferences.favoriteTypes ?? []
  const rank = (type: WorkType) => {
    const favoriteIndex = favoriteTypes.indexOf(type)
    return favoriteIndex >= 0
      ? favoriteIndex
      : favoriteTypes.length + CHANNEL_ORDER.indexOf(type)
  }

  return [...CHANNEL_ORDER].sort((a, b) => rank(a) - rank(b)).map((type) => {
    const config = CATEGORIES[type]
    const stats = home.value?.categories.find((item) => item.type === type)
    return {
      ...config,
      total: stats?.total ?? 0,
    }
  })
})

const channels = computed(() => [
  ...categoryRows.value.map((category) => ({
    ...category,
    total: category.total as number | null,
    unit: '部',
    to: { path: '/browse', query: { type: category.type } },
  })),
  {
    type: 'reading',
    label: '阅海',
    englishLabel: 'READING',
    description: '把夜晚翻到下一页，在字里行间慢慢靠岸。',
    color: '#a56400',
    tint: 'rgba(165, 100, 0, 0.10)',
    glyph: 'book' as const,
    total: readingTotal.value,
    unit: '本',
    to: '/books',
  },
  {
    type: 'gallery',
    label: '图库',
    englishLabel: 'GALLERY',
    description: '给眼睛一片海，从一扇窗走进另一扇。',
    color: '#8a4fa3',
    tint: 'rgba(138, 79, 163, 0.10)',
    glyph: 'frame' as const,
    total: galleryTotal.value,
    unit: '幅',
    to: '/gallery',
  },
])

const totalWorks = computed(() =>
  (home.value?.categories ?? [])
    .filter((category) => isChannelType(category.type))
    .reduce((total, category) => total + category.total, 0),
)

async function load(): Promise<void> {
  loading.value = true
  error.value = false
  const [homeResult, readingResult, galleryResult] = await Promise.allSettled([
    getHome(6),
    getReadingCatalog(),
    getGalleryCategories(),
  ])
  if (homeResult.status === 'fulfilled') {
    home.value = homeResult.value
  } else {
    console.error('Failed to load home content', homeResult.reason)
    error.value = true
  }
  if (readingResult.status === 'fulfilled') {
    readingTotal.value = readingResult.value.total
  }
  if (galleryResult.status === 'fulfilled') {
    galleryTotal.value = galleryResult.value.reduce((total, category) => total + category.total, 0)
  }
  loading.value = false
}

onMounted(load)
</script>

<template>
  <div class="home">
    <!-- ============================== HERO ============================== -->
    <section class="hero" aria-labelledby="hero-title">
      <div class="hero__inner container">
        <div class="hero__copy">
          <p class="hero__issue">
            <span class="hero__issue-no">VOL. 01</span>
            <span class="hero__issue-rule" aria-hidden="true"></span>
            <span>月海之泪 · 夜间馆藏</span>
          </p>

          <h1 id="hero-title" class="hero__title">
            <span class="hero__line"><span>在月海的潮汐里，</span></span>
            <span class="hero__line hero__line--second"
              ><span>打捞<span class="hero__accent">另一种人生。</span></span></span
            >
          </h1>

          <p class="hero__lede">
            <span class="hero__lede-keep">收录电影、番剧与剧集，</span><span class="hero__lede-keep">也留一隅给阅读和影像。</span><br />
            <span class="hero__lede-keep">潮起潮落间，挑一部陪你度过今晚。</span>
          </p>

          <div class="hero__actions">
            <RouterLink class="btn btn--primary" to="/search">
              开始探索
              <AppIcon name="arrow-right" :size="16" />
            </RouterLink>
            <RouterLink class="btn btn--ghost" to="/books">去阅海书房</RouterLink>
          </div>

          <dl class="hero__meta">
            <div class="hero__meta-item">
              <dt>影视收录</dt>
              <dd>{{ totalWorks || '—' }}<small>部</small></dd>
            </div>
            <div class="hero__meta-item">
              <dt>阅海藏书</dt>
              <dd>{{ readingTotal ?? '—' }}<small>本</small></dd>
            </div>
            <div class="hero__meta-item">
              <dt>图库影像</dt>
              <dd>{{ galleryTotal ?? '—' }}<small>幅</small></dd>
            </div>
          </dl>
        </div>

        <div class="hero__visual hero__theme">
          <div class="hero__theme-art" v-html="lunarSeaTearsArt"></div>
        </div>
      </div>
    </section>

    <!-- ============================== CONTENT ============================== -->
    <template v-if="home && !loading && !error">
      <!-- channels -->
      <section class="channels container" aria-labelledby="channels-title">
        <SectionHeading index="01" kicker="Channels / 五种频道">
          <template #title>
            <h2 id="channels-title">
              五个频道，<br />
              <span class="accent">同一种沉迷。</span>
            </h2>
          </template>
        </SectionHeading>

        <div class="channel-list">
          <RouterLink
            v-for="(channel, index) in channels"
            :key="channel.type"
            v-reveal="index * 60"
            class="channel"
            :style="{ '--tone': channel.color, '--tint': channel.tint }"
            :to="channel.to"
          >
            <span class="channel__wash" aria-hidden="true"></span>
            <span class="channel__no">{{ String(index + 1).padStart(2, '0') }}</span>
            <span class="channel__identity">
              <span class="channel__en">{{ channel.englishLabel }}</span>
              <span class="channel__name">{{ channel.label }}</span>
            </span>
            <span class="channel__desc">{{ channel.description }}</span>
            <span class="channel__glyph" aria-hidden="true">
              <CategoryGlyph :glyph="channel.glyph" :size="92" />
            </span>
            <span class="channel__count">
              {{ channel.total ?? '—' }} {{ channel.unit }}
              <AppIcon name="arrow-up-right" :size="17" />
            </span>
          </RouterLink>
        </div>
      </section>
    </template>

    <!-- ============================== LOADING ============================== -->
    <div
      v-else-if="loading"
      class="home-loading container"
      role="status"
      aria-live="polite"
    >
      <span class="home-loading__orbit" aria-hidden="true"></span>
      <p>正在打捞今晚的故事…</p>
    </div>

    <!-- ============================== ERROR ============================== -->
    <div v-else class="home-error container" role="alert">
      <span class="eyebrow">Lost at sea</span>
      <h2>海面暂时起了雾。</h2>
      <p>内容没有成功靠岸，请稍后再试一次。</p>
      <button class="btn btn--primary" type="button" @click="load">
        重新打捞
        <AppIcon name="arrow-right" :size="16" />
      </button>
    </div>
  </div>
</template>

<style scoped>
.home {
  overflow: clip;
}

/* ============================== HERO ============================== */

.hero {
  position: relative;
  padding-block: clamp(42px, 6vw, 76px) clamp(46px, 6vw, 76px);
}

.hero__inner {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  align-items: center;
  gap: clamp(28px, 4vw, 64px);
}

.hero__copy {
  min-width: 0;
}

.hero__issue {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: clamp(18px, 2.4vw, 26px);
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 11px;
  font-style: normal;
  letter-spacing: 0.06em;
  line-height: 1;
  text-transform: uppercase;
}

.hero__issue-no {
  padding: 4px 8px;
  border: 1px solid var(--accent-tint);
  border-radius: 4px;
  color: var(--accent);
  background: var(--accent-soft);
  font-style: normal;
  font-weight: 500;
  letter-spacing: 0.04em;
}

.hero__issue-rule {
  width: 24px;
  height: 1px;
  background: var(--line-strong);
}

.hero__title {
  margin: 0;
  font-family: var(--font-reading-serif);
  font-size: clamp(34px, 4.1vw, 54px);
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1.26;
}

.hero__line {
  display: block;
}

.hero__line > span {
  display: inline-block;
}

.hero__accent {
  color: var(--accent);
}

.hero__lede {
  max-width: 460px;
  margin-top: clamp(18px, 2.2vw, 24px);
  color: var(--paper-soft);
  font-size: 15px;
  letter-spacing: 0;
  line-height: 1.85;
  text-wrap: pretty;
}

.hero__lede-keep {
  display: inline-block;
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: clamp(22px, 2.8vw, 30px);
}

.hero__meta {
  display: flex;
  flex-wrap: wrap;
  gap: clamp(20px, 2.4vw, 36px);
  max-width: 500px;
  margin: clamp(26px, 3vw, 36px) 0 0;
  padding-top: 16px;
  border-top: 1px solid var(--line);
}

.hero__meta-item {
  display: flex;
  flex-direction: column-reverse;
  gap: 5px;
}

.hero__meta-item dt {
  color: var(--paper-faint);
  font-family: var(--font-body);
  font-size: 11px;
  letter-spacing: 0.02em;
}

.hero__meta-item dd {
  margin: 0;
  color: var(--paper-bright);
  font-family: var(--font-mono);
  font-size: 24px;
  font-weight: 500;
  font-style: normal;
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.hero__meta-item dd small {
  margin-left: 3px;
  color: var(--paper-faint);
  font-family: var(--font-body);
  font-size: 11px;
  font-style: normal;
  letter-spacing: 0;
}

.hero__visual {
  position: relative;
  width: 100%;
  min-width: 0;
  overflow: hidden;
  border: 1px solid rgba(94, 150, 255, 0.24);
  border-radius: 20px;
  background: #040a1a;
  box-shadow:
    0 28px 70px rgba(7, 18, 46, 0.24),
    0 4px 14px rgba(16, 24, 40, 0.1);
  isolation: isolate;
}

.hero__visual::after {
  position: absolute;
  z-index: 3;
  inset: 0;
  border: 1px solid rgba(255, 255, 255, 0.09);
  border-radius: inherit;
  content: '';
  pointer-events: none;
}

.hero__theme-art {
  position: relative;
  z-index: 1;
  display: block;
}

.hero__theme-art :deep(svg) {
  display: block;
  width: 100%;
  height: auto;
}

/* ============================== CHANNELS ============================== */

.channels {
  padding-block: var(--section-gap);
}

.channels :deep(.section-heading__title .accent) {
  color: var(--accent-bright);
}

.channel-list {
  border-top: 1px solid var(--line);
}

.channel {
  position: relative;
  display: grid;
  grid-template-columns: 44px minmax(160px, 200px) minmax(0, 1fr) 84px 104px;
  align-items: center;
  gap: clamp(14px, 2vw, 28px);
  padding: 18px 14px;
  overflow: hidden;
  border-bottom: 1px solid var(--line);
  transition: color var(--duration-fast) var(--ease-soft);
}

.channel > :not(.channel__wash) {
  position: relative;
  z-index: 1;
}

.channel__wash {
  position: absolute;
  inset: 0;
  background: var(--tint);
  opacity: 0;
  pointer-events: none;
  transition: opacity var(--duration-fast) var(--ease-soft);
}

.channel:hover .channel__wash {
  opacity: 1;
}

.channel__no {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 12px;
  font-style: normal;
  line-height: 1;
  transition: color var(--duration-fast) var(--ease-soft);
}

.channel:hover .channel__no {
  color: var(--tone);
}

.channel__identity {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.channel__en {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  font-style: normal;
  letter-spacing: 0.06em;
  line-height: 1;
  text-transform: uppercase;
}

.channel__name {
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: clamp(24px, 2.5vw, 32px);
  font-weight: 600;
  letter-spacing: 0;
  line-height: 1.2;
  transition: color var(--duration-fast) var(--ease-soft);
}

.channel:hover .channel__name {
  color: var(--tone);
}

.channel__desc {
  max-width: 350px;
  padding-left: clamp(12px, 1.4vw, 20px);
  border-left: 1px solid var(--line);
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.7;
}

.channel__glyph {
  justify-self: center;
  color: var(--tone);
  opacity: 0.85;
  transition:
    opacity var(--duration-fast) var(--ease-soft),
    transform var(--duration-fast) var(--ease-out);
}

.channel:hover .channel__glyph {
  opacity: 1;
  transform: scale(1.03);
}

.channel__count {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  color: var(--paper-muted);
  font-family: var(--font-mono);
  font-size: 12px;
  letter-spacing: 0;
  white-space: nowrap;
  transition: color var(--duration-fast) var(--ease-soft);
}

.channel:hover .channel__count {
  color: var(--tone);
}

.channel__count :deep(svg) {
  transition: transform 400ms var(--ease-out);
}

.channel:hover .channel__count :deep(svg) {
  transform: translate(3px, -3px);
}

/* ============================== LOADING / ERROR ============================== */

.home-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  min-height: 340px;
  padding-block: 40px 100px;
  color: var(--paper-muted);
  font-size: 13px;
  letter-spacing: 0;
}

.home-loading__orbit {
  width: 36px;
  height: 36px;
  border: 1px solid var(--line);
  border-top-color: var(--accent-bright);
  border-radius: 50%;
  animation: orbit-spin 1.1s linear infinite;
}

@keyframes orbit-spin {
  to {
    transform: rotate(360deg);
  }
}

.home-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 420px;
  padding-block: 60px 100px;
  text-align: center;
}

.home-error h2 {
  margin-top: 16px;
  font-size: clamp(32px, 4vw, 52px);
}

.home-error p {
  margin-top: 14px;
  margin-bottom: 28px;
  color: var(--paper-soft);
  font-size: 14px;
}

/* ============================== RESPONSIVE ============================== */

@media (max-width: 1180px) {
  .channel {
    grid-template-columns: 40px minmax(150px, 180px) minmax(0, 1fr) 72px 96px;
  }

  .channel__glyph {
    transform: scale(0.9);
  }

  .channel:hover .channel__glyph {
    transform: scale(0.94);
  }
}

@media (max-width: 1080px) {
  .hero__inner {
    grid-template-columns: minmax(0, 1fr);
    gap: clamp(44px, 7vw, 66px);
  }

  .hero__visual {
    width: min(100%, 620px);
    margin-inline: auto;
  }

  .hero__title {
    font-size: clamp(32px, 6.4vw, 46px);
  }
}

@media (max-width: 940px) {
  .channel {
    grid-template-columns: 44px minmax(0, 1fr) 108px;
    gap: 18px;
    padding-block: 22px;
  }

  .channel__desc,
  .channel__glyph {
    display: none;
  }
}

@media (max-width: 760px) {
  .hero {
    padding-top: 30px;
  }

  .hero__meta {
    gap: 22px 30px;
  }

  .hero__meta-item dd {
    font-size: 22px;
  }
}

@media (max-width: 560px) {
  .hero__issue {
    gap: 10px;
    font-size: 10px;
    letter-spacing: 0.08em;
  }

  .hero__issue-rule {
    width: 22px;
  }

  .channel {
    grid-template-columns: 28px minmax(0, 1fr) auto;
    gap: 10px;
    padding: 15px 4px;
  }

  .channel__name {
    font-size: 24px;
  }

  .channel__en {
    font-size: 10px;
  }

  .channel__count {
    font-size: 12px;
  }
}

@media (max-width: 400px) {
  .hero__title {
    font-size: clamp(30px, 9.2vw, 36px);
  }

  .hero__actions {
    gap: 10px;
  }

  .hero__actions .btn {
    padding-inline: 18px;
  }

  .hero__meta {
    gap: 20px 24px;
  }
}
</style>
