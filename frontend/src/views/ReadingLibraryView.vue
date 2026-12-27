<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  getReadingCatalog,
  getReadingProgressList,
} from '@/api/reading'
import { getApiErrorMessage } from '@/api/http'
import BookCover from '@/components/BookCover.vue'
import ReaderIcon from '@/components/ReaderIcon.vue'
import ReadingBookCard from '@/components/ReadingBookCard.vue'
import {
  formatProgressPercent,
  READING_CATEGORIES,
  READING_CATEGORY_ORDER,
  readingCategoryMeta,
} from '@/config/reading'
import { useAuthStore } from '@/stores/auth'
import type {
  ReadingBook,
  ReadingCategory,
  ReadingProgress,
} from '@/types/reading'
import {
  formatRelativeTime,
  getLocalReadingProgressList,
  getResumeTarget,
} from '@/utils/reading'

type SortKey = 'curated' | 'title' | 'chapters'

const auth = useAuthStore()
const route = useRoute()

const books = ref<ReadingBook[]>([])
const stats = ref<ReadingCategory[]>([])
const progressList = ref<ReadingProgress[]>([])
const loading = ref(true)
const error = ref('')
const search = ref('')
const activeCategory = ref('all')
const sort = ref<SortKey>('curated')

const progressMap = computed(() => {
  const map = new Map<string, ReadingProgress>()
  for (const item of progressList.value) map.set(item.bookSlug, item)
  return map
})

const bookMap = computed(() => {
  const map = new Map<string, ReadingBook>()
  for (const book of books.value) map.set(book.slug, book)
  return map
})

const featured = computed(() => books.value.filter((book) => book.featured))
const hero = computed(() => featured.value[0] ?? books.value[0] ?? null)
const sideCovers = computed(() => featured.value.slice(1, 3))

const heroProgress = computed(() =>
  hero.value ? progressMap.value.get(hero.value.slug) ?? null : null,
)
const heroTarget = computed(() => {
  if (!hero.value) return null
  const target = getResumeTarget({ chapterCount: hero.value.chapterCount }, heroProgress.value)
  return {
    name: 'reader',
    params: { slug: hero.value.slug, chapter: String(target.chapterNumber) },
  }
})
const heroActionLabel = computed(() => {
  if (!heroProgress.value) return '翻开这本书'
  if (heroProgress.value.progressPercent >= 99.5) return '再读一遍'
  return '继续上次阅读'
})
const heroBlurb = computed(() => {
  if (!hero.value) return ''
  return readingCategoryMeta(hero.value.category).blurb
})

const mergedProgress = computed(() => [...progressMap.value.values()].sort(
  (left, right) => Date.parse(right.updatedAt) - Date.parse(left.updatedAt),
))
const startedCount = computed(() => mergedProgress.value.length)

const continueItems = computed(() =>
  mergedProgress.value
    .filter((item) => item.progressPercent < 99.5)
    .map((item) => {
      const book = bookMap.value.get(item.bookSlug)
      if (!book) return null
      const target = getResumeTarget({ chapterCount: book.chapterCount }, item)
      return {
        book,
        progress: item,
        route: {
          name: 'reader',
          params: { slug: book.slug, chapter: String(target.chapterNumber) },
        },
      }
    })
    .filter((item): item is NonNullable<typeof item> => Boolean(item))
    .slice(0, 3),
)

const categoryCounts = computed(() => {
  const map = new Map<string, number>()
  for (const category of stats.value) map.set(category.slug, category.count)
  return map
})
const categoryTotal = computed(() => stats.value.reduce((sum, item) => sum + item.count, 0) || books.value.length)

const filteredBooks = computed(() => {
  const query = search.value.trim().toLowerCase()
  const tokens = query ? query.split(/\s+/).filter(Boolean) : []
  let list = books.value.filter((book) => {
    if (activeCategory.value !== 'all' && book.category !== activeCategory.value) return false
    if (!tokens.length) return true
    const haystack = `${book.title} ${book.author} ${book.categoryLabel}`.toLowerCase()
    return tokens.every((token) => haystack.includes(token))
  })
  list = [...list]
  if (sort.value === 'title') {
    list.sort((left, right) => left.title.localeCompare(right.title, 'zh-CN'))
  } else if (sort.value === 'chapters') {
    list.sort((left, right) => right.chapterCount - left.chapterCount)
  }
  return list
})

const activeCategoryLabel = computed(() =>
  activeCategory.value === 'all'
    ? '全部'
    : readingCategoryMeta(activeCategory.value).label,
)
const hasFilters = computed(
  () => Boolean(search.value.trim()) || activeCategory.value !== 'all',
)

function categoryCount(slug: string): number {
  return categoryCounts.value.get(slug) ?? 0
}

function setCategory(slug: string): void {
  activeCategory.value = slug
}

function resetFilters(): void {
  search.value = ''
  activeCategory.value = 'all'
  sort.value = 'curated'
}

async function loadProgress(): Promise<ReadingProgress[]> {
  let serverProgress: ReadingProgress[] = []
  if (auth.mode === 'api') {
    try {
      serverProgress = await getReadingProgressList()
    } catch (progressError) {
      console.warn('Failed to load reading progress', progressError)
    }
  }
  // A guest reading session can predate signing in. Keep those positions for
  // books the server has never heard of, without overwriting server progress.
  const merged = new Map<string, ReadingProgress>()
  for (const item of serverProgress) merged.set(item.bookSlug, item)
  for (const item of getLocalReadingProgressList()) {
    if (!merged.has(item.bookSlug)) merged.set(item.bookSlug, item)
  }
  return [...merged.values()].sort(
    (left, right) => Date.parse(right.updatedAt) - Date.parse(left.updatedAt),
  )
}

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const [catalog, progress] = await Promise.all([getReadingCatalog(), loadProgress()])
    books.value = catalog.books
    stats.value = catalog.categories
    progressList.value = progress
    const requestedCategory = route.query.category
    if (
      typeof requestedCategory === 'string' &&
      readingCategoryMeta(requestedCategory).slug === requestedCategory &&
      catalog.categories.some((item) => item.slug === requestedCategory && item.count > 0)
    ) {
      activeCategory.value = requestedCategory
    }
  } catch (loadError) {
    console.error('Failed to load reading room', loadError)
    error.value = getApiErrorMessage(loadError, '阅海暂时没有靠岸，请稍后再试')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="reading-home">
    <!-- Hero -->
    <section class="reading-hero" aria-labelledby="reading-hero-title">
      <span class="reading-hero__watermark" aria-hidden="true">阅</span>
      <div class="reading-hero__wash" aria-hidden="true"></div>

      <div class="container reading-hero__inner">
        <div class="reading-hero__copy">
          <p class="reading-kicker">
            <span class="reading-kicker__rule" aria-hidden="true"></span>
            阅海 <span lang="en">THE READING ROOM</span>
            <span class="reading-kicker__sep" aria-hidden="true">/</span>
            VOL. 01
          </p>

          <h1 id="reading-hero-title" class="reading-hero__title">
            把夜晚，
            <br />
            <span>翻到下一页。</span>
          </h1>

          <p class="reading-hero__lede">
            电影散场以后，故事还有另一种继续的方式。<br />
            从本机书架里挑一本，把时间调慢一点。
          </p>

          <div class="reading-hero__actions">
            <a class="reading-button reading-button--solid" href="#reading-shelf">
              浏览全部藏书
              <ReaderIcon name="arrow-right" :size="16" />
            </a>
            <RouterLink
              v-if="hero && heroTarget"
              class="reading-button reading-button--ghost"
              :to="heroTarget"
            >
              {{ heroActionLabel }}
              <span class="reading-button__arrow" aria-hidden="true">↗</span>
            </RouterLink>
          </div>

          <dl class="reading-hero__stats">
            <div>
              <dt>本机藏书</dt>
              <dd>{{ books.length || '—' }}<small>册</small></dd>
            </div>
            <div>
              <dt>书目门类</dt>
              <dd>{{ stats.filter((item) => item.count > 0).length || '—' }}<small>类</small></dd>
            </div>
            <div v-if="startedCount > 0">
              <dt>已经翻开</dt>
              <dd>{{ startedCount }}<small>本</small></dd>
            </div>
          </dl>
        </div>

        <div class="reading-hero__stage">
          <template v-if="hero">
            <div class="reading-hero__orbit" aria-hidden="true"></div>
            <div class="reading-hero__orbit reading-hero__orbit--inner" aria-hidden="true"></div>
            <p class="reading-hero__pick">
              <span>本期主推</span>
              <span lang="en">EDITOR'S PICK</span>
            </p>

            <div class="book-stage">
              <RouterLink
                v-for="(side, index) in sideCovers"
                :key="side.slug"
                class="book-stage__side"
                :class="`book-stage__side--${index + 1}`"
                :to="{ name: 'book-detail', params: { slug: side.slug } }"
                :aria-label="`查看《${side.title}》`"
              >
                <BookCover :book="side" eager />
              </RouterLink>

              <RouterLink
                class="book-stage__main"
                :to="{ name: 'book-detail', params: { slug: hero.slug } }"
                :aria-label="`查看本期主推《${hero.title}》`"
              >
                <BookCover :book="hero" eager sizes="(max-width: 720px) 48vw, 300px" />
              </RouterLink>

              <div class="book-stage__stamp" aria-hidden="true">
                <span>月海藏书</span>
                <strong>NO. 01</strong>
              </div>
            </div>

            <RouterLink
              class="hero-plaque"
              :to="{ name: 'book-detail', params: { slug: hero.slug } }"
            >
              <span class="hero-plaque__index">01</span>
              <span class="hero-plaque__copy">
                <small>{{ hero.categoryLabel }} · {{ hero.author }}</small>
                <strong>{{ hero.title }}</strong>
                <em>{{ heroBlurb }}</em>
              </span>
              <span class="hero-plaque__go" aria-hidden="true">
                <ReaderIcon name="arrow-right" :size="17" />
              </span>
            </RouterLink>
          </template>

          <div v-else-if="loading" class="reading-hero__stage-skeleton" aria-hidden="true">
            <div class="skeleton reading-hero__cover-skeleton"></div>
            <div class="skeleton reading-hero__cover-skeleton reading-hero__cover-skeleton--back"></div>
            <div class="skeleton reading-hero__plaque-skeleton"></div>
          </div>

          <div v-else class="reading-hero__empty-stage">
            <span class="reading-hero__empty-mark" aria-hidden="true">书</span>
            <p>书架还在等第一批故事。</p>
          </div>
        </div>
      </div>
    </section>

    <div class="reading-home__body">
      <!-- First load / network error -->
      <div v-if="loading" class="container reading-loading" role="status" aria-live="polite">
        <div class="reading-loading__bar skeleton"></div>
        <div class="reading-loading__grid" aria-hidden="true">
          <div v-for="index in 12" :key="index" class="reading-loading__card">
            <div class="skeleton reading-loading__cover"></div>
            <div class="skeleton reading-loading__line"></div>
            <div class="skeleton reading-loading__line reading-loading__line--short"></div>
          </div>
        </div>
        <span class="visually-hidden">正在把书搬到书架上…</span>
      </div>

      <div v-else-if="error" class="container reading-state" role="alert">
        <span class="reading-state__icon"><ReaderIcon name="book" :size="28" /></span>
        <p class="eyebrow">Lost in the stack</p>
        <h2>书页被风吹乱了。</h2>
        <p>{{ error }}</p>
        <button class="reading-button reading-button--solid" type="button" @click="load">
          再试一次
          <ReaderIcon name="arrow-right" :size="16" />
        </button>
      </div>

      <template v-else-if="books.length">
        <!-- Continue reading -->
        <section
          v-if="continueItems.length"
          class="nightstand container"
          aria-labelledby="nightstand-title"
        >
          <header class="reading-section-head">
            <div>
              <p class="reading-section-kicker">
                <span>CONTINUE READING</span>
                <span class="reading-section-kicker__line" aria-hidden="true"></span>
                <span>继续阅读</span>
              </p>
              <h2 id="nightstand-title">接着上次，<em>读下去。</em></h2>
            </div>
            <p class="reading-section-note">
              你的位置已被记住。<br />
              {{ auth.mode === 'api' ? '登录账号，换一台设备也能接着读。' : '此刻是游客模式，进度会保存在这台浏览器。' }}
            </p>
          </header>

          <div class="nightstand__list">
            <RouterLink
              v-for="item in continueItems"
              :key="item.book.slug"
              class="continue-card"
              :to="item.route"
            >
              <div class="continue-card__cover">
                <BookCover :book="item.book" />
              </div>
              <div class="continue-card__copy">
                <p class="continue-card__time">
                  {{ formatRelativeTime(item.progress.updatedAt) }}翻开
                </p>
                <h3 class="continue-card__title">{{ item.book.title }}</h3>
                <p class="continue-card__chapter">{{ item.progress.chapterTitle }}</p>
                <div class="continue-card__meter" aria-hidden="true">
                  <span :style="{ width: `${Math.max(2, Math.min(100, item.progress.progressPercent))}%` }"></span>
                </div>
                <div class="continue-card__foot">
                  <span>已读 {{ formatProgressPercent(item.progress.progressPercent) }}%</span>
                  <span class="continue-card__action">
                    继续阅读
                    <ReaderIcon name="arrow-right" :size="14" />
                  </span>
                </div>
              </div>
            </RouterLink>
          </div>
        </section>

        <!-- All books -->
        <section
          id="reading-shelf"
          class="shelf container"
          aria-labelledby="reading-shelf-title"
        >
          <h2 id="reading-shelf-title" class="visually-hidden">全部藏书</h2>

          <div class="shelf__controls">
            <div class="shelf__filters" role="group" aria-label="按门类筛选">
              <button
                type="button"
                class="filter-chip"
                :class="{ 'is-active': activeCategory === 'all' }"
                :aria-pressed="activeCategory === 'all'"
                @click="setCategory('all')"
              >
                全部
                <span>{{ categoryTotal }}</span>
              </button>
              <button
                v-for="slug in READING_CATEGORY_ORDER"
                :key="slug"
                type="button"
                class="filter-chip"
                :class="{ 'is-active': activeCategory === slug }"
                :style="{
                  '--chip-accent': READING_CATEGORIES[slug].accent,
                  '--chip-tint': READING_CATEGORIES[slug].tint,
                }"
                :aria-pressed="activeCategory === slug"
                @click="setCategory(slug)"
              >
                {{ READING_CATEGORIES[slug].label }}
                <span>{{ categoryCount(slug) }}</span>
              </button>
            </div>

            <div class="shelf__tools">
              <label class="shelf-search">
                <ReaderIcon name="search" :size="16" />
                <span class="visually-hidden">搜索藏书</span>
                <input
                  v-model="search"
                  type="search"
                  autocomplete="off"
                  placeholder="搜索书名、作者"
                />
                <button
                  v-if="search"
                  class="shelf-search__clear"
                  type="button"
                  aria-label="清除搜索"
                  @click="search = ''"
                >
                  <ReaderIcon name="close" :size="14" />
                </button>
              </label>

              <label class="shelf-sort">
                <span class="visually-hidden">排序方式</span>
                <select v-model="sort">
                  <option value="curated">编辑推荐</option>
                  <option value="title">按书名</option>
                  <option value="chapters">按篇幅</option>
                </select>
                <ReaderIcon name="chevron-down" :size="14" />
              </label>
            </div>
          </div>

          <div class="shelf__result">
            <p v-if="hasFilters">
              <template v-if="search.trim()">“{{ search.trim() }}”</template>
              <template v-if="search.trim() && activeCategory !== 'all'">
                <span class="shelf__result-sep">·</span>
              </template>
              <template v-if="activeCategory !== 'all'">{{ activeCategoryLabel }}</template>
              <span class="shelf__result-count">找到 {{ filteredBooks.length }} 本</span>
              <button type="button" class="shelf__clear" @click="resetFilters">清除筛选</button>
            </p>
            <p v-else>
              共 <strong>{{ books.length }}</strong> 册，按「{{ sort === 'curated' ? '编辑推荐' : sort === 'title' ? '书名' : '篇幅' }}」陈列。
            </p>
            <p class="shelf__result-index" aria-hidden="true">
              LOCAL COLLECTION / {{ String(books.length).padStart(3, '0') }}
            </p>
          </div>

          <div v-if="filteredBooks.length" class="book-grid">
            <ReadingBookCard
              v-for="(book, index) in filteredBooks"
              :key="book.slug"
              :book="book"
              :progress="progressMap.get(book.slug) ?? null"
              :eager="index < 6"
            />
          </div>

          <div v-else class="shelf-empty">
            <span class="shelf-empty__mark" aria-hidden="true">?</span>
            <h3>书架上暂时没有这一本。</h3>
            <p>换一个关键词，或者换一个门类再看看。</p>
            <button type="button" class="reading-button reading-button--ghost" @click="resetFilters">
              看全部藏书
            </button>
          </div>
        </section>

        <section class="reading-quote container" aria-label="阅海手记">
          <span class="reading-quote__line" aria-hidden="true"></span>
          <span class="reading-quote__label" lang="en">A NOTE FROM THE EDITOR</span>
          <blockquote>
            “我们读书，不是为了离开生活，<br />
            而是为了更温柔地回来。”
          </blockquote>
          <p>— 阅海手记</p>
        </section>
      </template>

      <div v-else class="container reading-state">
        <span class="reading-state__icon"><ReaderIcon name="book" :size="28" /></span>
        <p class="eyebrow">A quiet library</p>
        <h2>书架还空着。</h2>
        <p>导入本机藏书的阅读数据后，它们会在这里等你。</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.reading-home {
  --room-bg: #f4eee4;
  --room-paper: #fbf7ee;
  --room-ink: #1c2d27;
  --room-soft: #526159;
  --room-muted: #867d6e;
  --room-deep: #1d3c33;
  --room-rust: #a85c3e;
  --room-line: rgba(31, 52, 44, 0.14);
  --room-line-strong: rgba(31, 52, 44, 0.25);
  position: relative;
  overflow: hidden;
  color: var(--room-ink);
  background: var(--room-bg);
}

.reading-home :deep(.skeleton) {
  background: rgba(31, 54, 44, 0.1);
}

.reading-home :deep(.skeleton::after) {
  background: linear-gradient(90deg, transparent, rgba(255, 251, 241, 0.65), transparent);
}

/* ------------------------------ hero ------------------------------ */

.reading-hero {
  position: relative;
  overflow: hidden;
  padding-top: clamp(44px, 5.6vw, 78px);
  padding-bottom: clamp(42px, 5vw, 64px);
  background:
    radial-gradient(70% 80% at 83% 19%, rgba(203, 157, 96, 0.25) 0%, rgba(203, 157, 96, 0) 62%),
    radial-gradient(60% 80% at 10% 20%, rgba(255, 250, 240, 0.9) 0%, rgba(255, 250, 240, 0) 70%),
    linear-gradient(180deg, #f4eee3 0%, #f0e8da 68%, #f4eee4 100%);
}

.reading-hero__wash {
  position: absolute;
  top: -28%;
  right: -14%;
  width: 64vw;
  height: 64vw;
  border: 1px solid rgba(156, 113, 68, 0.16);
  border-radius: 50%;
  pointer-events: none;
}

.reading-hero__wash::before,
.reading-hero__wash::after {
  position: absolute;
  border: 1px solid rgba(156, 113, 68, 0.1);
  border-radius: 50%;
  content: '';
}

.reading-hero__wash::before {
  inset: 8%;
}

.reading-hero__wash::after {
  inset: 18%;
}

.reading-hero__watermark {
  position: absolute;
  top: clamp(-170px, -13vw, -72px);
  right: clamp(-12px, 0.5vw, 22px);
  color: rgba(29, 60, 51, 0.047);
  font-family: var(--font-reading-serif);
  font-size: clamp(360px, 48vw, 760px);
  font-weight: 700;
  line-height: 1;
  pointer-events: none;
  user-select: none;
}

.reading-hero__inner {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.06fr) minmax(380px, 0.94fr);
  align-items: center;
  gap: clamp(24px, 4vw, 64px);
}

.reading-kicker {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0;
  color: #886d52;
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.13em;
  line-height: 1.5;
  text-transform: uppercase;
}

.reading-kicker__rule {
  display: inline-block;
  width: 34px;
  height: 1px;
  background: var(--room-rust);
}

.reading-kicker__sep {
  opacity: 0.45;
}

.reading-hero__title {
  margin-top: clamp(24px, 3vw, 40px);
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(50px, 6.55vw, 96px);
  font-weight: 600;
  letter-spacing: 0.015em;
  line-height: 1.13;
  text-wrap: balance;
}

.reading-hero__title span {
  display: inline-block;
  padding-left: clamp(14px, 2.5vw, 42px);
  color: var(--room-rust);
  font-weight: 500;
  white-space: nowrap;
}

.reading-hero__lede {
  margin-top: clamp(22px, 2.3vw, 34px);
  color: var(--room-soft);
  font-size: clamp(14px, 1.15vw, 16px);
  line-height: 2.05;
  letter-spacing: 0.03em;
}

.reading-hero__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 14px;
  margin-top: clamp(26px, 3vw, 40px);
}

.reading-button {
  display: inline-flex;
  height: 48px;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 0 20px;
  border: 1px solid transparent;
  border-radius: 3px;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.04em;
  line-height: 1;
  white-space: nowrap;
  transition:
    transform 200ms var(--ease-out),
    background-color 200ms var(--ease-soft),
    border-color 200ms var(--ease-soft),
    color 200ms var(--ease-soft);
}

.reading-button:hover {
  transform: translateY(-2px);
}

.reading-button--solid {
  border-color: var(--room-deep);
  color: #fff6e6;
  background: var(--room-deep);
  box-shadow: 0 9px 18px -12px rgba(24, 50, 41, 0.65);
}

.reading-button--solid:hover {
  border-color: #2a5043;
  background: #285043;
}

.reading-button--ghost {
  border-color: var(--room-line-strong);
  color: var(--room-deep);
  background: rgba(255, 251, 242, 0.35);
}

.reading-button--ghost:hover {
  border-color: var(--room-rust);
  color: var(--room-rust);
  background: rgba(255, 250, 240, 0.78);
}

.reading-button__arrow {
  font-size: 15px;
  line-height: 1;
}

.reading-hero__stats {
  display: flex;
  max-width: 470px;
  align-items: flex-start;
  gap: clamp(24px, 4vw, 54px);
  margin: clamp(34px, 4vw, 52px) 0 0;
  padding-top: 18px;
  border-top: 1px solid var(--room-line);
}

.reading-hero__stats dt {
  color: var(--room-muted);
  font-size: 11px;
  letter-spacing: 0.1em;
}

.reading-hero__stats dd {
  margin: 4px 0 0;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(26px, 2.6vw, 34px);
  font-weight: 500;
  line-height: 1.15;
}

.reading-hero__stats small {
  margin-left: 4px;
  color: var(--room-muted);
  font-family: var(--font-body);
  font-size: 11px;
  font-weight: 400;
}

.reading-hero__stage {
  position: relative;
  min-height: 590px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.reading-hero__orbit {
  position: absolute;
  top: 48px;
  left: 50%;
  width: min(100%, 508px);
  aspect-ratio: 1;
  border: 1px solid rgba(94, 82, 62, 0.18);
  border-radius: 50%;
  transform: translateX(-46%);
}

.reading-hero__orbit::before {
  position: absolute;
  top: 15%;
  left: 7%;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--room-rust);
  box-shadow: 0 0 0 5px rgba(168, 92, 62, 0.1);
  content: '';
}

.reading-hero__orbit--inner {
  top: 108px;
  width: min(83%, 408px);
  border-style: dashed;
  border-color: rgba(94, 82, 62, 0.17);
  transform: translateX(-42%);
}

.reading-hero__orbit--inner::before {
  top: auto;
  right: 3%;
  bottom: 22%;
  left: auto;
  background: #b6905c;
}

.reading-hero__pick {
  position: absolute;
  top: 16px;
  left: 5px;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin: 0;
  color: var(--room-soft);
  font-size: 11px;
  letter-spacing: 0.14em;
  writing-mode: vertical-rl;
}

.reading-hero__pick span + span {
  color: var(--room-muted);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.18em;
}

.book-stage {
  position: relative;
  width: min(100%, 490px);
  height: 510px;
  margin-top: 14px;
}

.book-stage__main,
.book-stage__side {
  position: absolute;
  display: block;
  border-radius: 5px;
  transition: transform 400ms var(--ease-out);
}

.book-stage__main {
  z-index: 2;
  top: 16px;
  right: 14%;
  width: min(57%, 272px);
  transform: rotate(2.8deg);
}

.book-stage__main:hover,
.book-stage__main:focus-visible {
  transform: rotate(0deg) translateY(-9px);
}

.book-stage__side {
  opacity: 0.97;
}

.book-stage__side--1 {
  z-index: 0;
  top: 132px;
  left: 0;
  width: min(42%, 200px);
  transform: rotate(-11deg);
}

.book-stage__side--2 {
  z-index: 1;
  top: 292px;
  right: -1%;
  width: min(37%, 174px);
  transform: rotate(8.5deg);
}

.book-stage__side:hover,
.book-stage__side:focus-visible {
  z-index: 3;
  transform: rotate(0deg) translateY(-8px);
}

.book-stage__stamp {
  position: absolute;
  top: 0;
  right: 9%;
  z-index: 3;
  display: flex;
  width: 68px;
  height: 68px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  border: 1px solid rgba(139, 69, 46, 0.42);
  border-radius: 50%;
  color: var(--room-rust);
  background: rgba(245, 238, 224, 0.78);
  font-family: var(--font-reading-sans);
  font-size: 9px;
  letter-spacing: 0.14em;
  line-height: 1.2;
  transform: rotate(8deg);
  backdrop-filter: blur(3px);
}

.book-stage__stamp strong {
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 500;
  letter-spacing: 0.08em;
}

.hero-plaque {
  position: absolute;
  right: 0;
  bottom: 2px;
  z-index: 5;
  display: flex;
  width: min(86%, 392px);
  align-items: center;
  gap: 14px;
  padding: 15px 15px 15px 17px;
  border: 1px solid rgba(29, 60, 51, 0.16);
  border-radius: 4px;
  color: var(--room-ink);
  background: rgba(252, 248, 239, 0.88);
  box-shadow: 0 18px 42px -26px rgba(19, 38, 31, 0.62);
  backdrop-filter: blur(14px) saturate(115%);
  transition:
    transform 260ms var(--ease-out),
    box-shadow 260ms var(--ease-out);
}

.hero-plaque:hover {
  box-shadow: 0 22px 44px -24px rgba(19, 38, 31, 0.66);
  transform: translateY(-4px);
}

.hero-plaque__index {
  flex: 0 0 auto;
  padding-right: 13px;
  border-right: 1px solid var(--room-line);
  color: var(--room-rust);
  font-family: var(--font-mono);
  font-size: 11px;
  letter-spacing: 0.04em;
}

.hero-plaque__copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 3px;
}

.hero-plaque__copy small {
  overflow: hidden;
  color: var(--room-muted);
  font-size: 10px;
  letter-spacing: 0.06em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hero-plaque__copy strong {
  overflow: hidden;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: 19px;
  font-weight: 650;
  line-height: 1.35;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hero-plaque__copy em {
  overflow: hidden;
  color: var(--room-soft);
  font-size: 11px;
  font-style: normal;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hero-plaque__go {
  display: grid;
  flex: 0 0 auto;
  width: 32px;
  height: 32px;
  place-items: center;
  border: 1px solid var(--room-line);
  border-radius: 50%;
  color: var(--room-deep);
  transition:
    color 200ms var(--ease-soft),
    background-color 200ms var(--ease-soft);
}

.hero-plaque:hover .hero-plaque__go {
  color: #fff5e4;
  background: var(--room-deep);
}

.reading-hero__stage-skeleton {
  position: relative;
  width: min(100%, 420px);
  height: 510px;
}

.reading-hero__cover-skeleton {
  position: absolute;
  top: 40px;
  left: 22%;
  width: 53%;
  aspect-ratio: 2 / 3;
  border-radius: 4px;
}

.reading-hero__cover-skeleton--back {
  top: 92px;
  left: 36%;
  opacity: 0.5;
  transform: rotate(7deg);
}

.reading-hero__plaque-skeleton {
  position: absolute;
  right: 0;
  bottom: 0;
  width: 80%;
  height: 86px;
  border-radius: 4px;
}

.reading-hero__empty-stage {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  color: var(--room-soft);
  font-family: var(--font-reading-serif);
  font-size: 17px;
}

.reading-hero__empty-mark {
  display: grid;
  width: 150px;
  height: 210px;
  place-items: center;
  border: 1px solid var(--room-line-strong);
  color: rgba(31, 60, 50, 0.25);
  font-size: 62px;
  transform: rotate(-5deg);
}

/* ------------------------------ content ------------------------------ */

.reading-home__body {
  position: relative;
  padding-top: clamp(24px, 3.6vw, 48px);
  padding-bottom: clamp(66px, 8vw, 118px);
}

.reading-section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px 48px;
  margin-bottom: clamp(24px, 3vw, 36px);
}

.reading-section-kicker {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 0 12px;
  color: var(--room-muted);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.15em;
  line-height: 1.4;
}

.reading-section-kicker > span:first-child {
  color: var(--room-rust);
  letter-spacing: 0.16em;
}

.reading-section-kicker__line {
  width: 24px;
  height: 1px;
  background: var(--room-line-strong);
}

.reading-section-head h2 {
  margin: 0;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(29px, 3.2vw, 42px);
  font-weight: 600;
  letter-spacing: 0.015em;
  line-height: 1.28;
}

.reading-section-head h2 em {
  color: var(--room-rust);
  font-style: normal;
  font-weight: 500;
}

.reading-section-note {
  flex: 0 0 auto;
  max-width: 300px;
  margin: 0 0 3px;
  color: var(--room-muted);
  font-size: 12px;
  line-height: 1.9;
  text-align: right;
}

/* continue reading */

.nightstand {
  margin-bottom: clamp(64px, 7vw, 100px);
}

.nightstand__list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: clamp(14px, 1.6vw, 20px);
}

.continue-card {
  display: flex;
  min-width: 0;
  align-items: stretch;
  gap: 16px;
  padding: 15px;
  border: 1px solid var(--room-line);
  border-radius: 4px;
  color: var(--room-ink);
  background: rgba(252, 248, 239, 0.64);
  transition:
    transform 240ms var(--ease-out),
    border-color 240ms var(--ease-soft),
    background-color 240ms var(--ease-soft),
    box-shadow 240ms var(--ease-out);
}

.continue-card:hover {
  border-color: rgba(31, 60, 50, 0.28);
  background: var(--room-paper);
  box-shadow: 0 20px 36px -26px rgba(25, 53, 43, 0.55);
  transform: translateY(-4px);
}

.continue-card__cover {
  flex: 0 0 84px;
  align-self: center;
  width: 84px;
}

.continue-card__cover :deep(.book-cover) {
  border-radius: 2px 4px 4px 2px;
  box-shadow:
    0 11px 19px -11px rgba(15, 31, 25, 0.5),
    0 2px 4px rgba(15, 31, 25, 0.16);
}

.continue-card__copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  padding: 3px 0 1px;
}

.continue-card__time {
  margin: 0 0 5px;
  color: var(--room-muted);
  font-size: 10px;
  letter-spacing: 0.04em;
}

.continue-card__title {
  display: -webkit-box;
  overflow: hidden;
  margin: 0;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: 17px;
  font-weight: 650;
  line-height: 1.45;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.continue-card__chapter {
  overflow: hidden;
  margin: 5px 0 0;
  color: var(--room-soft);
  font-family: var(--font-reading-serif);
  font-size: 12px;
  line-height: 1.65;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.continue-card__meter {
  height: 2px;
  margin-top: auto;
  overflow: hidden;
  border-radius: 3px;
  background: rgba(32, 56, 47, 0.12);
}

.continue-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 9px;
  color: var(--room-muted);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.03em;
}

.continue-card__action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--room-rust);
  font-family: var(--font-body);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.03em;
}

.reading-home .continue-card__meter span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--room-rust);
  transition: width 320ms var(--ease-out);
}

/* shelf */

.shelf {
  scroll-margin-top: 84px;
}

.shelf__controls {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px 28px;
  padding-top: 22px;
  border-top: 1px solid var(--room-line);
}

.shelf__filters {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.filter-chip {
  display: inline-flex;
  height: 34px;
  align-items: center;
  gap: 6px;
  padding: 0 13px;
  border: 1px solid var(--room-line);
  border-radius: 999px;
  color: var(--room-soft);
  background: rgba(255, 252, 245, 0.36);
  font-size: 12px;
  line-height: 1;
  white-space: nowrap;
  transition:
    border-color 180ms var(--ease-soft),
    color 180ms var(--ease-soft),
    background-color 180ms var(--ease-soft);
}

.filter-chip span {
  color: var(--room-muted);
  font-family: var(--font-mono);
  font-size: 9px;
}

.filter-chip:hover {
  border-color: var(--chip-accent, var(--room-deep));
  color: var(--chip-accent, var(--room-deep));
}

.filter-chip.is-active {
  border-color: var(--room-deep);
  color: #fff6e7;
  background: var(--room-deep);
}

.filter-chip.is-active span {
  color: rgba(255, 246, 231, 0.68);
}

.filter-chip:not(.is-active):hover {
  background: var(--chip-tint, rgba(255, 252, 245, 0.65));
}

.shelf__tools {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 10px;
}

.shelf-search {
  display: flex;
  width: 214px;
  height: 38px;
  align-items: center;
  gap: 8px;
  padding: 0 10px;
  border: 1px solid var(--room-line);
  border-radius: 3px;
  color: var(--room-muted);
  background: rgba(252, 248, 239, 0.62);
  transition:
    border-color 180ms var(--ease-soft),
    background-color 180ms var(--ease-soft);
}

.shelf-search:focus-within {
  border-color: var(--room-deep);
  background: var(--room-paper);
}

.shelf-search input {
  min-width: 0;
  flex: 1;
  border: 0;
  outline: 0;
  color: var(--room-ink);
  background: transparent;
  font-size: 12px;
  line-height: 1.4;
}

.shelf-search input::placeholder {
  color: var(--room-muted);
}

.shelf-search input::-webkit-search-cancel-button {
  display: none;
}

.shelf-search__clear {
  display: grid;
  width: 22px;
  height: 22px;
  place-items: center;
  border-radius: 50%;
  color: var(--room-muted);
}

.shelf-search__clear:hover {
  color: var(--room-rust);
  background: rgba(168, 92, 62, 0.08);
}

.shelf-sort {
  position: relative;
  display: flex;
  width: 112px;
  height: 38px;
  align-items: center;
  border: 1px solid var(--room-line);
  border-radius: 3px;
  color: var(--room-soft);
  background: rgba(252, 248, 239, 0.62);
}

.shelf-sort select {
  width: 100%;
  height: 100%;
  padding: 0 28px 0 11px;
  border: 0;
  outline: 0;
  appearance: none;
  color: inherit;
  background: transparent;
  cursor: pointer;
  font-size: 12px;
}

.shelf-sort > :deep(svg) {
  position: absolute;
  right: 9px;
  pointer-events: none;
}

.shelf__result {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin: 20px 0 30px;
  color: var(--room-muted);
  font-size: 12px;
  line-height: 1.7;
}

.shelf__result p {
  margin: 0;
}

.shelf__result strong {
  color: var(--room-ink);
  font-family: var(--font-mono);
  font-size: 15px;
  font-weight: 500;
}

.shelf__result-count {
  margin-left: 10px;
  color: var(--room-soft);
}

.shelf__result-sep {
  margin: 0 6px;
  opacity: 0.5;
}

.shelf__clear {
  margin-left: 10px;
  padding-bottom: 1px;
  border-bottom: 1px solid rgba(168, 92, 62, 0.42);
  color: var(--room-rust);
  font-size: 11px;
}

.shelf__clear:hover {
  color: #82442e;
}

.shelf__result-index {
  flex: 0 0 auto;
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.15em;
}

.book-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  column-gap: clamp(14px, 1.9vw, 26px);
  row-gap: clamp(38px, 4vw, 56px);
}

.shelf-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: clamp(46px, 8vw, 90px) 20px 40px;
  color: var(--room-soft);
  text-align: center;
}

.shelf-empty__mark {
  display: grid;
  width: 68px;
  height: 86px;
  place-items: center;
  border: 1px solid var(--room-line-strong);
  color: var(--room-rust);
  font-family: var(--font-reading-serif);
  font-size: 38px;
  transform: rotate(-4deg);
}

.shelf-empty h3 {
  margin: 24px 0 8px;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: 24px;
  font-weight: 600;
}

.shelf-empty p {
  margin: 0 0 24px;
  font-size: 13px;
}

/* quote + loading + error */

.reading-quote {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-top: clamp(70px, 9vw, 128px);
  color: var(--room-soft);
  text-align: center;
}

.reading-quote__line {
  width: 1px;
  height: 36px;
  background: var(--room-line-strong);
}

.reading-quote__label {
  margin-top: 22px;
  color: var(--room-muted);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.19em;
}

.reading-quote blockquote {
  margin: 18px 0 16px;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(22px, 2.6vw, 34px);
  font-weight: 500;
  letter-spacing: 0.035em;
  line-height: 1.72;
  text-wrap: balance;
}

.reading-quote p {
  margin: 0;
  color: var(--room-muted);
  font-family: var(--font-reading-serif);
  font-size: 12px;
  letter-spacing: 0.1em;
}

.reading-loading__bar {
  width: 220px;
  height: 28px;
  margin-bottom: 30px;
}

.reading-loading__grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 38px 24px;
}

.reading-loading__card {
  min-width: 0;
}

.reading-loading__cover {
  width: 100%;
  aspect-ratio: 2 / 3;
  border-radius: 3px;
}

.reading-loading__line {
  width: 86%;
  height: 13px;
  margin-top: 16px;
  border-radius: 2px;
}

.reading-loading__line--short {
  width: 52%;
  height: 9px;
  margin-top: 9px;
  opacity: 0.7;
}

.reading-state {
  display: flex;
  min-height: 44vh;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding-top: 36px;
  padding-bottom: 36px;
  color: var(--room-soft);
  text-align: center;
}

.reading-state__icon {
  display: grid;
  width: 70px;
  height: 70px;
  margin-bottom: 20px;
  place-items: center;
  border: 1px solid var(--room-line-strong);
  border-radius: 50%;
  color: var(--room-rust);
}

.reading-state .eyebrow {
  color: var(--room-muted);
  font-size: 10px;
  letter-spacing: 0.14em;
}

.reading-state h2 {
  margin: 12px 0 12px;
  color: var(--room-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(28px, 3.2vw, 40px);
  font-weight: 600;
}

.reading-state p:not(.eyebrow) {
  max-width: 34em;
  margin: 0 0 24px;
  font-size: 13px;
  line-height: 1.9;
}

/* ------------------------------ responsive ------------------------------ */

@media (max-width: 1120px) {
  .book-grid,
  .reading-loading__grid {
    grid-template-columns: repeat(5, minmax(0, 1fr));
  }

  .reading-hero__inner {
    grid-template-columns: minmax(0, 1fr) minmax(350px, 0.84fr);
  }

  .nightstand__list {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .nightstand__list > :nth-child(3) {
    display: none;
  }
}

@media (max-width: 960px) {
  .reading-hero__inner {
    grid-template-columns: minmax(0, 1fr);
    gap: 42px;
  }

  .reading-hero__copy {
    max-width: 720px;
  }

  .reading-hero__title {
    font-size: clamp(54px, 10.2vw, 92px);
  }

  .reading-hero__stage {
    min-height: 570px;
    width: min(100%, 540px);
    margin: -6px auto 0;
  }

  .reading-hero__stats {
    margin-top: 32px;
  }

  .book-grid,
  .reading-loading__grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }

  .shelf__controls {
    flex-direction: column;
  }

  .shelf__tools {
    width: 100%;
  }

  .shelf-search {
    flex: 1;
    width: auto;
  }
}

@media (max-width: 760px) {
  .reading-hero {
    padding-top: 34px;
    padding-bottom: 82px;
  }

  .reading-hero__title {
    margin-top: 24px;
    font-size: clamp(47px, 13.5vw, 78px);
    line-height: 1.17;
  }

  .reading-hero__title span {
    padding-left: 20px;
  }

  .reading-hero__lede br,
  .reading-section-note br,
  .shelf__intro br,
  .reading-quote br {
    display: none;
  }

  .reading-hero__lede {
    font-size: 14px;
    line-height: 1.95;
  }

  .reading-hero__stage {
    min-height: 518px;
  }

  .reading-hero__orbit {
    top: 34px;
    width: min(98%, 440px);
  }

  .reading-hero__orbit--inner {
    top: 86px;
    width: min(78%, 350px);
  }

  .book-stage {
    width: min(100%, 410px);
    height: 448px;
    margin-top: 10px;
  }

  .book-stage__main {
    top: 12px;
    right: 14%;
    width: min(56%, 236px);
  }

  .book-stage__side--1 {
    top: 116px;
    left: 1%;
    width: min(40%, 170px);
  }

  .book-stage__side--2 {
    top: 255px;
    right: 2%;
    width: min(34%, 142px);
  }

  .book-stage__stamp {
    top: 0;
    right: 8%;
    width: 58px;
    height: 58px;
    font-size: 8px;
  }

  .hero-plaque {
    bottom: 0;
    width: min(92%, 364px);
    padding: 12px 12px 12px 14px;
  }

  .hero-plaque__copy strong {
    font-size: 17px;
  }

  .reading-hero__stats {
    gap: 26px;
    margin-top: 28px;
    padding-top: 15px;
  }

  .reading-hero__stats dt {
    font-size: 10px;
  }

  .reading-section-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 14px;
  }

  .reading-section-note {
    max-width: none;
    font-size: 11px;
    text-align: left;
  }

  .nightstand {
    margin-bottom: 62px;
  }

  .nightstand__list {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }

  .nightstand__list > :nth-child(3) {
    display: flex;
  }

  .continue-card {
    padding: 12px;
  }

  .continue-card__cover {
    flex-basis: 76px;
    width: 76px;
  }

  .shelf__filters {
    flex-wrap: nowrap;
    margin-inline: calc(var(--gutter) * -1);
    padding: 2px var(--gutter) 6px;
    overflow-x: auto;
    scrollbar-width: none;
  }

  .shelf__filters::-webkit-scrollbar {
    display: none;
  }

  .filter-chip {
    flex: 0 0 auto;
  }

  .shelf__result {
    align-items: flex-start;
    flex-direction: column;
    gap: 4px;
    margin-top: 16px;
    margin-bottom: 25px;
  }

  .shelf__result-index {
    display: none;
  }

  .book-grid,
  .reading-loading__grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    column-gap: 13px;
    row-gap: 36px;
  }

  .reading-loading__grid {
    gap: 28px 13px;
  }
}

@media (max-width: 520px) {
  .reading-hero__watermark {
    top: -80px;
    right: -36px;
    font-size: 390px;
  }

  .reading-kicker {
    gap: 7px;
    font-size: 9px;
    letter-spacing: 0.08em;
  }

  .reading-kicker__rule {
    width: 20px;
  }

  .reading-hero__title {
    font-size: clamp(44px, 14.2vw, 64px);
  }

  .reading-hero__actions {
    gap: 10px;
  }

  .reading-button {
    height: 44px;
    padding: 0 16px;
    font-size: 12px;
  }

  .reading-hero__stage {
    min-height: 472px;
  }

  .book-stage {
    height: 404px;
  }

  .book-stage__main {
    right: 13%;
    width: min(57%, 210px);
  }

  .book-stage__side--1 {
    top: 106px;
    width: min(39%, 148px);
  }

  .book-stage__side--2 {
    top: 228px;
    width: min(34%, 128px);
  }

  .hero-plaque__copy em {
    display: none;
  }

  .hero-plaque__copy strong {
    white-space: normal;
    display: -webkit-box;
    -webkit-box-orient: vertical;
    -webkit-line-clamp: 2;
  }

  .book-grid,
  .reading-loading__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    column-gap: 18px;
    row-gap: 38px;
  }

  .reading-quote blockquote {
    font-size: 21px;
    line-height: 1.8;
  }
}
</style>
