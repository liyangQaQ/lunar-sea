<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { getGenres, getWorks } from '@/api/content'
import AppIcon from '@/components/AppIcon.vue'
import WorkCard from '@/components/WorkCard.vue'
import {
  CATEGORIES,
  CHANNEL_ORDER,
  SORT_OPTIONS,
} from '@/config/catalog'
import type {
  Genre,
  PageResult,
  SortKey,
  WorkCard as WorkCardType,
  WorkType,
} from '@/types/content'

const PAGE_SIZE = 12

const route = useRoute()
const router = useRouter()

interface BrowseState {
  type?: WorkType
  genre?: string
  keyword?: string
  sort: SortKey
  page: number
}

const works = ref<PageResult<WorkCardType> | null>(null)
const genres = ref<Genre[]>([])
const loading = ref(true)
const error = ref(false)
const keywordInput = ref('')
const searchInput = ref<HTMLInputElement | null>(null)
const resultsRef = ref<HTMLElement | null>(null)

let searchTimer: ReturnType<typeof setTimeout> | undefined
let worksRequestId = 0
let genresRequestId = 0

const typeLabels = CHANNEL_ORDER.map((type) => CATEGORIES[type])

function queryValue(value: unknown): string {
  if (Array.isArray(value)) {
    return String(value[0] ?? '')
  }
  return value == null ? '' : String(value)
}

function parseType(value: unknown): WorkType | undefined {
  const raw = queryValue(value)
  return CHANNEL_ORDER.find((type) => type === raw)
}

function parseSort(value: unknown): SortKey {
  const raw = queryValue(value)
  return SORT_OPTIONS.some((option) => option.value === raw) ? (raw as SortKey) : 'latest'
}

function parsePage(value: unknown): number {
  const raw = Number.parseInt(queryValue(value), 10)
  return Number.isFinite(raw) && raw > 0 ? raw : 1
}

const state = computed<BrowseState>(() => ({
  type: parseType(route.query.type),
  genre: queryValue(route.query.genre) || undefined,
  keyword: queryValue(route.query.keyword).trim() || undefined,
  sort: parseSort(route.query.sort),
  page: parsePage(route.query.page),
}))

const stateKey = computed(() => {
  const current = state.value
  return [current.type ?? '', current.genre ?? '', current.keyword ?? '', current.sort, current.page].join('|')
})

const currentCategory = computed(() =>
  state.value.type ? CATEGORIES[state.value.type] : null,
)
const currentGenre = computed(() =>
  genres.value.find((genre) => genre.slug === state.value.genre),
)
const isSearchIdle = computed(() => !state.value.type && !state.value.keyword)

const heading = computed(() => {
  if (currentCategory.value) {
    return {
      kicker: `${currentCategory.value.englishLabel} Channel / ${currentCategory.value.label}频道`,
      before: `所有${currentCategory.value.label}，`,
      accent: '都在这里。',
      lede: currentCategory.value.description,
    }
  }
  return {
    kicker: 'Search / 搜索',
    before: '想找什么，',
    accent: '从这里开始。',
    lede: '输入片名、作者或导演，在电影、电视剧与番剧里，找到今晚想看的故事。',
  }
})

const hasActiveFilters = computed(
  () =>
    Boolean(state.value.genre) ||
    Boolean(state.value.keyword) ||
    state.value.sort !== 'latest',
)

const scopeLabel = computed(() => {
  const base = currentCategory.value?.label ?? '搜索结果'
  if (currentGenre.value) {
    return `${base} · ${currentGenre.value.name}`
  }
  if (state.value.genre) {
    return `${base} · ${state.value.genre}`
  }
  return base
})

const totalPages = computed(() => works.value?.totalPages ?? 0)

const pageNumbers = computed<(number | 'ellipsis')[]>(() => {
  const total = totalPages.value
  const current = state.value.page
  if (total <= 7) {
    return Array.from({ length: total }, (_, index) => index + 1)
  }
  const wanted = new Set([1, total, current - 1, current, current + 1])
  const pages = [...wanted].filter((page) => page >= 1 && page <= total).sort((a, b) => a - b)
  const items: (number | 'ellipsis')[] = []
  pages.forEach((page, index) => {
    if (index > 0 && page - pages[index - 1] > 1) {
      items.push('ellipsis')
    }
    items.push(page)
  })
  return items
})

function buildQuery(next: BrowseState): Record<string, string> {
  const query: Record<string, string> = {}
  if (next.type) query.type = next.type
  if (next.genre) query.genre = next.genre
  if (next.keyword) query.keyword = next.keyword
  if (next.sort !== 'latest') query.sort = next.sort
  if (next.page > 1) query.page = String(next.page)
  return query
}

function navigate(
  patch: Partial<BrowseState>,
  mode: 'push' | 'replace' = 'push',
): Promise<unknown> {
  const next: BrowseState = { ...state.value, ...patch }
  const target = { name: next.type ? 'browse' : 'search', query: buildQuery(next) }
  return mode === 'push' ? router.push(target) : router.replace(target)
}

function tabRoute(type: WorkType): { name: string; query: Record<string, string> } {
  const query: Record<string, string> = { type }
  if (state.value.keyword) query.keyword = state.value.keyword
  if (state.value.sort !== 'latest') query.sort = state.value.sort
  return { name: 'browse', query }
}

function selectGenre(slug?: string): void {
  void navigate({ genre: slug, page: 1 })
}

function changeSort(event: Event): void {
  const raw = (event.target as HTMLSelectElement).value
  const sort = SORT_OPTIONS.some((option) => option.value === raw) ? (raw as SortKey) : 'latest'
  void navigate({ sort, page: 1 })
}

function clearTimer(): void {
  if (searchTimer) {
    clearTimeout(searchTimer)
    searchTimer = undefined
  }
}

function applySearchNow(): void {
  clearTimer()
  const keyword = keywordInput.value.trim()
  if (keyword === (state.value.keyword ?? '')) {
    return
  }
  void navigate({ keyword: keyword || undefined, page: 1 }, 'replace')
}

function onSearchInput(): void {
  clearTimer()
  searchTimer = setTimeout(applySearchNow, 340)
}

function clearKeyword(): void {
  clearTimer()
  keywordInput.value = ''
  if (state.value.keyword) {
    void navigate({ keyword: undefined, page: 1 }, 'replace')
  }
  searchInput.value?.focus()
}

function clearFilters(): void {
  clearTimer()
  keywordInput.value = ''
  void navigate(
    { genre: undefined, keyword: undefined, sort: 'latest', page: 1 },
    'replace',
  )
}

function scrollToResults(): void {
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  nextTick(() => {
    resultsRef.value?.scrollIntoView({
      behavior: reduceMotion ? 'auto' : 'smooth',
      block: 'start',
    })
  })
}

function goToPage(page: number): void {
  if (page < 1 || page > totalPages.value || page === state.value.page) {
    return
  }
  void navigate({ page }).then(scrollToResults)
}

async function loadWorks(): Promise<void> {
  const requestId = ++worksRequestId
  loading.value = true
  error.value = false
  if (isSearchIdle.value) {
    works.value = { items: [], total: 0, page: 1, size: PAGE_SIZE, totalPages: 0 }
    loading.value = false
    return
  }
  try {
    const result = await getWorks({
      type: state.value.type,
      excludeType: 'novel',
      genre: state.value.genre,
      keyword: state.value.keyword,
      sort: state.value.sort,
      page: state.value.page,
      size: PAGE_SIZE,
    })
    if (requestId !== worksRequestId) return
    works.value = result
  } catch (loadError) {
    if (requestId !== worksRequestId) return
    console.error('Failed to load catalog', loadError)
    error.value = true
  } finally {
    if (requestId === worksRequestId) {
      loading.value = false
    }
  }
}

async function loadGenres(type?: WorkType): Promise<void> {
  const requestId = ++genresRequestId
  try {
    const result = await getGenres(type)
    if (requestId === genresRequestId) {
      genres.value = result
    }
  } catch (loadError) {
    if (requestId === genresRequestId) {
      genres.value = []
      console.error('Failed to load genres', loadError)
    }
  }
}

watch(stateKey, () => loadWorks(), { immediate: true })

watch(
  () => state.value.type,
  (type) => {
    void loadGenres(type)
  },
  { immediate: true },
)

watch(
  () => state.value.keyword,
  (keyword) => {
    keywordInput.value = keyword ?? ''
  },
  { immediate: true },
)

watch(
  () => state.value.type,
  (type) => {
    document.title = type
      ? `${CATEGORIES[type].label}频道 · 月海 Lunar Sea`
      : '搜索 · 月海 Lunar Sea'
  },
  { immediate: true },
)

async function focusSearchFromQuery(): Promise<void> {
  if (route.query.focus !== 'search') return
  await nextTick()
  searchInput.value?.focus()
  const query = Object.fromEntries(
    Object.entries(route.query).filter(([key]) => key !== 'focus'),
  )
  await router.replace({ query })
}

watch(
  () => route.query.focus,
  (focus) => {
    if (focus === 'search') {
      void focusSearchFromQuery()
    }
  },
)

onMounted(() => {
  void focusSearchFromQuery()
})

onBeforeUnmount(clearTimer)
</script>

<template>
  <div class="browse" :style="currentCategory ? { '--tone': currentCategory.color } : {}">
    <section class="library-head">
      <div class="container">
        <p class="eyebrow library-head__eyebrow">{{ heading.kicker }}</p>

        <div class="library-head__row">
          <div class="library-head__copy">
            <h1>
              {{ heading.before }}<br />
              <span>{{ heading.accent }}</span>
            </h1>
            <p>{{ heading.lede }}</p>
          </div>

          <div class="library-head__count" aria-hidden="true">
            <span class="library-head__count-num">{{ loading ? '—' : (works?.total ?? '0') }}</span>
            <span class="library-head__count-label">部故事</span>
            <span class="library-head__count-rule"></span>
            <span class="library-head__count-en">
              {{ currentCategory ? currentCategory.englishLabel : 'ALL STORIES' }}
            </span>
          </div>
        </div>

        <form class="library-search" role="search" @submit.prevent="applySearchNow">
          <AppIcon class="library-search__icon" name="search" :size="21" />
          <label class="visually-hidden" for="library-search-input">搜索故事</label>
          <input
            id="library-search-input"
            ref="searchInput"
            v-model="keywordInput"
            class="library-search__input"
            type="search"
            name="keyword"
            maxlength="80"
            autocomplete="off"
            placeholder="搜片名、作者或导演，找到今晚的故事…"
            @input="onSearchInput"
          />
          <button
            v-if="keywordInput"
            class="library-search__clear"
            type="button"
            aria-label="清除搜索词"
            @click="clearKeyword"
          >
            <AppIcon name="close" :size="16" />
          </button>
          <button class="library-search__submit" type="submit">搜索</button>
        </form>

        <nav v-if="currentCategory" class="library-tabs" aria-label="按频道筛选">
          <RouterLink
            v-for="category in typeLabels"
            :key="category.type"
            class="library-tab"
            :class="{ 'is-active': state.type === category.type }"
            :to="tabRoute(category.type)"
            :style="{ '--tab-tone': category.color }"
            :aria-current="state.type === category.type ? 'page' : undefined"
          >
            <span class="library-tab__label">{{ category.label }}</span>
            <span class="library-tab__en">{{ category.englishLabel }}</span>
          </RouterLink>
        </nav>
      </div>
    </section>

    <section class="library-body container" aria-label="作品列表">
      <div v-if="!isSearchIdle" class="library-body__top">
        <div class="genre-filter">
          <span class="filter-label">类型</span>
          <div class="chips" role="group" aria-label="按题材筛选">
            <button
              class="chip"
              :class="{ 'is-active': !state.genre }"
              type="button"
              :aria-pressed="!state.genre"
              @click="selectGenre()"
            >
              全部
            </button>
            <button
              v-for="genre in genres"
              :key="genre.slug"
              class="chip"
              :class="{ 'is-active': state.genre === genre.slug }"
              type="button"
              :aria-pressed="state.genre === genre.slug"
              @click="selectGenre(genre.slug)"
            >
              {{ genre.name }}
            </button>
          </div>
        </div>

        <div class="sort-control">
          <label for="sort-select">排序</label>
          <div class="sort-control__select">
            <select id="sort-select" :value="state.sort" @change="changeSort">
              <option v-for="option in SORT_OPTIONS" :key="option.value" :value="option.value">
                {{ option.label }}
              </option>
            </select>
            <span aria-hidden="true"></span>
          </div>
        </div>
      </div>

      <div ref="resultsRef" class="library-results">
        <div v-if="!isSearchIdle" class="library-results__bar">
          <p aria-live="polite">
            <span class="library-results__scope">{{ scopeLabel }}</span>
            <span class="library-results__divider" aria-hidden="true"></span>
            <span>
              共
              <strong>{{ loading ? '—' : (works?.total ?? 0) }}</strong>
              部
            </span>
            <span v-if="state.keyword" class="library-results__keyword">
              · 关键词「{{ state.keyword }}」
            </span>
          </p>
          <button
            v-if="hasActiveFilters"
            class="clear-filters"
            type="button"
            @click="clearFilters"
          >
            <AppIcon name="close" :size="13" />
            清除全部筛选
          </button>
        </div>

        <div v-if="loading && !isSearchIdle" class="work-grid" aria-hidden="true">
          <div v-for="placeholder in 8" :key="placeholder" class="card-skeleton">
            <div class="skeleton card-skeleton__poster"></div>
            <div class="skeleton card-skeleton__line card-skeleton__line--short"></div>
            <div class="skeleton card-skeleton__line card-skeleton__line--title"></div>
            <div class="skeleton card-skeleton__line"></div>
          </div>
        </div>

        <div v-else-if="error" class="library-state library-state--error" role="alert">
          <span class="library-state__eyebrow">Lost at sea</span>
          <h2>故事没能靠岸。</h2>
          <p>可能是海上的雾太大了，请再试一次。</p>
          <button class="btn btn--primary" type="button" @click="loadWorks">
            重新加载
            <AppIcon name="arrow-right" :size="16" />
          </button>
        </div>

        <div v-else-if="works && works.items.length" class="work-grid">
          <WorkCard
            v-for="(work, index) in works.items"
            :key="work.slug"
            v-reveal="(index % 4) * 70"
            :work="work"
            :eager="index < 4"
          />
        </div>

        <div v-else-if="isSearchIdle" class="library-state">
          <span class="library-state__mark" aria-hidden="true">
            <AppIcon name="search" :size="28" />
          </span>
          <span class="library-state__eyebrow">Search the tide</span>
          <h2>今晚想看什么？</h2>
          <p>在上方输入片名、作者或导演，开始寻找。</p>
        </div>

        <div v-else class="library-state">
          <span class="library-state__mark" aria-hidden="true">
            <AppIcon name="search" :size="28" />
          </span>
          <span class="library-state__eyebrow">Nothing here yet</span>
          <h2>这片海域暂时没有故事。</h2>
          <p>换个关键词，或者换一种媒介看看。</p>
          <div class="library-state__actions">
            <button
              v-if="state.page > 1"
              class="btn btn--primary"
              type="button"
              @click="goToPage(1)"
            >
              回到第一页
              <AppIcon name="arrow-right" :size="16" />
            </button>
            <button v-else class="btn btn--primary" type="button" @click="clearFilters">
              清除全部筛选
              <AppIcon name="arrow-right" :size="16" />
            </button>
            <RouterLink class="btn btn--ghost" to="/">回到首页</RouterLink>
          </div>
        </div>

        <nav
          v-if="!loading && !error && totalPages > 1"
          class="pagination"
          aria-label="分页"
        >
          <button
            class="pagination__arrow"
            type="button"
            :disabled="state.page <= 1"
            aria-label="上一页"
            @click="goToPage(state.page - 1)"
          >
            <AppIcon name="chevron-left" :size="17" />
          </button>

          <template v-for="(item, index) in pageNumbers" :key="typeof item === 'number' ? item : `gap-${index}`">
            <span v-if="item === 'ellipsis'" class="pagination__ellipsis" aria-hidden="true">…</span>
            <button
              v-else
              class="pagination__page"
              :class="{ 'is-active': item === state.page }"
              type="button"
              :aria-current="item === state.page ? 'page' : undefined"
              :aria-label="`第 ${item} 页`"
              @click="goToPage(item)"
            >
              {{ item }}
            </button>
          </template>

          <button
            class="pagination__arrow"
            type="button"
            :disabled="state.page >= totalPages"
            aria-label="下一页"
            @click="goToPage(state.page + 1)"
          >
            <AppIcon name="chevron-right" :size="17" />
          </button>

          <span class="pagination__info">第 {{ state.page }} / {{ totalPages }} 页</span>
        </nav>
      </div>
    </section>
  </div>
</template>

<style scoped>
.browse {
  overflow: clip;
}

/* ============================== HEAD ============================== */

.library-head {
  position: relative;
  overflow: hidden;
  padding-block: clamp(28px, 3.6vw, 44px) 0;
  border-bottom: 1px solid var(--line);
  background: var(--surface);
}

.library-head .container {
  position: relative;
  z-index: 1;
}

.library-head__eyebrow {
  color: var(--paper-faint);
}

.library-head__row {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 32px;
  margin-top: 14px;
}

.library-head__copy {
  min-width: 0;
}

.library-head__copy h1 {
  font-size: clamp(32px, 4.2vw, 52px);
  font-weight: 650;
  line-height: 1.18;
  letter-spacing: -0.015em;
}

.library-head__copy h1 span {
  color: var(--tone, var(--accent));
}

.library-head__copy p {
  max-width: 500px;
  margin-top: 14px;
  color: var(--paper-muted);
  font-size: 14px;
  line-height: 1.75;
}

.library-head__count {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  padding-bottom: 4px;
}

.library-head__count-num {
  color: var(--tone, var(--paper-bright));
  font-family: var(--font-mono);
  font-size: clamp(36px, 4vw, 52px);
  font-weight: 500;
  font-style: normal;
  line-height: 0.95;
}

.library-head__count-label {
  color: var(--paper-muted);
  font-size: 11px;
  letter-spacing: 0.04em;
}

.library-head__count-rule {
  width: 44px;
  height: 1px;
  margin-block: 10px 8px;
  background: var(--line-strong);
}

.library-head__count-en {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-style: normal;
  letter-spacing: 0.06em;
}

/* search */

.library-search {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 44px;
  margin-top: clamp(20px, 2.6vw, 28px);
  padding: 0 6px 0 12px;
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-sm);
  background: var(--surface);
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.library-search:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.library-search__icon {
  flex: 0 0 auto;
  color: var(--paper-faint);
}

.library-search__input {
  flex: 1;
  min-width: 0;
  height: 100%;
  padding: 0;
  border: 0;
  outline: none;
  color: var(--paper);
  background: transparent;
  font-family: var(--font-body);
  font-size: 14px;
  letter-spacing: 0;
}

.library-search__input::placeholder {
  color: var(--paper-faint);
}

.library-search__input::-webkit-search-cancel-button,
.library-search__input::-webkit-search-decoration {
  display: none;
  -webkit-appearance: none;
}

.library-search__clear {
  display: grid;
  flex: 0 0 auto;
  width: 26px;
  height: 26px;
  place-items: center;
  border-radius: 4px;
  color: var(--paper-muted);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.library-search__clear:hover {
  color: var(--paper);
  background: var(--surface-hover);
}

.library-search__submit {
  flex: 0 0 auto;
  height: 32px;
  padding: 0 14px;
  border-radius: 4px;
  color: #ffffff;
  background: var(--accent);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0;
  transition: background-color var(--duration-fast) var(--ease-soft);
}

.library-search__submit:hover {
  background: var(--accent-deep);
}

/* tabs */

.library-tabs {
  display: flex;
  gap: clamp(16px, 2.2vw, 28px);
  margin-top: 16px;
  overflow-x: auto;
  border-bottom: 1px solid var(--line);
  scrollbar-width: none;
}

.library-tabs::-webkit-scrollbar {
  display: none;
}

.library-tab {
  position: relative;
  display: inline-flex;
  flex: 0 0 auto;
  align-items: baseline;
  gap: 5px;
  padding: 12px 0 13px;
  color: var(--paper-muted);
  transition: color var(--duration-fast) var(--ease-soft);
}

.library-tab__label {
  font-family: var(--font-display);
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0;
  line-height: 1.2;
}

.library-tab__en {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-style: normal;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  transition: color var(--duration-fast) var(--ease-soft);
}

.library-tab::after {
  position: absolute;
  right: 0;
  bottom: -1px;
  left: 0;
  height: 2px;
  background: var(--tab-tone, var(--accent));
  content: '';
  transform: scaleX(0);
  transform-origin: left center;
  transition: transform var(--duration-fast) var(--ease-out);
}

.library-tab:hover {
  color: var(--paper-bright);
}

.library-tab.is-active {
  color: var(--paper-bright);
}

.library-tab.is-active .library-tab__en {
  color: var(--tab-tone, var(--accent));
}

.library-tab.is-active::after,
.library-tab:hover::after {
  transform: scaleX(1);
}

/* ============================== BODY / FILTERS ============================== */

.library-body {
  padding-block: 22px var(--section-gap);
}

.library-body__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 24px;
  padding-bottom: 18px;
}

.genre-filter {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 12px 18px;
  min-width: 0;
}

.filter-label,
.sort-control > label {
  flex: 0 0 auto;
  padding-top: 8px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.04em;
  line-height: 1.4;
  text-transform: uppercase;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.chip {
  min-height: 30px;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 12px;
  letter-spacing: 0;
  line-height: 1;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft);
}

.chip:hover {
  border-color: var(--line-strong);
  color: var(--paper-bright);
  background: var(--surface-hover);
}

.chip.is-active {
  border-color: var(--accent-tint);
  color: var(--accent);
  background: var(--accent-soft);
}

.sort-control {
  display: flex;
  flex: 0 0 auto;
  align-items: flex-start;
  gap: 12px;
}

.sort-control__select {
  position: relative;
}

.sort-control select {
  height: 30px;
  padding: 0 28px 0 10px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  outline: none;
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 12px;
  letter-spacing: 0;
  cursor: pointer;
  appearance: none;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    color var(--duration-fast) var(--ease-soft);
}

.sort-control select:hover,
.sort-control select:focus-visible {
  border-color: var(--line-strong);
  color: var(--paper-bright);
}

.sort-control select option {
  color: var(--paper);
  background: var(--surface);
}

.sort-control__select span {
  position: absolute;
  top: 50%;
  right: 11px;
  width: 6px;
  height: 6px;
  border-right: 1px solid currentColor;
  border-bottom: 1px solid currentColor;
  color: var(--paper-muted);
  pointer-events: none;
  transform: translateY(-70%) rotate(45deg);
}

/* ============================== RESULTS ============================== */

.library-results {
  scroll-margin-top: calc(var(--header-height) + 22px);
}

.library-results__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 18px;
  color: var(--paper-faint);
  font-size: 11px;
  letter-spacing: 0;
}

.library-results__bar p {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 9px;
}

.library-results__scope {
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0;
}

.library-results__divider {
  width: 16px;
  height: 1px;
  background: var(--line-strong);
}

.library-results__bar strong {
  color: var(--paper-bright);
  font-family: var(--font-mono);
  font-size: 13px;
  font-style: normal;
  font-weight: 600;
}

.library-results__keyword {
  color: var(--accent);
}

.clear-filters {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--paper-muted);
  font-size: 11px;
  white-space: nowrap;
  transition: color var(--duration-fast) var(--ease-soft);
}

.clear-filters:hover {
  color: var(--accent);
}

.work-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 20px clamp(14px, 1.6vw, 20px);
}

/* skeleton cards */

.card-skeleton__poster {
  aspect-ratio: 2 / 3;
  border-radius: var(--radius-sm);
}

.card-skeleton__line {
  width: 46%;
  height: 10px;
  margin-top: 12px;
}

.card-skeleton__line--short {
  width: 32%;
  margin-top: 12px;
}

.card-skeleton__line--title {
  width: 74%;
  height: 18px;
  margin-top: 10px;
  border-radius: 4px;
}

/* states */

.library-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 360px;
  padding: 48px 20px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
  text-align: center;
}

.library-state__mark {
  display: grid;
  width: 56px;
  height: 56px;
  margin-bottom: 16px;
  place-items: center;
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-md);
  color: var(--accent);
  background: var(--accent-soft);
}

.library-state__eyebrow {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  font-style: normal;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.library-state h2 {
  margin-top: 10px;
  font-size: clamp(22px, 2.6vw, 30px);
}

.library-state p {
  max-width: 460px;
  margin-top: 10px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.75;
}

.library-state__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 22px;
}

.library-state--error .library-state__eyebrow {
  color: var(--accent-bright);
}

.library-state--error .btn {
  margin-top: 28px;
}

/* pagination */

.pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin-top: clamp(32px, 4vw, 48px);
}

.pagination__arrow,
.pagination__page {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-soft);
  background: var(--surface);
  font-family: var(--font-mono);
  font-size: 12px;
  line-height: 1;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.pagination__arrow:hover:not(:disabled),
.pagination__page:hover {
  border-color: var(--line-strong);
  color: var(--paper-bright);
  background: var(--surface-hover);
}

.pagination__arrow:disabled {
  cursor: not-allowed;
  opacity: 0.35;
}

.pagination__page.is-active {
  border-color: var(--accent);
  color: #ffffff;
  background: var(--accent);
}

.pagination__ellipsis {
  width: 20px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  text-align: center;
}

.pagination__info {
  margin-left: 8px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0;
}

/* ============================== RESPONSIVE ============================== */

@media (max-width: 1100px) {
  .library-head__row {
    align-items: flex-start;
  }

  .library-head__count {
    display: none;
  }

  .library-head__copy h1 {
    font-size: clamp(30px, 6vw, 44px);
  }
}

@media (max-width: 1020px) {
  .work-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 880px) {
  .library-body__top {
    flex-direction: column;
    gap: 20px;
  }

  .sort-control {
    align-self: flex-start;
  }

  .genre-filter {
    width: 100%;
  }
}

@media (max-width: 760px) {
  .library-head__copy h1 {
    font-size: clamp(28px, 7vw, 38px);
  }

  .work-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 16px 12px;
  }

  .library-search {
    height: 44px;
    padding-left: 12px;
    gap: 8px;
  }

  .library-search__input {
    font-size: 13px;
  }

  .library-search__submit {
    height: 32px;
    padding-inline: 12px;
    font-size: 11px;
  }
}

@media (max-width: 560px) {
  .library-tabs {
    gap: 18px;
  }

  .library-results__bar {
    align-items: flex-start;
    flex-direction: column;
    gap: 9px;
    margin-bottom: 20px;
  }

  .filter-label,
  .sort-control > label {
    width: 100%;
    padding-top: 0;
  }

  .genre-filter,
  .sort-control {
    gap: 8px 12px;
  }

  .chips {
    flex-wrap: nowrap;
    max-width: 100%;
    overflow-x: auto;
    padding-bottom: 2px;
    scrollbar-width: none;
  }

  .chips::-webkit-scrollbar {
    display: none;
  }

  .chip {
    flex: 0 0 auto;
  }

  .sort-control {
    width: 100%;
    flex-direction: column;
    align-items: stretch;
    gap: 8px;
  }

  .sort-control__select {
    flex: 1;
    width: 100%;
  }

  .sort-control select {
    width: 100%;
  }

  .library-search__submit {
    display: none;
  }

  .library-search {
    padding-right: 14px;
  }

  .pagination__info {
    width: 100%;
    margin: 8px 0 0;
    text-align: center;
  }

  .library-state {
    min-height: 320px;
    padding: 38px 18px;
  }
}
</style>
