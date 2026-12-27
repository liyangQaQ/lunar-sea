<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { getApiErrorMessage } from '@/api/http'
import {
  getReadingBook,
  getReadingProgress,
  ReadingBookNotFoundError,
} from '@/api/reading'
import BookCover from '@/components/BookCover.vue'
import ReaderIcon from '@/components/ReaderIcon.vue'
import {
  formatCharacterCount,
  formatProgressPercent,
  formatReadingMinutes,
  languageLabel,
  readingCategoryMeta,
  READING_FORMAT_LABELS,
} from '@/config/reading'
import { useAuthStore } from '@/stores/auth'
import type { ReadingBookDetail, ReadingProgress } from '@/types/reading'
import {
  formatRelativeTime,
  getLocalReadingProgress,
  getResumeTarget,
  readingProgressLabel,
} from '@/utils/reading'

const route = useRoute()
const auth = useAuthStore()

const book = ref<ReadingBookDetail | null>(null)
const progress = ref<ReadingProgress | null>(null)
const loading = ref(true)
const notFound = ref(false)
const error = ref('')
const chapterQuery = ref('')
const chapterLimit = ref(60)

let requestId = 0

const meta = computed(() => (book.value ? readingCategoryMeta(book.value.category) : null))
const formatLabel = computed(() => {
  if (!book.value) return ''
  return READING_FORMAT_LABELS[book.value.sourceFormat] ?? book.value.sourceFormat.toUpperCase()
})

const resumeTarget = computed(() => {
  if (!book.value) return null
  const target = getResumeTarget({ chapterCount: book.value.chapterCount }, progress.value)
  return {
    name: 'reader',
    params: { slug: book.value.slug, chapter: String(target.chapterNumber) },
  }
})

const primaryLabel = computed(() => {
  if (!progress.value) return '开始阅读'
  if (progress.value.progressPercent >= 99.5) return '再读一遍'
  return '继续阅读'
})

const primaryCaption = computed(() => {
  if (!book.value) return ''
  if (!progress.value) {
    return `从第 1 章开始 · ${formatReadingMinutes(book.value.readingMinutes)}`
  }
  if (progress.value.progressPercent >= 99.5) {
    return '已读完 · 回到第一页重读'
  }
  return `第 ${progress.value.chapterNumber} 章 · 已读 ${formatProgressPercent(progress.value.progressPercent)}%`
})

const filteredChapters = computed(() => {
  if (!book.value) return []
  const tokens = chapterQuery.value.trim().toLowerCase().split(/\s+/).filter(Boolean)
  if (!tokens.length) return book.value.chapters
  return book.value.chapters.filter((chapter) => {
    const haystack = `${chapter.chapterNumber} ${chapter.title}`.toLowerCase()
    return tokens.every((token) => haystack.includes(token))
  })
})

const visibleChapters = computed(() => filteredChapters.value.slice(0, chapterLimit.value))
const remainingChapters = computed(() =>
  Math.max(0, filteredChapters.value.length - visibleChapters.value.length),
)

function chapterRoute(chapterNumber: number) {
  return {
    name: 'reader',
    params: { slug: book.value?.slug, chapter: String(chapterNumber) },
  }
}

function isChapterRead(chapterNumber: number): boolean {
  if (!progress.value) return false
  if (progress.value.progressPercent >= 99.5) return true
  if (chapterNumber < progress.value.chapterNumber) return true
  return (
    chapterNumber === progress.value.chapterNumber &&
    progress.value.chapterProgress >= 0.985
  )
}

function chapterLength(count: number): string {
  if (count >= 10000) return `${(count / 10000).toFixed(1)} 万字`
  return `${count.toLocaleString('zh-CN')} 字`
}

function loadMoreChapters(): void {
  chapterLimit.value += 120
}

async function readProgress(slug: string): Promise<ReadingProgress | null> {
  let serverProgress: ReadingProgress | null = null
  if (auth.mode === 'api') {
    try {
      serverProgress = await getReadingProgress(slug)
    } catch (progressError) {
      console.warn('Failed to load book progress', progressError)
    }
  }
  return serverProgress ?? getLocalReadingProgress(slug)
}

async function load(slug: string): Promise<void> {
  const id = ++requestId
  loading.value = true
  notFound.value = false
  error.value = ''
  book.value = null
  progress.value = null
  chapterQuery.value = ''
  chapterLimit.value = 60
  try {
    const [bookData, progressData] = await Promise.all([
      getReadingBook(slug),
      readProgress(slug),
    ])
    if (id !== requestId) return
    book.value = bookData
    progress.value = progressData
    document.title = `${bookData.title} · 阅海 · 月海 Lunar Sea`
  } catch (loadError) {
    if (id !== requestId) return
    if (loadError instanceof ReadingBookNotFoundError) {
      notFound.value = true
    } else {
      console.error('Failed to load book detail', loadError)
      error.value = getApiErrorMessage(loadError, '这本书暂时没有翻开，请稍后再试')
    }
  } finally {
    if (id === requestId) loading.value = false
  }
}

watch(
  () => route.params.slug,
  (slug) => {
    const value = Array.isArray(slug) ? slug[0] : slug
    if (!value) {
      loading.value = false
      notFound.value = true
      return
    }
    void load(value)
  },
  { immediate: true },
)

watch(chapterQuery, () => {
  chapterLimit.value = 60
})
</script>

<template>
  <div
    class="book-detail"
    :style="
      meta
        ? { '--cat-accent': meta.accent, '--cat-tint': meta.tint }
        : { '--cat-accent': '#98663d', '--cat-tint': '#f1e5d4' }
    "
  >
    <!-- Loading -->
    <template v-if="loading">
      <section class="book-hero book-hero--loading" aria-hidden="true">
        <div class="container book-hero__inner">
          <div class="skeleton book-detail__crumb-skeleton"></div>
          <div class="book-hero__grid">
            <div class="book-detail__cover-skeleton">
              <div class="skeleton book-detail__cover-block"></div>
            </div>
            <div class="book-detail__copy-skeleton">
              <div class="skeleton book-detail__line book-detail__line--xs"></div>
              <div class="skeleton book-detail__line book-detail__line--title"></div>
              <div class="skeleton book-detail__line book-detail__line--author"></div>
              <div class="book-detail__paragraph-skeleton">
                <div class="skeleton book-detail__line"></div>
                <div class="skeleton book-detail__line"></div>
                <div class="skeleton book-detail__line book-detail__line--medium"></div>
              </div>
              <div class="skeleton book-detail__cta-skeleton"></div>
            </div>
          </div>
        </div>
      </section>
      <div class="container book-detail__body-skeleton">
        <div class="skeleton book-detail__panel-skeleton"></div>
      </div>
      <span class="visually-hidden" role="status">正在打开书籍…</span>
    </template>

    <!-- Not found -->
    <div v-else-if="notFound" class="container book-state" role="alert">
      <span class="book-state__icon"><ReaderIcon name="book" :size="30" /></span>
      <p class="eyebrow">Lost page</p>
      <h1>这册书漂走了。</h1>
      <p>它可能不在当前书架里，或者链接已经改变。回阅海换一本，继续今晚的阅读。</p>
      <div class="book-state__actions">
        <RouterLink class="book-state__button book-state__button--solid" to="/books">
          回到阅海
          <ReaderIcon name="arrow-right" :size="16" />
        </RouterLink>
        <RouterLink class="book-state__button" to="/">回到首页</RouterLink>
      </div>
    </div>

    <!-- Error -->
    <div v-else-if="error" class="container book-state" role="alert">
      <span class="book-state__icon"><ReaderIcon name="book" :size="30" /></span>
      <p class="eyebrow">A closed book</p>
      <h1>书页暂时合上了。</h1>
      <p>{{ error }}</p>
      <div class="book-state__actions">
        <button
          class="book-state__button book-state__button--solid"
          type="button"
          @click="load(String(route.params.slug))"
        >
          重新打开
          <ReaderIcon name="arrow-right" :size="16" />
        </button>
        <RouterLink class="book-state__button" to="/books">回到阅海</RouterLink>
      </div>
    </div>

    <template v-else-if="book && meta">
      <!-- Dark editorial hero -->
      <section class="book-hero" aria-labelledby="book-title">
        <span class="book-hero__watermark" aria-hidden="true">{{ meta.monogram }}</span>
        <span class="book-hero__glow" aria-hidden="true"></span>
        <div class="container book-hero__inner">
          <nav class="book-breadcrumb" aria-label="面包屑导航">
            <RouterLink to="/books">阅海</RouterLink>
            <span aria-hidden="true">/</span>
            <RouterLink :to="{ path: '/books', query: { category: book.category } }">
              {{ book.categoryLabel }}
            </RouterLink>
            <span aria-hidden="true">/</span>
            <span aria-current="page">{{ book.title }}</span>
          </nav>

          <div class="book-hero__grid">
            <div class="book-hero__art">
              <span class="book-hero__art-rule" aria-hidden="true"></span>
              <div class="book-hero__cover-frame">
                <BookCover :book="book" eager sizes="(max-width: 720px) 58vw, 300px" />
              </div>
              <p class="book-hero__art-note">
                <span>月海藏书</span>
                <span lang="en">LUNAR SEA EDITION</span>
              </p>
            </div>

            <div class="book-hero__copy">
              <p class="book-hero__kicker">
                <span>{{ meta.englishLabel }}</span>
                <span class="book-hero__dot" aria-hidden="true"></span>
                <span>{{ meta.label }}</span>
                <span class="book-hero__dot" aria-hidden="true"></span>
                <span>{{ formatLabel }}</span>
              </p>

              <h1 id="book-title" class="book-hero__title">{{ book.title }}</h1>
              <p class="book-hero__author">
                <span>作者</span>
                {{ book.author }}
              </p>
              <p class="book-hero__lede">{{ book.description }}</p>

              <div class="book-hero__actions">
                <RouterLink
                  v-if="resumeTarget"
                  class="book-cta"
                  :to="resumeTarget"
                >
                  <span class="book-cta__icon" aria-hidden="true">
                    <ReaderIcon name="book" :size="22" />
                  </span>
                  <span class="book-cta__copy">
                    <strong>{{ primaryLabel }}</strong>
                    <small>{{ primaryCaption }}</small>
                  </span>
                  <span class="book-cta__arrow" aria-hidden="true">
                    <ReaderIcon name="arrow-right" :size="17" />
                  </span>
                </RouterLink>
                <a class="book-hero__toc-link" href="#chapters">
                  先看看目录
                  <span aria-hidden="true">↓</span>
                </a>
              </div>

              <div v-if="progress" class="book-hero__resume">
                <div
                  class="book-hero__resume-track"
                  role="progressbar"
                  aria-label="阅读进度"
                  aria-valuemin="0"
                  aria-valuemax="100"
                  :aria-valuenow="Math.round(progress.progressPercent)"
                >
                  <span :style="{ width: `${Math.max(1, Math.min(100, progress.progressPercent))}%` }"></span>
                </div>
                <p>
                  <span>{{ readingProgressLabel(progress) }}</span>
                  <span>已读 {{ formatProgressPercent(progress.progressPercent) }}% · {{ formatRelativeTime(progress.updatedAt) }}</span>
                </p>
              </div>

              <dl class="book-hero__stats">
                <div>
                  <dt>章节</dt>
                  <dd>{{ book.chapterCount }}<small>章</small></dd>
                </div>
                <div>
                  <dt>篇幅</dt>
                  <dd>{{ formatCharacterCount(book.characterCount) }}</dd>
                </div>
                <div>
                  <dt>预计阅读</dt>
                  <dd>{{ formatReadingMinutes(book.readingMinutes) }}</dd>
                </div>
              </dl>
            </div>
          </div>
        </div>
      </section>

      <div class="container book-body">
        <div class="book-body__grid">
          <aside class="book-aside">
            <section class="book-aside__section">
              <p class="book-aside__eyebrow" lang="en">ABOUT THIS BOOK</p>
              <h2>关于这本书</h2>
              <p class="book-aside__description">{{ book.description }}</p>
            </section>

            <section class="book-aside__section book-aside__section--facts">
              <p class="book-aside__eyebrow" lang="en">EDITION NOTES</p>
              <h2>版本信息</h2>
              <dl class="book-facts">
                <div>
                  <dt>门类</dt>
                  <dd>{{ book.categoryLabel }}</dd>
                </div>
                <div>
                  <dt>来源</dt>
                  <dd>{{ formatLabel }} 电子书</dd>
                </div>
                <div>
                  <dt>语言</dt>
                  <dd>{{ languageLabel(book.language) }}</dd>
                </div>
                <div v-if="book.publisher">
                  <dt>出版</dt>
                  <dd>{{ book.publisher }}</dd>
                </div>
                <div v-if="book.publishedYear">
                  <dt>年份</dt>
                  <dd>{{ book.publishedYear }}</dd>
                </div>
                <div>
                  <dt>状态</dt>
                  <dd>{{ progress?.progressPercent && progress.progressPercent >= 99.5 ? '已读完' : progress ? '在读' : '未开始' }}</dd>
                </div>
              </dl>
            </section>

            <p class="book-aside__quote">
              <span aria-hidden="true">“</span>
              书页翻动的声音，<br />是夜晚最轻的潮声。
            </p>
          </aside>

          <section id="chapters" class="chapter-panel" aria-labelledby="chapters-title">
            <header class="chapter-panel__head">
              <div>
                <p class="book-aside__eyebrow" lang="en">CONTENTS</p>
                <h2 id="chapters-title">
                  目录
                  <span>{{ book.chapterCount }} 章</span>
                </h2>
              </div>
              <label class="chapter-search">
                <ReaderIcon name="search" :size="16" />
                <span class="visually-hidden">搜索章节</span>
                <input
                  v-model="chapterQuery"
                  type="search"
                  autocomplete="off"
                  placeholder="搜索章节"
                />
                <button
                  v-if="chapterQuery"
                  type="button"
                  aria-label="清除章节搜索"
                  @click="chapterQuery = ''"
                >
                  <ReaderIcon name="close" :size="13" />
                </button>
              </label>
            </header>

            <div v-if="visibleChapters.length" class="chapter-list">
              <RouterLink
                v-for="chapter in visibleChapters"
                :key="chapter.chapterNumber"
                class="chapter-row"
                :class="{
                  'is-current': progress?.chapterNumber === chapter.chapterNumber,
                  'is-read': isChapterRead(chapter.chapterNumber),
                }"
                :to="chapterRoute(chapter.chapterNumber)"
              >
                <span class="chapter-row__no">{{ String(chapter.chapterNumber).padStart(2, '0') }}</span>
                <span class="chapter-row__title">{{ chapter.title }}</span>
                <span
                  v-if="progress?.chapterNumber === chapter.chapterNumber"
                  class="chapter-row__badge"
                >
                  上次读到
                </span>
                <span class="chapter-row__meta">{{ chapterLength(chapter.characterCount) }}</span>
                <ReaderIcon class="chapter-row__arrow" name="arrow-right" :size="14" />
              </RouterLink>
            </div>

            <div v-else class="chapter-empty">
              <p>没有找到匹配的章节。</p>
              <button type="button" @click="chapterQuery = ''">清除搜索</button>
            </div>

            <div v-if="remainingChapters > 0" class="chapter-more">
              <button type="button" @click="loadMoreChapters">
                再展开 {{ Math.min(120, remainingChapters) }} 章
                <ReaderIcon name="chevron-down" :size="14" />
              </button>
              <span>已显示 {{ visibleChapters.length }} / {{ filteredChapters.length }}</span>
            </div>
            <p v-else-if="filteredChapters.length" class="chapter-endnote">
              — 共 {{ filteredChapters.length }} 章，已经到底了 —
            </p>
          </section>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.book-detail {
  --page-bg: #f4eee4;
  --page-paper: #fbf7ee;
  --page-ink: #1c2d27;
  --page-soft: #526159;
  --page-muted: #867d6e;
  --page-rust: #a85c3e;
  --page-line: rgba(31, 52, 44, 0.14);
  --hero-text: #f4ead7;
  --hero-muted: rgba(244, 234, 215, 0.58);
  min-height: 70vh;
  color: var(--page-ink);
  background: var(--page-bg);
}

.book-detail :deep(.skeleton) {
  background: rgba(255, 255, 255, 0.11);
}

.book-hero {
  position: relative;
  overflow: hidden;
  padding-top: 28px;
  padding-bottom: clamp(58px, 6.8vw, 96px);
  color: var(--hero-text);
  background:
    radial-gradient(76% 88% at 89% 6%, color-mix(in srgb, var(--cat-accent) 76%, transparent) 0%, transparent 61%),
    radial-gradient(70% 90% at 6% 95%, rgba(8, 22, 18, 0.45) 0%, transparent 64%),
    linear-gradient(135deg, #10261f 0%, #1c3b31 54%, #1b342b 100%);
}

.book-hero::after {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(231, 196, 139, 0.52), transparent);
  content: '';
}

.book-hero__watermark {
  position: absolute;
  top: -0.13em;
  right: -0.03em;
  color: rgba(245, 234, 213, 0.045);
  font-family: var(--font-reading-serif);
  font-size: clamp(360px, 44vw, 700px);
  font-weight: 700;
  line-height: 1;
  pointer-events: none;
  user-select: none;
}

.book-hero__glow {
  position: absolute;
  top: 22%;
  right: 20%;
  width: 240px;
  height: 240px;
  border: 1px solid rgba(235, 205, 156, 0.16);
  border-radius: 50%;
  box-shadow:
    0 0 0 38px rgba(235, 205, 156, 0.03),
    0 0 0 82px rgba(235, 205, 156, 0.025);
  pointer-events: none;
}

.book-hero__inner {
  position: relative;
  z-index: 1;
}

.book-breadcrumb {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  color: var(--hero-muted);
  font-size: 11px;
  letter-spacing: 0.04em;
  line-height: 1.6;
}

.book-breadcrumb a {
  transition: color 180ms var(--ease-soft);
}

.book-breadcrumb a:hover {
  color: #f8ecd7;
}

.book-breadcrumb span[aria-current='page'] {
  overflow: hidden;
  max-width: 46vw;
  color: rgba(244, 234, 215, 0.84);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.book-breadcrumb > span:not([aria-current]) {
  opacity: 0.35;
}

.book-hero__grid {
  display: grid;
  grid-template-columns: minmax(220px, 290px) minmax(0, 1fr);
  align-items: center;
  gap: clamp(36px, 6vw, 94px);
  margin-top: clamp(28px, 3.5vw, 44px);
}

.book-hero__art {
  position: relative;
  width: min(100%, 278px);
  margin-inline: auto;
  padding: 12px 14px 0;
}

.book-hero__art::before {
  position: absolute;
  top: 3px;
  right: 2px;
  bottom: 32px;
  left: 23px;
  border: 1px solid rgba(235, 204, 155, 0.42);
  border-radius: 4px;
  content: '';
  transform: rotate(3.8deg);
}

.book-hero__art-rule {
  position: absolute;
  top: 0;
  left: 8%;
  width: 1px;
  height: 42px;
  background: linear-gradient(180deg, rgba(224, 179, 108, 0), rgba(224, 179, 108, 0.7));
}

.book-hero__cover-frame {
  position: relative;
  z-index: 1;
  padding: 1px;
  border-radius: 6px;
  transform: rotate(-2.6deg);
  transition: transform 420ms var(--ease-out);
  filter: drop-shadow(0 26px 32px rgba(0, 0, 0, 0.35));
}

.book-hero__art:hover .book-hero__cover-frame {
  transform: rotate(0deg) translateY(-6px);
}

.book-hero__cover-frame :deep(.book-cover) {
  box-shadow: none;
}

.book-hero__art-note {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin: 22px 4px 0;
  color: rgba(244, 234, 215, 0.46);
  font-family: var(--font-mono);
  font-size: 8.5px;
  letter-spacing: 0.1em;
  line-height: 1.4;
  text-transform: uppercase;
}

.book-hero__copy {
  min-width: 0;
}

.book-hero__kicker {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 0;
  color: #dcb782;
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.15em;
  line-height: 1.5;
  text-transform: uppercase;
}

.book-hero__dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.65;
}

.book-hero__title {
  max-width: 17em;
  margin: clamp(12px, 1.8vw, 20px) 0 0;
  color: var(--hero-text);
  font-family: var(--font-reading-serif);
  font-size: clamp(34px, 4.4vw, 64px);
  font-weight: 600;
  line-height: 1.26;
  letter-spacing: 0.02em;
  text-wrap: balance;
  word-break: break-word;
}

.book-hero__author {
  margin: 13px 0 0;
  color: rgba(244, 234, 215, 0.82);
  font-family: var(--font-reading-serif);
  font-size: 15px;
  line-height: 1.7;
}

.book-hero__author span {
  margin-right: 8px;
  color: var(--hero-muted);
  font-family: var(--font-body);
  font-size: 10px;
  letter-spacing: 0.14em;
}

.book-hero__lede {
  display: -webkit-box;
  max-width: 44em;
  margin: clamp(14px, 1.8vw, 22px) 0 0;
  overflow: hidden;
  color: rgba(244, 234, 215, 0.72);
  font-family: var(--font-reading-serif);
  font-size: 14px;
  line-height: 2;
  letter-spacing: 0.025em;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 4;
}

.book-hero__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 18px;
  margin-top: clamp(24px, 3vw, 36px);
}

.book-cta {
  display: inline-flex;
  min-width: min(100%, 310px);
  align-items: center;
  gap: 13px;
  padding: 11px 14px 11px 12px;
  border: 1px solid rgba(255, 246, 232, 0.86);
  border-radius: 4px;
  color: #1d352c;
  background: #f2e6d0;
  box-shadow: 0 16px 28px -20px rgba(0, 0, 0, 0.65);
  transition:
    transform 240ms var(--ease-out),
    background-color 240ms var(--ease-soft),
    box-shadow 240ms var(--ease-out);
}

.book-cta:hover {
  background: #fbf0dc;
  box-shadow: 0 21px 32px -18px rgba(0, 0, 0, 0.68);
  transform: translateY(-3px);
}

.book-cta__icon {
  display: grid;
  flex: 0 0 auto;
  width: 40px;
  height: 40px;
  place-items: center;
  border: 1px solid rgba(34, 57, 47, 0.18);
  border-radius: 50%;
  color: var(--cat-accent);
  background: rgba(255, 255, 255, 0.36);
}

.book-cta__copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  text-align: left;
}

.book-cta__copy strong {
  font-family: var(--font-reading-serif);
  font-size: 17px;
  font-weight: 650;
  letter-spacing: 0.04em;
  line-height: 1.4;
}

.book-cta__copy small {
  overflow: hidden;
  color: #6e705c;
  font-size: 10px;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.book-cta__arrow {
  display: grid;
  flex: 0 0 auto;
  width: 30px;
  height: 30px;
  place-items: center;
  color: rgba(29, 53, 44, 0.56);
}

.book-hero__toc-link {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: rgba(244, 234, 215, 0.72);
  font-size: 12px;
  letter-spacing: 0.04em;
  transition: color 180ms var(--ease-soft);
}

.book-hero__toc-link:hover {
  color: #fff1d8;
}

.book-hero__toc-link span {
  font-size: 13px;
  animation: drift-down 2.8s ease-in-out infinite;
}

@keyframes drift-down {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(4px);
  }
}

.book-hero__resume {
  max-width: 420px;
  margin-top: 23px;
}

.book-hero__resume-track {
  height: 2px;
  overflow: hidden;
  border-radius: 2px;
  background: rgba(244, 234, 215, 0.2);
}

.book-hero__resume-track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: #dcb782;
}

.book-hero__resume p {
  display: flex;
  justify-content: space-between;
  gap: 14px;
  margin: 8px 0 0;
  color: rgba(244, 234, 215, 0.54);
  font-size: 10px;
  line-height: 1.6;
}

.book-hero__resume p span:first-child {
  overflow: hidden;
  color: rgba(244, 234, 215, 0.8);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.book-hero__stats {
  display: flex;
  flex-wrap: wrap;
  gap: clamp(22px, 4vw, 48px);
  max-width: 610px;
  margin: clamp(28px, 3.4vw, 40px) 0 0;
  padding-top: 18px;
  border-top: 1px solid rgba(244, 234, 215, 0.15);
}

.book-hero__stats dt {
  color: rgba(244, 234, 215, 0.48);
  font-size: 10px;
  letter-spacing: 0.13em;
}

.book-hero__stats dd {
  margin: 4px 0 0;
  color: #f4ead7;
  font-family: var(--font-reading-serif);
  font-size: clamp(20px, 2.2vw, 28px);
  font-weight: 500;
  line-height: 1.3;
}

.book-hero__stats small {
  margin-left: 4px;
  color: rgba(244, 234, 215, 0.52);
  font-family: var(--font-body);
  font-size: 10px;
  font-weight: 400;
}

/* ------------------------------ body ------------------------------ */

.book-body {
  padding-top: clamp(42px, 5vw, 70px);
  padding-bottom: clamp(64px, 8vw, 110px);
}

.book-body__grid {
  display: grid;
  grid-template-columns: minmax(0, 292px) minmax(0, 1fr);
  align-items: start;
  gap: clamp(30px, 5vw, 72px);
}

.book-aside {
  position: sticky;
  top: 90px;
}

.book-aside__section {
  padding-bottom: 26px;
  border-bottom: 1px solid var(--page-line);
}

.book-aside__section + .book-aside__section {
  padding-top: 26px;
}

.book-aside__eyebrow {
  margin: 0;
  color: var(--page-muted);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.16em;
  line-height: 1.4;
}

.book-aside h2 {
  margin: 8px 0 14px;
  color: var(--page-ink);
  font-family: var(--font-reading-serif);
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.book-aside__description {
  margin: 0;
  color: var(--page-soft);
  font-family: var(--font-reading-serif);
  font-size: 13.5px;
  line-height: 2.05;
  letter-spacing: 0.02em;
  white-space: pre-line;
  overflow-wrap: anywhere;
}

.book-facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px 16px;
  margin: 0;
}

.book-facts dt {
  color: var(--page-muted);
  font-size: 10px;
  letter-spacing: 0.08em;
  line-height: 1.5;
}

.book-facts dd {
  margin: 3px 0 0;
  color: var(--page-ink);
  font-size: 12px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}

.book-aside__quote {
  margin: 28px 0 0;
  color: #927e62;
  font-family: var(--font-reading-serif);
  font-size: 13px;
  line-height: 1.95;
  letter-spacing: 0.04em;
}

.book-aside__quote span {
  margin-right: 3px;
  color: var(--page-rust);
  font-family: Georgia, serif;
  font-size: 26px;
  line-height: 0;
  vertical-align: -3px;
}

.chapter-panel {
  min-width: 0;
  padding: clamp(20px, 3vw, 34px) clamp(16px, 3vw, 36px) 20px;
  border: 1px solid var(--page-line);
  border-radius: 4px;
  background: rgba(252, 248, 239, 0.67);
  box-shadow: 0 22px 44px -38px rgba(22, 48, 39, 0.42);
  scroll-margin-top: 84px;
}

.chapter-panel__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px 24px;
  padding-bottom: 20px;
  border-bottom: 1px solid var(--page-line);
}

.chapter-panel__head h2 {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin: 7px 0 0;
  color: var(--page-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(26px, 2.8vw, 34px);
  font-weight: 600;
  letter-spacing: 0.025em;
}

.chapter-panel__head h2 span {
  color: var(--page-muted);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 400;
  letter-spacing: 0.05em;
}

.chapter-search {
  display: flex;
  width: 190px;
  height: 36px;
  align-items: center;
  gap: 7px;
  border-bottom: 1px solid var(--page-line);
  color: var(--page-muted);
  transition: border-color 180ms var(--ease-soft);
}

.chapter-search:focus-within {
  border-color: var(--page-ink);
}

.chapter-search input {
  min-width: 0;
  flex: 1;
  border: 0;
  outline: 0;
  color: var(--page-ink);
  background: transparent;
  font-size: 12px;
}

.chapter-search input::placeholder {
  color: var(--page-muted);
}

.chapter-search input::-webkit-search-cancel-button {
  display: none;
}

.chapter-search button {
  display: grid;
  width: 22px;
  height: 22px;
  place-items: center;
  border-radius: 50%;
  color: var(--page-muted);
}

.chapter-search button:hover {
  color: var(--page-rust);
  background: rgba(168, 92, 62, 0.08);
}

.chapter-list {
  margin-top: 6px;
}

.chapter-row {
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr) auto auto 18px;
  align-items: center;
  gap: 11px;
  min-height: 52px;
  padding: 10px 6px 10px 2px;
  border-bottom: 1px solid rgba(31, 52, 44, 0.085);
  color: var(--page-ink);
  transition:
    padding-left 180ms var(--ease-out),
    background-color 180ms var(--ease-soft);
}

.chapter-row:hover {
  padding-left: 10px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--cat-tint) 72%, transparent), transparent 88%);
}

.chapter-row.is-current {
  padding-left: 10px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--cat-tint) 86%, transparent), transparent 92%);
}

.chapter-row__no {
  color: #9a907f;
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.02em;
}

.chapter-row.is-current .chapter-row__no,
.chapter-row.is-read .chapter-row__no {
  color: var(--cat-accent);
}

.chapter-row__title {
  overflow: hidden;
  color: inherit;
  font-family: var(--font-reading-serif);
  font-size: 15px;
  font-weight: 500;
  line-height: 1.55;
  letter-spacing: 0.02em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chapter-row__badge {
  padding: 3px 6px;
  border: 1px solid color-mix(in srgb, var(--cat-accent) 38%, transparent);
  border-radius: 2px;
  color: var(--cat-accent);
  background: color-mix(in srgb, var(--cat-tint) 55%, transparent);
  font-size: 9px;
  letter-spacing: 0.06em;
  line-height: 1.2;
  white-space: nowrap;
}

.chapter-row__meta {
  color: var(--page-muted);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.chapter-row__arrow {
  color: rgba(126, 116, 101, 0.42);
  opacity: 0;
  transform: translateX(-4px);
  transition:
    opacity 180ms var(--ease-out),
    transform 180ms var(--ease-out);
}

.chapter-row:hover .chapter-row__arrow,
.chapter-row.is-current .chapter-row__arrow,
.chapter-row:focus-visible .chapter-row__arrow {
  color: var(--cat-accent);
  opacity: 1;
  transform: translateX(0);
}

.chapter-more {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 24px 0 8px;
}

.chapter-more button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border: 1px solid var(--page-line);
  border-radius: 2px;
  color: var(--page-soft);
  font-size: 12px;
  transition:
    border-color 180ms var(--ease-soft),
    color 180ms var(--ease-soft),
    background-color 180ms var(--ease-soft);
}

.chapter-more button:hover {
  border-color: var(--cat-accent);
  color: var(--cat-accent);
  background: color-mix(in srgb, var(--cat-tint) 55%, transparent);
}

.chapter-more span {
  color: var(--page-muted);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.06em;
}

.chapter-endnote {
  margin: 22px 0 0;
  color: #9b9181;
  font-family: var(--font-reading-serif);
  font-size: 11px;
  letter-spacing: 0.08em;
  text-align: center;
}

.chapter-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 50px 16px;
  color: var(--page-soft);
  font-size: 13px;
  text-align: center;
}

.chapter-empty p {
  margin: 0 0 10px;
}

.chapter-empty button {
  border-bottom: 1px solid rgba(168, 92, 62, 0.42);
  color: var(--page-rust);
  font-size: 12px;
}

/* ------------------------------ states ------------------------------ */

.book-state {
  display: flex;
  min-height: 66vh;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding-top: 40px;
  padding-bottom: 60px;
  color: var(--page-soft);
  text-align: center;
}

.book-state__icon {
  display: grid;
  width: 76px;
  height: 76px;
  margin-bottom: 20px;
  place-items: center;
  border: 1px solid var(--page-line);
  border-radius: 50%;
  color: var(--page-rust);
}

.book-state .eyebrow {
  color: var(--page-muted);
  font-size: 10px;
  letter-spacing: 0.15em;
}

.book-state h1 {
  margin: 12px 0;
  color: var(--page-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(30px, 4vw, 48px);
  font-weight: 600;
}

.book-state p:not(.eyebrow) {
  max-width: 32em;
  margin: 0 0 24px;
  font-size: 13px;
  line-height: 1.9;
}

.book-state__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
}

.book-state__button {
  display: inline-flex;
  height: 44px;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 0 18px;
  border: 1px solid var(--page-line);
  border-radius: 3px;
  color: var(--page-ink);
  font-size: 12px;
  font-weight: 600;
}

.book-state__button:hover {
  border-color: var(--page-ink);
}

.book-state__button--solid {
  border-color: #1d3c33;
  color: #fff5e4;
  background: #1d3c33;
}

.book-state__button--solid:hover {
  border-color: #2a5043;
  background: #285043;
}

/* ------------------------------ skeleton ------------------------------ */

.book-hero--loading {
  min-height: 522px;
}

.book-detail__crumb-skeleton {
  width: 180px;
  height: 14px;
}

.book-detail__cover-skeleton {
  width: min(100%, 270px);
  margin-inline: auto;
}

.book-detail__cover-block {
  width: 100%;
  aspect-ratio: 2 / 3;
  border-radius: 4px;
  transform: rotate(-2.6deg);
}

.book-detail__copy-skeleton {
  max-width: 650px;
}

.book-detail__line {
  width: 100%;
  height: 15px;
  margin-bottom: 11px;
}

.book-detail__line--xs {
  width: 130px;
  height: 10px;
  margin-bottom: 24px;
}

.book-detail__line--title {
  width: 72%;
  height: 52px;
  margin-bottom: 20px;
}

.book-detail__line--author {
  width: 180px;
  height: 16px;
  margin-bottom: 26px;
}

.book-detail__line--medium {
  width: 64%;
}

.book-detail__paragraph-skeleton {
  max-width: 540px;
  margin-bottom: 26px;
}

.book-detail__cta-skeleton {
  width: 260px;
  height: 62px;
  border-radius: 4px;
}

.book-detail__body-skeleton {
  padding-top: 48px;
  padding-bottom: 80px;
}

.book-detail__panel-skeleton {
  height: 420px;
  border-radius: 4px;
  opacity: 0.55;
}

.book-detail__panel-skeleton::after {
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.45), transparent);
}

/* ------------------------------ responsive ------------------------------ */

@media (max-width: 980px) {
  .book-hero__grid {
    grid-template-columns: minmax(190px, 235px) minmax(0, 1fr);
    gap: 36px;
  }

  .book-body__grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 34px;
  }

  .book-aside {
    position: static;
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    gap: 26px 42px;
  }

  .book-aside__section {
    padding-bottom: 0;
    border-bottom: 0;
  }

  .book-aside__section + .book-aside__section {
    padding-top: 0;
  }

  .book-aside__quote {
    display: none;
  }
}

@media (max-width: 760px) {
  .book-hero {
    padding-top: 22px;
    padding-bottom: 48px;
  }

  .book-hero__grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 30px;
    margin-top: 24px;
  }

  .book-hero__art {
    width: min(100%, 218px);
    margin-left: max(8px, 6vw);
    margin-right: auto;
  }

  .book-hero__art-note {
    margin-top: 18px;
  }

  .book-hero__title {
    font-size: clamp(32px, 8.8vw, 52px);
  }

  .book-hero__lede {
    font-size: 13px;
    line-height: 1.9;
    -webkit-line-clamp: 5;
  }

  .book-hero__stats {
    gap: 22px;
    margin-top: 28px;
  }

  .book-hero__stats dd {
    font-size: 21px;
  }

  .book-body {
    padding-top: 32px;
  }

  .book-aside {
    display: block;
  }

  .book-aside__section {
    padding-bottom: 24px;
    border-bottom: 1px solid var(--page-line);
  }

  .book-aside__section + .book-aside__section {
    padding-top: 24px;
  }

  .book-aside__section--facts {
    padding-bottom: 4px;
    border-bottom: 0;
  }

  .chapter-panel {
    padding: 20px 14px 14px;
  }

  .chapter-panel__head {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
    padding-bottom: 16px;
  }

  .chapter-search {
    width: 100%;
  }

  .chapter-row {
    grid-template-columns: 28px minmax(0, 1fr) auto 16px;
    gap: 8px;
    min-height: 50px;
    padding: 10px 2px;
  }

  .chapter-row:hover,
  .chapter-row.is-current {
    padding-left: 6px;
  }

  .chapter-row__title {
    font-size: 14px;
  }

  .chapter-row__meta {
    display: none;
  }

  .chapter-row__badge {
    font-size: 8px;
    padding: 3px 5px;
  }

  .book-hero__art-note {
    font-size: 8px;
  }
}

@media (max-width: 520px) {
  .book-hero__glow,
  .book-hero__watermark {
    opacity: 0.7;
  }

  .book-hero__kicker {
    font-size: 9px;
    gap: 6px;
  }

  .book-cta {
    width: 100%;
    min-width: 0;
  }

  .book-hero__toc-link {
    padding-left: 4px;
  }

  .book-hero__resume p {
    align-items: flex-start;
    flex-direction: column;
    gap: 2px;
  }

  .book-hero__stats {
    justify-content: space-between;
    gap: 10px;
  }

  .book-hero__stats dd {
    font-size: 18px;
  }

  .book-hero__stats dt {
    font-size: 9px;
  }

  .book-facts {
    gap: 13px 12px;
  }
}
</style>
