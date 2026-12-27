<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { getGalleryCategories, getGalleryImages } from '@/api/gallery'
import { deleteGalleryImage, uploadGalleryImage } from '@/api/galleryAdmin'
import { getApiErrorMessage } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'
import GalleryLightbox from '@/components/GalleryLightbox.vue'
import GalleryMasonry from '@/components/GalleryMasonry.vue'
import { useAuthStore } from '@/stores/auth'
import type { PageResult } from '@/types/content'
import type { GalleryCategory, GalleryImage, GalleryOrientation, GallerySort } from '@/types/gallery'

const PAGE_SIZE = 48

const ORIENTATION_OPTIONS: { value?: GalleryOrientation; label: string }[] = [
  { value: undefined, label: '全部' },
  { value: 'landscape', label: '横幅' },
  { value: 'portrait', label: '竖幅' },
  { value: 'square', label: '方图' },
]

const SORT_OPTIONS: { value: GallerySort; label: string }[] = [
  { value: 'curated', label: '策展顺序' },
  { value: 'latest', label: '最近入藏' },
  { value: 'title', label: '标题 A—Z' },
]

const ORIENTATION_VALUES: GalleryOrientation[] = ['landscape', 'portrait', 'square']

interface GalleryState {
  category?: string
  orientation?: GalleryOrientation
  keyword?: string
  sort: GallerySort
}

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

function queryValue(value: unknown): string {
  if (Array.isArray(value)) {
    return String(value[0] ?? '')
  }
  return value == null ? '' : String(value)
}

function parseOrientation(value: string): GalleryOrientation | undefined {
  const normalized = value.toLowerCase()
  return ORIENTATION_VALUES.find((item) => item === normalized)
}

function parseSort(value: string): GallerySort {
  return SORT_OPTIONS.some((option) => option.value === value)
    ? (value as GallerySort)
    : 'curated'
}

const state = computed<GalleryState>(() => ({
  category: queryValue(route.query.category).trim() || undefined,
  orientation: parseOrientation(queryValue(route.query.orientation).trim()),
  keyword: queryValue(route.query.keyword).trim() || undefined,
  sort: parseSort(queryValue(route.query.sort).trim()),
}))

const filterKey = computed(() =>
  [state.value.category ?? '', state.value.orientation ?? '', state.value.keyword ?? '', state.value.sort].join('|'),
)

const categories = ref<GalleryCategory[]>([])
const images = ref<GalleryImage[]>([])
const total = ref(0)
const page = ref(1)
const totalPages = ref(0)
const loading = ref(true)
const loadingMore = ref(false)
const loadMoreError = ref(false)
const error = ref(false)

const keywordInput = ref(queryValue(route.query.keyword).trim())
const searchInput = ref<HTMLInputElement | null>(null)
const collectionRef = ref<HTMLElement | null>(null)
const loadSentinel = ref<HTMLElement | null>(null)

const heroPool = ref<GalleryImage[]>([])
const lightboxOpen = ref(false)
const lightboxImages = ref<GalleryImage[]>([])
const lightboxStartIndex = ref(0)

const canManage = computed(() => auth.isAdmin)
const manageMode = ref(false)
const uploadInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const uploadTotal = ref(0)
const uploadDone = ref(0)
const uploadCurrent = ref('')
const adminMessage = ref('')
const adminError = ref('')
const deleteTarget = ref<GalleryImage | null>(null)
const deleting = ref(false)
const deleteError = ref('')
const deleteCancel = ref<HTMLButtonElement | null>(null)

let keywordTimer: ReturnType<typeof setTimeout> | undefined
let requestId = 0
let categoriesRequest: Promise<void> | null = null
let loadObserver: IntersectionObserver | null = null

const activeCategory = computed(
  () => categories.value.find((category) => category.slug === state.value.category) ?? null,
)

const activeCategoryDescription = computed(
  () =>
    activeCategory.value?.description ??
    `${categories.value.length || '几'} 间色彩展室，把同一份喜欢按颜色收好。挑一间，慢慢看。`,
)

const collectionTotal = computed(() =>
  categories.value.reduce((sum, category) => sum + category.total, 0),
)

const collectionCountText = computed(() =>
  collectionTotal.value ? String(collectionTotal.value).padStart(2, '0') : '—',
)

const categoryCountText = computed(() =>
  categories.value.length ? String(categories.value.length).padStart(2, '0') : '—',
)

const hasActiveFilters = computed(
  () =>
    Boolean(state.value.category) ||
    Boolean(state.value.orientation) ||
    Boolean(state.value.keyword) ||
    state.value.sort !== 'curated',
)

const displayedPercent = computed(() =>
  total.value ? Math.min(100, Math.round((images.value.length / total.value) * 100)) : 0,
)

const heroTiles = computed<GalleryImage[]>(() => {
  const pool = heroPool.value
  if (!pool.length) return []
  const lead = pool.find((item) => item.orientation === 'portrait') ?? pool[0]
  const secondary =
    pool.find((item) => item.id !== lead.id && item.orientation === 'landscape') ??
    pool.find((item) => item.id !== lead.id)
  const tertiary =
    pool.find(
      (item) => item.id !== lead.id && item.id !== secondary?.id && item.orientation === 'square',
    ) ?? pool.find((item) => item.id !== lead.id && item.id !== secondary?.id)
  return [lead, secondary, tertiary].filter((item): item is GalleryImage => Boolean(item)).slice(0, 3)
})

function orientationLabel(value?: GalleryOrientation): string {
  return ORIENTATION_OPTIONS.find((option) => option.value === value)?.label ?? '全部'
}

function buildQuery(next: GalleryState): Record<string, string> {
  const query: Record<string, string> = {}
  if (next.category) query.category = next.category
  if (next.orientation) query.orientation = next.orientation
  if (next.keyword) query.keyword = next.keyword
  if (next.sort !== 'curated') query.sort = next.sort
  return query
}

function navigate(
  patch: Partial<GalleryState>,
  mode: 'push' | 'replace' = 'push',
): Promise<unknown> {
  const next: GalleryState = { ...state.value, ...patch }
  const target = { name: 'gallery', query: buildQuery(next) }
  return mode === 'push' ? router.push(target) : router.replace(target)
}

function currentKeywordInput(): string | undefined {
  return keywordInput.value.trim() || undefined
}

function clearTimer(): void {
  if (keywordTimer) {
    clearTimeout(keywordTimer)
    keywordTimer = undefined
  }
}

function applySearchNow(): void {
  clearTimer()
  const keyword = currentKeywordInput()
  if (keyword === (state.value.keyword ?? undefined)) return
  void navigate({ keyword }, 'replace')
}

function onSearchInput(): void {
  clearTimer()
  keywordTimer = setTimeout(applySearchNow, 320)
}

function clearKeyword(): void {
  clearTimer()
  keywordInput.value = ''
  if (state.value.keyword) {
    void navigate({ keyword: undefined }, 'replace')
  }
  searchInput.value?.focus()
}

function selectCategory(slug?: string): void {
  clearTimer()
  if ((state.value.category ?? undefined) === slug) return
  void navigate({ category: slug, keyword: currentKeywordInput() })
}

function selectOrientation(value?: GalleryOrientation): void {
  clearTimer()
  if (state.value.orientation === value) return
  void navigate({ orientation: value, keyword: currentKeywordInput() })
}

function onSortChange(event: Event): void {
  clearTimer()
  const raw = (event.target as HTMLSelectElement).value
  const sort = parseSort(raw)
  if (sort === state.value.sort) return
  void navigate({ sort, keyword: currentKeywordInput() })
}

function clearFilters(): void {
  clearTimer()
  keywordInput.value = ''
  void navigate(
    { category: undefined, orientation: undefined, keyword: undefined, sort: 'curated' },
    'replace',
  )
}

function scrollToCollection(): void {
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  collectionRef.value?.scrollIntoView({
    behavior: reduceMotion ? 'auto' : 'smooth',
    block: 'start',
  })
}

function openLightbox(list: GalleryImage[], index: number): void {
  if (!list[index]) return
  lightboxImages.value = list
  lightboxStartIndex.value = index
  lightboxOpen.value = true
}

function openImage(index: number): void {
  openLightbox(images.value, index)
}

function openHero(index: number): void {
  openLightbox(heroTiles.value, index)
}

function closeLightbox(): void {
  if (lightboxOpen.value) {
    lightboxOpen.value = false
  }
}

function surpriseMe(): void {
  if (!images.value.length) return
  openImage(Math.floor(Math.random() * images.value.length))
}

function ensureCategories(): Promise<void> {
  if (!categoriesRequest) {
    categoriesRequest = getGalleryCategories()
      .then((list) => {
        categories.value = list
      })
      .catch((loadError) => {
        console.error('Failed to load gallery rooms', loadError)
        categoriesRequest = null
      })
  }
  return categoriesRequest
}

async function fetchPage(targetPage: number, replace: boolean, id: number): Promise<void> {
  const result: PageResult<GalleryImage> = await getGalleryImages({
    ...state.value,
    page: targetPage,
    size: PAGE_SIZE,
  })
  if (id !== requestId) return
  images.value = replace ? result.items : [...images.value, ...result.items]
  page.value = targetPage
  total.value = result.total
  totalPages.value = result.totalPages
}

async function loadFirst(): Promise<void> {
  const id = ++requestId
  loading.value = true
  error.value = false
  loadingMore.value = false
  loadMoreError.value = false
  images.value = []
  total.value = 0
  page.value = 1
  totalPages.value = 0
  closeLightbox()

  try {
    await ensureCategories()
    if (id !== requestId) return

    const currentCategory = state.value.category
    if (
      currentCategory &&
      categories.value.length > 0 &&
      !categories.value.some((category) => category.slug === currentCategory)
    ) {
      void navigate({ category: undefined }, 'replace')
      return
    }

    await fetchPage(1, true, id)
  } catch (loadError) {
    if (id !== requestId) return
    console.error('Failed to load gallery', loadError)
    error.value = true
  } finally {
    if (id === requestId) {
      loading.value = false
    }
  }
}

function retryLoad(): void {
  void loadFirst()
}

async function loadMore(): Promise<void> {
  if (loading.value || loadingMore.value || page.value >= totalPages.value) return
  const id = ++requestId
  loadingMore.value = true
  loadMoreError.value = false
  try {
    await fetchPage(page.value + 1, false, id)
  } catch (loadError) {
    if (id !== requestId) return
    console.error('Failed to load more gallery works', loadError)
    loadMoreError.value = true
  } finally {
    if (id === requestId) {
      loadingMore.value = false
    }
  }
}

watch(loadSentinel, (element, previous) => {
  if (previous && loadObserver) {
    loadObserver.unobserve(previous)
  }
  if (!element || typeof IntersectionObserver === 'undefined') return
  if (!loadObserver) {
    loadObserver = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting) && !loadMoreError.value) {
          void loadMore()
        }
      },
      { rootMargin: '900px 0px' },
    )
  }
  loadObserver.observe(element)
})

async function loadHero(): Promise<void> {
  try {
    const result = await getGalleryImages({ featured: true, sort: 'curated', page: 1, size: 12 })
    heroPool.value = result.items
  } catch (loadError) {
    console.error('Failed to load featured gallery works', loadError)
  }
}

/* ---------- admin gallery management (UI shown only when server says ADMIN) ---------- */

function triggerUpload(): void {
  if (uploading.value || !canManage.value) return
  adminMessage.value = ''
  adminError.value = ''
  uploadInput.value?.click()
}

function isImageFile(file: File): boolean {
  return (
    /^image\/(jpeg|png|gif|webp)$/i.test(file.type) ||
    /\.(jpe?g|png|gif|webp)$/i.test(file.name)
  )
}

async function refreshGalleryAfterMutation(revealTop: boolean): Promise<void> {
  categoriesRequest = null
  const defaultView =
    !state.value.category &&
    !state.value.orientation &&
    !state.value.keyword &&
    state.value.sort === 'curated'
  if (!defaultView) {
    clearTimer()
    keywordInput.value = ''
    await navigate(
      { category: undefined, orientation: undefined, keyword: undefined, sort: 'curated' },
      'replace',
    )
  }
  await loadFirst()
  if (revealTop) {
    await nextTick()
    scrollToCollection()
  }
}

async function onUploadPicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const picked = Array.from(input.files ?? [])
  input.value = ''
  if (!picked.length || !canManage.value) return
  adminMessage.value = ''
  adminError.value = ''
  const valid = picked.filter(isImageFile)
  const skipped = picked.length - valid.length
  if (!valid.length) {
    adminError.value = '请选择 JPG、PNG、GIF 或 WebP 图片'
    return
  }
  uploading.value = true
  uploadTotal.value = valid.length
  uploadDone.value = 0
  const failures: string[] = []
  let ok = 0
  try {
    for (const file of valid) {
      uploadCurrent.value = file.name
      if (file.size > 40 * 1024 * 1024) {
        failures.push(`${file.name}：超过 40MB`)
      } else {
        try {
          await uploadGalleryImage(file)
          ok++
        } catch (uploadError) {
          failures.push(`${file.name}：${getApiErrorMessage(uploadError, '添加失败')}`)
        }
      }
      uploadDone.value++
    }
  } finally {
    uploading.value = false
    uploadCurrent.value = ''
  }
  if (skipped > 0) {
    failures.unshift(`已跳过 ${skipped} 个非图片文件`)
  }
  adminMessage.value = ok > 0 ? `已添加 ${ok} 幅图片` : ''
  adminError.value = failures.join('；')
  if (ok > 0) {
    await refreshGalleryAfterMutation(false)
  }
}

function toggleManageMode(): void {
  if (uploading.value) return
  manageMode.value = !manageMode.value
  if (manageMode.value) {
    closeLightbox()
  }
}

function requestDelete(index: number): void {
  if (!canManage.value) return
  const target = images.value[index]
  if (!target) return
  deleteError.value = ''
  deleteTarget.value = target
  void nextTick(() => deleteCancel.value?.focus())
}

function cancelDelete(): void {
  if (deleting.value) return
  deleteTarget.value = null
  deleteError.value = ''
}

async function confirmDelete(): Promise<void> {
  if (!deleteTarget.value || deleting.value || !canManage.value) return
  const target = deleteTarget.value
  deleting.value = true
  deleteError.value = ''
  try {
    await deleteGalleryImage(target.slug)
    deleteTarget.value = null
    adminError.value = ''
    adminMessage.value = `已删除《${target.title}》`
    await refreshGalleryAfterMutation(true)
  } catch (removeError) {
    deleteError.value = getApiErrorMessage(removeError, '删除失败，请稍后再试')
  } finally {
    deleting.value = false
  }
}

watch(
  [canManage, () => queryValue(route.query.manage)],
  ([allowed, requestedManage]) => {
    if (!allowed) {
      manageMode.value = false
      deleteTarget.value = null
      adminMessage.value = ''
      adminError.value = ''
      return
    }
    if (requestedManage === '1') {
      manageMode.value = true
    }
  },
  { immediate: true },
)

watch(
  filterKey,
  () => {
    void loadFirst()
  },
  { immediate: true },
)

watch(
  () => state.value.keyword,
  (value) => {
    const next = value ?? ''
    if (keywordInput.value.trim() !== next) {
      keywordInput.value = next
    }
  },
)

onMounted(() => {
  void loadHero()
  void nextTick(() => {
    if (route.query.focus === 'search') {
      searchInput.value?.focus()
    }
  })
})

onBeforeUnmount(() => {
  clearTimer()
  loadObserver?.disconnect()
  loadObserver = null
})
</script>

<template>
  <div class="gallery-view">
    <!-- ============================== HERO ============================== -->
    <section class="gallery-hero" aria-labelledby="gallery-hero-title">
      <div class="gallery-hero__grain" aria-hidden="true"></div>
      <div class="gallery-hero__inner container">
        <div class="gallery-hero__copy">
          <p class="eyebrow gallery-hero__eyebrow">
            <span class="gallery-hero__eyebrow-main">GALLERY</span>
            <span class="gallery-hero__rule" aria-hidden="true"></span>
            <span>月海图像志</span>
            <span class="gallery-hero__issue">SHAFT</span>
          </p>

          <h1 id="gallery-hero-title" class="gallery-hero__title">
            给眼睛，<br />
            <span>一片海。</span>
          </h1>

          <p class="gallery-hero__lede">
            从一张画、一束光，到舍不得移开的目光。<br />
            这里收着本地图库 shaft 的每一幅喜欢，按主色分室，慢慢翻看。
          </p>

          <div class="gallery-hero__actions">
            <button
              class="btn btn--primary gallery-hero__enter"
              type="button"
              @click="scrollToCollection"
            >
              开始漫游
              <AppIcon name="chevron-down" :size="16" />
            </button>
            <button
              class="btn btn--ghost gallery-hero__surprise"
              type="button"
              :disabled="!images.length || loading"
              @click="surpriseMe"
            >
              随机看一幅
              <AppIcon name="spark" :size="15" />
            </button>
          </div>

          <dl class="gallery-hero__stats">
            <div>
              <dt>馆藏作品</dt>
              <dd>{{ collectionCountText }}<small>幅</small></dd>
            </div>
            <div>
              <dt>色彩展室</dt>
              <dd>{{ categoryCountText }}<small>间</small></dd>
            </div>
            <div>
              <dt>画幅</dt>
              <dd>03<small>种</small></dd>
            </div>
          </dl>
        </div>

        <div class="gallery-hero__mosaic" aria-label="随手陈列的三幅藏品">
          <template v-if="heroTiles.length">
            <button
              v-for="(tile, index) in heroTiles"
              :key="tile.slug"
              type="button"
              class="gallery-print"
              :class="`gallery-print--${index + 1}`"
              :style="{ '--print-tone': tile.category.tone, '--print-tint': tile.category.tint }"
              :aria-label="`查看藏品《${tile.title}》`"
              @click="openHero(index)"
            >
              <span class="gallery-print__paper">
                <span
                  class="gallery-print__media"
                  :style="{ aspectRatio: `${tile.width} / ${tile.height}` }"
                >
                  <img
                    :src="tile.imageUrl"
                    :width="tile.width"
                    :height="tile.height"
                    :alt="tile.title"
                    loading="eager"
                    decoding="async"
                    draggable="false"
                  />
                </span>
                <span class="gallery-print__caption">
                  <span class="gallery-print__index">N° {{ String(index + 1).padStart(2, '0') }}</span>
                  <span class="gallery-print__title">{{ tile.title }}</span>
                  <span class="gallery-print__cat">{{ tile.category.label }}</span>
                </span>
              </span>
            </button>
          </template>
          <template v-else>
            <span class="skeleton gallery-print__skeleton gallery-print__skeleton--1"></span>
            <span class="skeleton gallery-print__skeleton gallery-print__skeleton--2"></span>
            <span class="skeleton gallery-print__skeleton gallery-print__skeleton--3"></span>
          </template>

          <span class="gallery-hero__stamp" aria-hidden="true">
            <strong>月海</strong>
            <small>SHAFT<br />ARCHIVE</small>
            <i>2026</i>
          </span>
        </div>
      </div>
    </section>

    <!-- ============================== COLLECTION ============================== -->
    <section
      id="gallery-collection"
      ref="collectionRef"
      class="gallery-collection"
      aria-labelledby="gallery-collection-title"
    >
      <div class="container">
        <header v-reveal class="gallery-collection__head">
          <div class="gallery-collection__heading">
            <p class="eyebrow gallery-collection__eyebrow">
              <span class="gallery-collection__index">01</span>
              <span class="gallery-collection__rule" aria-hidden="true"></span>
              <span>Rooms / 色彩展室</span>
            </p>
            <h2 id="gallery-collection-title" class="gallery-collection__title">
              循着一抹颜色，<span>走进另一间。</span>
            </h2>
          </div>
          <p class="gallery-collection__desc">{{ activeCategoryDescription }}</p>
        </header>

        <div
          v-reveal="50"
          class="gallery-rooms"
          role="group"
          aria-label="按色彩展室筛选"
        >
          <button
            class="gallery-room"
            :class="{ 'is-active': !state.category }"
            type="button"
            :aria-pressed="!state.category"
            :style="{ '--room-tone': 'var(--accent)', '--room-tint': 'var(--accent-soft)' }"
            @click="selectCategory(undefined)"
          >
            <span class="gallery-room__top">
              <span class="gallery-room__en">ALL WORKS</span>
              <span class="gallery-room__no">00</span>
            </span>
            <span class="gallery-room__name">全部藏品</span>
            <span class="gallery-room__foot">
              <span>{{ collectionCountText }} 幅藏品</span>
              <AppIcon name="arrow-up-right" :size="13" />
            </span>
          </button>

          <button
            v-for="(category, index) in categories"
            :key="category.slug"
            class="gallery-room"
            :class="{ 'is-active': state.category === category.slug }"
            type="button"
            :aria-pressed="state.category === category.slug"
            :style="{ '--room-tone': category.tone, '--room-tint': category.tint }"
            @click="selectCategory(category.slug)"
          >
            <span class="gallery-room__top">
              <span class="gallery-room__en">{{ category.englishLabel }}</span>
              <span class="gallery-room__no">{{ String(index + 1).padStart(2, '0') }}</span>
            </span>
            <span class="gallery-room__name">{{ category.label }}</span>
            <span class="gallery-room__foot">
              <span>{{ String(category.total).padStart(2, '0') }} 幅藏品</span>
              <AppIcon name="arrow-up-right" :size="13" />
            </span>
          </button>
        </div>

        <div class="gallery-toolbar">
          <form class="gallery-search" role="search" @submit.prevent="applySearchNow">
            <AppIcon class="gallery-search__icon" name="search" :size="18" />
            <label class="visually-hidden" for="gallery-search-input">搜索图片</label>
            <input
              id="gallery-search-input"
              ref="searchInput"
              v-model="keywordInput"
              type="search"
              autocomplete="off"
              maxlength="80"
              placeholder="搜索标题、原文件名或编号…"
              @input="onSearchInput"
            />
            <button
              v-if="keywordInput"
              class="gallery-search__clear"
              type="button"
              aria-label="清空关键词"
              @click="clearKeyword"
            >
              <AppIcon name="close" :size="15" />
            </button>
          </form>

          <div class="gallery-orientations" role="group" aria-label="按画幅筛选">
            <button
              v-for="option in ORIENTATION_OPTIONS"
              :key="option.value ?? 'all'"
              class="gallery-orientation"
              :class="{ 'is-active': state.orientation === option.value }"
              type="button"
              :aria-pressed="state.orientation === option.value"
              @click="selectOrientation(option.value)"
            >
              <span
                v-if="option.value"
                class="gallery-orientation__glyph"
                :class="`gallery-orientation__glyph--${option.value}`"
                aria-hidden="true"
              ></span>
              {{ option.label }}
            </button>
          </div>

          <div class="gallery-sort">
            <label for="gallery-sort-select">排序</label>
            <div class="gallery-sort__control">
              <select id="gallery-sort-select" :value="state.sort" @change="onSortChange">
                <option v-for="option in SORT_OPTIONS" :key="option.value" :value="option.value">
                  {{ option.label }}
                </option>
              </select>
              <AppIcon name="chevron-down" :size="15" />
            </div>
          </div>
        </div>

        <div v-if="canManage" class="gallery-admin" aria-label="管理员图库管理">
          <div class="gallery-admin__intro">
            <span class="gallery-admin__badge">
              <AppIcon name="shield" :size="12" />
              管理员
            </span>
            <p class="gallery-admin__hint">
              {{
                manageMode
                  ? '管理模式已开启：点击图片右上角的删除按钮可移除藏品。'
                  : '你可以直接添加本地图片，或进入管理模式删除藏品。'
              }}
            </p>
          </div>
          <div class="gallery-admin__actions">
            <input
              ref="uploadInput"
              class="visually-hidden"
              type="file"
              accept="image/jpeg,image/png,image/gif,image/webp,.jpg,.jpeg,.png,.gif,.webp"
              multiple
              aria-label="选择要添加到图库的图片"
              @change="onUploadPicked"
            />
            <button
              class="gallery-admin__btn gallery-admin__btn--primary"
              type="button"
              :disabled="uploading"
              @click="triggerUpload"
            >
              <AppIcon name="upload" :size="15" />
              {{ uploading ? `正在添加 ${uploadDone}/${uploadTotal}` : '添加图片' }}
            </button>
            <button
              class="gallery-admin__btn"
              :class="{ 'is-active': manageMode }"
              type="button"
              :aria-pressed="manageMode"
              :disabled="uploading"
              @click="toggleManageMode"
            >
              <AppIcon name="trash" :size="15" />
              {{ manageMode ? '退出管理' : '管理图片' }}
            </button>
          </div>
        </div>

        <p v-if="canManage && uploading" class="gallery-admin__notice gallery-admin__notice--busy" role="status">
          正在处理 <strong>{{ uploadCurrent }}</strong>（{{ uploadDone }}/{{ uploadTotal }}）…
        </p>
        <p v-if="canManage && adminError" class="gallery-admin__notice gallery-admin__notice--error" role="alert">
          {{ adminError }}
        </p>
        <p v-if="canManage && adminMessage" class="gallery-admin__notice gallery-admin__notice--ok" role="status">
          <AppIcon name="check" :size="14" />
          {{ adminMessage }}
        </p>

        <div
          id="gallery-results"
          class="gallery-results"
          :class="{ 'is-loading-more': loadingMore }"
          :aria-busy="loading"
        >
          <template v-if="!loading && !error">
            <div class="gallery-results__bar">
              <p class="gallery-results__summary" role="status" aria-live="polite">
                <strong>{{ String(total).padStart(2, '0') }}</strong>
                <span>幅藏品</span>
                <i aria-hidden="true"></i>
                <span class="gallery-results__scope">
                  {{ activeCategory ? `${activeCategory.label} · ${activeCategory.englishLabel}` : '全部藏品 · ALL WORKS' }}
                </span>
                <span v-if="state.orientation" class="gallery-results__token">
                  {{ orientationLabel(state.orientation) }}
                </span>
                <span v-if="state.keyword" class="gallery-results__token">
                  “{{ state.keyword }}”
                </span>
              </p>
              <button
                v-if="hasActiveFilters"
                class="gallery-results__clear"
                type="button"
                @click="clearFilters"
              >
                清除筛选
                <AppIcon name="close" :size="13" />
              </button>
            </div>

            <div v-if="!images.length" class="gallery-state gallery-state--empty">
              <span class="gallery-state__mark" aria-hidden="true">留白</span>
              <h3>这一格，暂时留白。</h3>
              <p>没有找到符合条件的藏品。换个关键词，或者回到全部藏品看看。</p>
              <button class="btn btn--primary" type="button" @click="clearFilters">
                回到全部藏品
                <AppIcon name="arrow-right" :size="15" />
              </button>
            </div>

            <template v-else>
              <GalleryMasonry
                :images="images"
                :manage="canManage && manageMode"
                @select="openImage"
                @delete="requestDelete"
              />

              <footer class="gallery-more">
                <p class="gallery-more__progress">
                  已展开 <strong>{{ images.length }}</strong> / {{ total }} 幅
                </p>
                <div
                  class="gallery-more__track"
                  role="progressbar"
                  aria-label="已浏览的藏品"
                  :aria-valuemin="0"
                  :aria-valuemax="total"
                  :aria-valuenow="images.length"
                >
                  <span :style="{ width: `${displayedPercent}%` }"></span>
                </div>

                <button
                  v-if="page < totalPages"
                  ref="loadSentinel"
                  class="btn btn--ghost gallery-more__button"
                  type="button"
                  :disabled="loadingMore"
                  @click="loadMore"
                >
                  <template v-if="loadingMore">
                    <span class="gallery-more__spinner" aria-hidden="true"></span>
                    正在展开…
                  </template>
                  <template v-else>
                    继续浏览
                    <AppIcon name="chevron-down" :size="15" />
                  </template>
                </button>
                <p v-else class="gallery-more__end">— 已经看完全部藏品 —</p>

                <p v-if="loadMoreError" class="gallery-more__error" role="alert">
                  这一组没展开成功。
                  <button type="button" @click="loadMore">再试一次</button>
                </p>
              </footer>
            </template>
          </template>

          <template v-else-if="loading">
            <div class="gallery-skeleton" aria-hidden="true">
              <div v-for="item in 10" :key="item" class="gallery-skeleton__item">
                <div class="skeleton gallery-skeleton__image"></div>
                <div class="skeleton gallery-skeleton__line"></div>
                <div class="skeleton gallery-skeleton__line gallery-skeleton__line--short"></div>
              </div>
            </div>
          </template>

          <div v-else class="gallery-state gallery-state--error" role="alert">
            <span class="gallery-state__mark" aria-hidden="true">!</span>
            <h3>画框暂时挂歪了。</h3>
            <p>图库没能加载出来，请稍后再试一次。</p>
            <button class="btn btn--primary" type="button" @click="retryLoad">
              重新加载
              <AppIcon name="arrow-right" :size="15" />
            </button>
          </div>
        </div>
      </div>
    </section>

    <GalleryLightbox
      :open="lightboxOpen"
      :images="lightboxImages"
      :start-index="lightboxStartIndex"
      @close="closeLightbox"
    />

    <Teleport to="body">
      <Transition name="gallery-confirm">
        <div
          v-if="deleteTarget"
          class="gallery-confirm"
          role="presentation"
          @click.self="cancelDelete"
          @keydown.esc="cancelDelete"
        >
          <div
            class="gallery-confirm__panel"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="gallery-delete-title"
            aria-describedby="gallery-delete-desc"
          >
            <span class="gallery-confirm__mark" aria-hidden="true">
              <AppIcon name="trash" :size="20" />
            </span>
            <p class="gallery-confirm__eyebrow">管理员操作 / REMOVE FROM GALLERY</p>
            <h2 id="gallery-delete-title">删除这幅藏品？</h2>
            <p id="gallery-delete-desc" class="gallery-confirm__desc">
              《{{ deleteTarget.title }}》将从图库中移除，缩略图与展示图会一并删除；
              原图会移入回收目录，不会立即永久删除。
            </p>
            <p v-if="deleteError" class="gallery-confirm__error" role="alert">{{ deleteError }}</p>
            <div class="gallery-confirm__actions">
              <button
                ref="deleteCancel"
                class="btn btn--ghost"
                type="button"
                :disabled="deleting"
                @click="cancelDelete"
              >
                取消
              </button>
              <button
                class="gallery-confirm__danger"
                type="button"
                :disabled="deleting"
                @click="confirmDelete"
              >
                <span v-if="deleting" class="gallery-confirm__spinner" aria-hidden="true"></span>
                {{ deleting ? '正在删除…' : '确认删除' }}
              </button>
            </div>
          </div>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<style scoped>
.gallery-view {
  --font-editorial: 'Noto Serif SC Variable', 'Noto Serif SC', 'Source Han Serif SC', 'Songti SC', STSong, SimSun, serif;
  overflow: clip;
}

/* ============================== HERO ============================== */

.gallery-hero {
  position: relative;
  overflow: hidden;
  border-bottom: 1px solid var(--line);
  background:
    radial-gradient(860px 500px at 87% 28%, rgba(243, 227, 208, 0.84) 0%, rgba(243, 227, 208, 0) 68%),
    radial-gradient(620px 430px at 4% 94%, rgba(220, 233, 250, 0.5) 0%, rgba(220, 233, 250, 0) 70%),
    linear-gradient(180deg, #fbfbf9 0%, var(--ink-950) 100%);
}

.gallery-hero__grain {
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(15, 17, 21, 0.09) 0.8px, transparent 0.9px);
  background-size: 21px 21px;
  mask-image: linear-gradient(105deg, transparent 18%, rgba(0, 0, 0, 0.65) 58%, rgba(0, 0, 0, 0.2) 100%);
  opacity: 0.55;
  pointer-events: none;
}

.gallery-hero__inner {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(440px, 0.94fr);
  align-items: center;
  gap: clamp(28px, 4.2vw, 68px);
  padding-top: clamp(46px, 5.8vw, 78px);
  padding-bottom: clamp(52px, 6vw, 84px);
}

.gallery-hero__copy {
  position: relative;
  z-index: 1;
  min-width: 0;
}

.gallery-hero__eyebrow {
  color: var(--paper-muted);
  font-size: 10.5px;
  letter-spacing: 0.08em;
}

.gallery-hero__eyebrow-main {
  color: var(--accent);
  font-weight: 600;
}

.gallery-hero__rule {
  width: 26px;
  height: 1px;
  background: var(--line-strong);
}

.gallery-hero__issue {
  margin-left: 6px;
  padding-left: 12px;
  border-left: 1px solid var(--line-strong);
  color: var(--paper-faint);
  font-size: 9.5px;
  letter-spacing: 0.1em;
}

.gallery-hero__title {
  margin-top: 24px;
  color: var(--paper-bright);
  font-family: var(--font-editorial);
  font-size: clamp(54px, 6.4vw, 92px);
  font-weight: 800;
  letter-spacing: -0.025em;
  line-height: 1.13;
  text-wrap: nowrap;
}

.gallery-hero__title span {
  color: var(--accent);
}

.gallery-hero__lede {
  margin-top: 26px;
  color: var(--paper-muted);
  font-size: 14px;
  line-height: 1.95;
  letter-spacing: 0.01em;
  text-wrap: pretty;
}

.gallery-hero__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 29px;
}

.gallery-hero__actions .btn {
  height: 42px;
  min-height: 42px;
  padding-inline: 18px;
  border-radius: 8px;
  font-size: 13px;
}

.gallery-hero__actions .btn:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}

.gallery-hero__surprise {
  background: rgba(255, 255, 255, 0.72);
  backdrop-filter: blur(8px);
}

.gallery-hero__stats {
  display: flex;
  align-items: stretch;
  gap: clamp(24px, 3vw, 42px);
  max-width: 450px;
  margin: 34px 0 0;
  padding-top: 18px;
  border-top: 1px solid var(--line);
}

.gallery-hero__stats > div {
  min-width: 74px;
}

.gallery-hero__stats dt {
  margin-bottom: 7px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.05em;
  line-height: 1.2;
}

.gallery-hero__stats dd {
  display: flex;
  align-items: baseline;
  gap: 5px;
  margin: 0;
  color: var(--paper-bright);
  font-family: var(--font-latin);
  font-size: 26px;
  font-weight: 650;
  letter-spacing: -0.03em;
  line-height: 1;
}

.gallery-hero__stats small {
  color: var(--paper-faint);
  font-family: var(--font-sans, var(--font-body));
  font-size: 10.5px;
  font-weight: 500;
  letter-spacing: 0.02em;
}

/* ---- scrapbook triptych ---- */

.gallery-hero__mosaic {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(0, 0.92fr);
  grid-template-rows: auto auto;
  align-items: center;
  gap: 12px 20px;
  min-height: 455px;
  padding: 22px 2px 14px 12px;
  isolation: isolate;
}

.gallery-print {
  position: relative;
  display: block;
  width: 100%;
  min-width: 0;
  padding: 0;
  border: 0;
  border-radius: 3px;
  background: none;
  color: inherit;
  text-align: left;
  transition:
    transform 380ms var(--ease-out),
    filter 300ms var(--ease-soft);
}

.gallery-print--1 {
  z-index: 2;
  grid-row: 1 / span 2;
  grid-column: 1;
  justify-self: end;
  width: min(100%, 302px);
  margin-top: 4px;
  transform: rotate(-2.3deg);
}

.gallery-print--2 {
  z-index: 1;
  grid-row: 1;
  grid-column: 2;
  justify-self: start;
  width: 92%;
  margin-top: 6px;
  transform: rotate(2.2deg);
}

.gallery-print--3 {
  z-index: 3;
  grid-row: 2;
  grid-column: 2;
  justify-self: start;
  width: 77%;
  margin-top: 2px;
  margin-left: 12px;
  transform: rotate(-1.4deg);
}

.gallery-print:hover {
  z-index: 5;
  filter: saturate(1.04);
  transform: translateY(-7px) rotate(0deg);
}

.gallery-print:focus-visible {
  z-index: 6;
  outline-offset: 5px;
}

.gallery-print__paper {
  display: flex;
  flex-direction: column;
  padding: 9px 9px 1px;
  border-radius: 2px;
  background: #fffdf9;
  box-shadow:
    0 2px 3px rgba(27, 31, 38, 0.08),
    0 20px 38px rgba(31, 36, 46, 0.17),
    0 0 0 1px rgba(23, 28, 36, 0.05);
  transition: box-shadow 300ms var(--ease-out);
}

.gallery-print:hover .gallery-print__paper {
  box-shadow:
    0 2px 3px rgba(27, 31, 38, 0.08),
    0 28px 48px rgba(31, 36, 46, 0.24),
    0 0 0 1px rgba(23, 28, 36, 0.06);
}

.gallery-print__media {
  display: block;
  width: 100%;
  overflow: hidden;
  background: var(--print-tint);
}

.gallery-print__media img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 800ms var(--ease-out);
}

.gallery-print:hover .gallery-print__media img {
  transform: scale(1.03);
}

.gallery-print__caption {
  display: flex;
  align-items: baseline;
  gap: 4px;
  padding: 9px 2px 9px;
  color: var(--paper-soft);
  white-space: nowrap;
}

.gallery-print__index {
  color: var(--print-tone);
  font-family: var(--font-mono);
  font-size: 8px;
  letter-spacing: 0.055em;
}

.gallery-print__title {
  min-width: 0;
  overflow: hidden;
  color: var(--paper-bright);
  font-family: var(--font-editorial);
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
  text-overflow: ellipsis;
}

.gallery-print--3 .gallery-print__title {
  font-size: 11.5px;
  letter-spacing: 0;
}

.gallery-print__cat {
  margin-left: auto;
  color: var(--paper-faint);
  font-size: 9.5px;
  letter-spacing: 0.03em;
}

.gallery-print__skeleton {
  border-radius: 3px;
  background: #e8e3da;
}

.gallery-print__skeleton--1 {
  grid-row: 1 / span 2;
  grid-column: 1;
  width: 85%;
  height: 400px;
  justify-self: end;
}

.gallery-print__skeleton--2 {
  grid-row: 1;
  grid-column: 2;
  width: 92%;
  height: 200px;
}

.gallery-print__skeleton--3 {
  grid-row: 2;
  grid-column: 2;
  width: 77%;
  height: 190px;
}

.gallery-hero__stamp {
  position: absolute;
  z-index: 4;
  right: -28px;
  bottom: -46px;
  display: flex;
  width: 82px;
  height: 82px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1px;
  border: 1px solid rgba(255, 255, 255, 0.65);
  border-radius: 50%;
  color: #f5eee1;
  background: rgba(20, 27, 39, 0.8);
  box-shadow: 0 10px 28px rgba(20, 27, 39, 0.22);
  text-align: center;
  transform: rotate(9deg);
  backdrop-filter: blur(10px);
  pointer-events: none;
}

.gallery-hero__stamp::before {
  position: absolute;
  inset: 5px;
  border: 1px dashed rgba(245, 238, 225, 0.5);
  border-radius: 50%;
  content: '';
}

.gallery-hero__stamp strong {
  font-family: var(--font-editorial);
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.08em;
  line-height: 1.1;
}

.gallery-hero__stamp small {
  font-family: var(--font-mono);
  font-size: 5.5px;
  letter-spacing: 0.12em;
  line-height: 1.35;
}

.gallery-hero__stamp i {
  font-family: var(--font-mono);
  font-size: 7px;
  font-style: normal;
  letter-spacing: 0.1em;
  opacity: 0.7;
}

/* ============================== COLLECTION ============================== */

.gallery-collection {
  padding-top: clamp(48px, 5.4vw, 74px);
  padding-bottom: clamp(56px, 6vw, 88px);
  scroll-margin-top: calc(var(--header-height) + 18px);
}

.gallery-collection__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px 48px;
}

.gallery-collection__heading {
  min-width: 0;
}

.gallery-collection__eyebrow {
  color: var(--paper-faint);
  font-size: 10.5px;
}

.gallery-collection__index {
  color: var(--accent);
  font-weight: 600;
}

.gallery-collection__rule {
  width: 22px;
  height: 1px;
  background: var(--line-strong);
}

.gallery-collection__title {
  margin-top: 14px;
  color: var(--paper-bright);
  font-family: var(--font-editorial);
  font-size: clamp(30px, 3.2vw, 43px);
  font-weight: 800;
  letter-spacing: -0.015em;
  line-height: 1.26;
}

.gallery-collection__title span {
  color: var(--accent);
}

.gallery-collection__desc {
  max-width: 320px;
  padding-bottom: 5px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.85;
  text-align: right;
  text-wrap: pretty;
  transition: opacity 180ms var(--ease-soft);
}

/* ---- room tabs ---- */

.gallery-rooms {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 10px;
  margin-top: 28px;
}

.gallery-room {
  position: relative;
  display: flex;
  min-width: 0;
  min-height: 111px;
  flex-direction: column;
  align-items: stretch;
  gap: 0;
  padding: 12px 13px 11px;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
  text-align: left;
  transition:
    transform 220ms var(--ease-out),
    border-color 180ms var(--ease-soft),
    background-color 180ms var(--ease-soft),
    box-shadow 220ms var(--ease-out);
}

.gallery-room::before {
  position: absolute;
  top: 0;
  right: 0;
  left: 0;
  height: 3px;
  background: var(--room-tone);
  content: '';
  opacity: 0;
  transform: scaleX(0.3);
  transform-origin: left center;
  transition:
    opacity 180ms var(--ease-soft),
    transform 260ms var(--ease-out);
}

.gallery-room:hover {
  border-color: var(--line-strong);
  background: #fcfcfb;
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(16, 24, 40, 0.06);
}

.gallery-room.is-active {
  border-color: var(--room-tone);
  background: var(--room-tint);
  box-shadow: 0 8px 20px rgba(16, 24, 40, 0.06);
}

.gallery-room.is-active::before {
  opacity: 0.92;
  transform: scaleX(1);
}

.gallery-room:focus-visible {
  outline-offset: 3px;
}

.gallery-room__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 8px;
  letter-spacing: 0.065em;
  line-height: 1.2;
}

.gallery-room__en {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.gallery-room__no {
  color: var(--paper-faint);
  font-size: 9px;
  letter-spacing: 0.04em;
  opacity: 0.75;
}

.gallery-room.is-active .gallery-room__top,
.gallery-room.is-active .gallery-room__en {
  color: var(--room-tone);
}

.gallery-room__name {
  margin-top: 14px;
  color: var(--paper-bright);
  font-family: var(--font-editorial);
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.15;
}

.gallery-room.is-active .gallery-room__name {
  color: var(--room-tone);
}

.gallery-room__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-top: auto;
  padding-top: 10px;
  color: var(--paper-muted);
  font-size: 10.5px;
  line-height: 1.3;
}

.gallery-room__foot svg {
  opacity: 0.55;
  transition: transform 220ms var(--ease-out);
}

.gallery-room:hover .gallery-room__foot svg {
  transform: translate(2px, -2px);
}

.gallery-room.is-active .gallery-room__foot {
  color: var(--room-tone);
}

/* ---- toolbar ---- */

.gallery-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  margin-top: 20px;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface);
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.025);
}

.gallery-search {
  position: relative;
  display: flex;
  min-width: 190px;
  flex: 1 1 250px;
  align-items: center;
}

.gallery-search__icon {
  position: absolute;
  z-index: 1;
  left: 12px;
  color: var(--paper-faint);
  pointer-events: none;
}

.gallery-search input {
  width: 100%;
  height: 38px;
  padding: 0 38px;
  border: 1px solid var(--line);
  border-radius: 8px;
  outline: none;
  color: var(--paper);
  background: var(--ink-950);
  font-size: 13px;
  line-height: 1.5;
  transition:
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.gallery-search input::placeholder {
  color: var(--paper-faint);
}

.gallery-search input::-webkit-search-cancel-button {
  display: none;
}

.gallery-search input:focus {
  border-color: var(--accent);
  background: var(--surface);
  box-shadow: 0 0 0 3px rgba(44, 105, 232, 0.12);
}

.gallery-search__clear {
  position: absolute;
  right: 7px;
  display: grid;
  width: 26px;
  height: 26px;
  place-items: center;
  border-radius: 50%;
  color: var(--paper-faint);
  background: transparent;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.gallery-search__clear:hover {
  color: var(--paper-bright);
  background: var(--ink-800);
}

.gallery-orientations {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--ink-950);
}

.gallery-orientation {
  display: inline-flex;
  height: 30px;
  align-items: center;
  gap: 6px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 6px;
  color: var(--paper-muted);
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.gallery-orientation:hover {
  color: var(--paper-bright);
}

.gallery-orientation.is-active {
  color: var(--accent);
  background: var(--surface);
  box-shadow:
    0 1px 2px rgba(16, 24, 40, 0.08),
    0 0 0 1px var(--line);
  font-weight: 600;
}

.gallery-orientation__glyph {
  display: inline-block;
  flex: 0 0 auto;
  border: 1.5px solid currentColor;
  border-radius: 1.5px;
  opacity: 0.82;
}

.gallery-orientation__glyph--landscape {
  width: 15px;
  height: 10px;
}

.gallery-orientation__glyph--portrait {
  width: 9px;
  height: 14px;
}

.gallery-orientation__glyph--square {
  width: 12px;
  height: 12px;
}

.gallery-sort {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.gallery-sort > label {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.06em;
  line-height: 1;
}

.gallery-sort__control {
  position: relative;
  display: flex;
  align-items: center;
}

.gallery-sort__control select {
  height: 34px;
  min-width: 111px;
  padding: 0 31px 0 11px;
  appearance: none;
  border: 1px solid var(--line);
  border-radius: 8px;
  outline: none;
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 12px;
  font-weight: 500;
  line-height: 1.4;
  cursor: pointer;
  transition: border-color var(--duration-fast) var(--ease-soft), box-shadow var(--duration-fast) var(--ease-soft);
}

.gallery-sort__control select:hover {
  border-color: var(--line-strong);
}

.gallery-sort__control select:focus-visible {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px rgba(44, 105, 232, 0.12);
}

.gallery-sort__control :deep(svg) {
  position: absolute;
  right: 9px;
  color: var(--paper-faint);
  pointer-events: none;
}

/* ---- results ---- */

.gallery-results {
  margin-top: 22px;
}

.gallery-results__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 38px;
  margin-bottom: 17px;
}

.gallery-results__summary {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px 9px;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.4;
}

.gallery-results__summary strong {
  color: var(--paper-bright);
  font-family: var(--font-latin);
  font-size: 29px;
  font-weight: 650;
  letter-spacing: -0.03em;
  line-height: 0.9;
}

.gallery-results__summary > i {
  display: inline-block;
  width: 1px;
  height: 12px;
  margin-inline: 4px;
  background: var(--line-strong);
  transform: translateY(1px);
}

.gallery-results__scope {
  color: var(--paper-soft);
  font-size: 11px;
  letter-spacing: 0.02em;
}

.gallery-results__token {
  padding: 3px 8px;
  border: 1px solid var(--line);
  border-radius: 4px;
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 10.5px;
  line-height: 1.35;
}

.gallery-results__clear {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 4px;
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 500;
  line-height: 1.5;
  transition: color var(--duration-fast) var(--ease-soft);
}

.gallery-results__clear:hover {
  color: var(--accent-deep);
}

.gallery-results.is-loading-more :deep(.gallery-masonry) {
  opacity: 0.86;
}

.gallery-results :deep(.gallery-masonry) {
  transition: opacity 180ms var(--ease-soft);
}

/* ---- empty / error ---- */

.gallery-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 360px;
  padding: 44px 24px 50px;
  border: 1px dashed var(--line-strong);
  border-radius: 12px;
  background:
    radial-gradient(circle at 50% 18%, rgba(255, 255, 255, 0.95), rgba(255, 255, 255, 0.24) 58%, transparent 76%),
    var(--surface);
  text-align: center;
}

.gallery-state__mark {
  display: grid;
  width: 56px;
  height: 56px;
  margin-bottom: 18px;
  place-items: center;
  border: 1px solid var(--line-strong);
  border-radius: 50%;
  color: var(--accent);
  font-family: var(--font-editorial);
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.03em;
  background: var(--surface);
}

.gallery-state--empty .gallery-state__mark {
  font-size: 13px;
  letter-spacing: 0;
}

.gallery-state--error .gallery-state__mark {
  border-color: var(--danger-tint);
  color: var(--danger);
  background: var(--danger-soft);
}

.gallery-state h3 {
  color: var(--paper-bright);
  font-family: var(--font-editorial);
  font-size: 25px;
  font-weight: 700;
  letter-spacing: 0;
  line-height: 1.35;
}

.gallery-state p {
  max-width: 400px;
  margin-top: 10px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.8;
}

.gallery-state .btn {
  height: 38px;
  margin-top: 22px;
  padding-inline: 16px;
  border-radius: 8px;
  font-size: 12.5px;
}

/* ---- load more ---- */

.gallery-more {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-top: 34px;
  padding-top: 4px;
}

.gallery-more__progress {
  color: var(--paper-faint);
  font-size: 11px;
  line-height: 1.5;
}

.gallery-more__progress strong {
  color: var(--paper-bright);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
}

.gallery-more__track {
  width: 148px;
  height: 2px;
  margin-top: 10px;
  overflow: hidden;
  border-radius: 2px;
  background: var(--line);
}

.gallery-more__track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--accent);
  transition: width 420ms var(--ease-out);
}

.gallery-more__button {
  height: 38px;
  margin-top: 18px;
  padding-inline: 17px;
  border-radius: 8px;
  font-size: 12.5px;
}

.gallery-more__button:disabled {
  cursor: wait;
  opacity: 0.68;
}

.gallery-more__spinner {
  display: inline-block;
  width: 12px;
  height: 12px;
  border: 1.6px solid var(--line-strong);
  border-top-color: var(--accent);
  border-radius: 50%;
  animation: gallery-spin 0.8s linear infinite;
}

@keyframes gallery-spin {
  to {
    transform: rotate(360deg);
  }
}

.gallery-more__end {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 20px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.07em;
  line-height: 1.5;
}

.gallery-more__end::before,
.gallery-more__end::after {
  width: 26px;
  height: 1px;
  background: var(--line-strong);
  content: '';
}

.gallery-more__error {
  margin-top: 14px;
  color: var(--danger);
  font-size: 11.5px;
  line-height: 1.6;
}

.gallery-more__error button {
  color: var(--accent);
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 3px;
}

/* ---- skeleton ---- */

.gallery-skeleton {
  column-count: 4;
  column-gap: 20px;
}

.gallery-skeleton__item {
  display: inline-block;
  width: 100%;
  margin-bottom: 20px;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
  break-inside: avoid;
  vertical-align: top;
}

.gallery-skeleton__image {
  width: 100%;
  border-radius: 0;
  background: #e9ecef;
}

.gallery-skeleton__item:nth-child(4n + 1) .gallery-skeleton__image {
  aspect-ratio: 3 / 4;
}

.gallery-skeleton__item:nth-child(4n + 2) .gallery-skeleton__image {
  aspect-ratio: 4 / 3;
}

.gallery-skeleton__item:nth-child(4n + 3) .gallery-skeleton__image {
  aspect-ratio: 1 / 1;
}

.gallery-skeleton__item:nth-child(4n + 4) .gallery-skeleton__image {
  aspect-ratio: 4 / 5;
}

.gallery-skeleton__line {
  width: 70%;
  height: 12px;
  margin: 14px 15px 0;
  background: #edf0f3;
}

.gallery-skeleton__line--short {
  width: 44%;
  height: 9px;
  margin-top: 9px;
  margin-bottom: 15px;
}

/* ============================== RESPONSIVE ============================== */

@media (max-width: 1080px) {
  .gallery-hero__inner {
    grid-template-columns: minmax(0, 1fr) minmax(360px, 0.88fr);
    gap: 28px;
  }

  .gallery-hero__title {
    font-size: clamp(50px, 6.8vw, 74px);
  }

  .gallery-hero__mosaic {
    min-height: 390px;
    padding-left: 0;
  }

  .gallery-rooms {
    display: flex;
    margin-right: calc(var(--gutter) * -1);
    padding-right: var(--gutter);
    padding-bottom: 4px;
    overflow-x: auto;
    scroll-snap-type: x proximity;
    scrollbar-width: thin;
  }

  .gallery-room {
    flex: 0 0 158px;
    scroll-snap-align: start;
  }

  .gallery-skeleton {
    column-count: 3;
  }
}

@media (max-width: 820px) {
  .gallery-hero__inner {
    grid-template-columns: 1fr;
    gap: 26px;
    padding-top: 42px;
    padding-bottom: 44px;
  }

  .gallery-hero__copy {
    max-width: 620px;
  }

  .gallery-hero__title {
    font-size: clamp(50px, 11.2vw, 82px);
  }

  .gallery-hero__lede {
    margin-top: 20px;
  }

  .gallery-hero__mosaic {
    width: min(100%, 540px);
    min-height: 0;
    margin-inline: auto;
    padding: 6px 8px 14px 0;
  }

  .gallery-print--1 {
    width: min(100%, 270px);
  }

  .gallery-hero__stamp {
    display: none;
  }

  .gallery-collection__head {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
  }

  .gallery-collection__desc {
    max-width: 460px;
    padding-bottom: 0;
    text-align: left;
  }

  .gallery-rooms {
    margin-top: 22px;
  }

  .gallery-toolbar {
    padding: 10px;
  }

  .gallery-search {
    flex-basis: 100%;
  }

  .gallery-orientations {
    overflow-x: auto;
    max-width: 100%;
    scrollbar-width: none;
  }

  .gallery-sort {
    margin-left: auto;
  }

  .gallery-skeleton {
    column-count: 2;
    column-gap: 16px;
  }

  .gallery-skeleton__item {
    margin-bottom: 16px;
  }
}

@media (max-width: 560px) {
  .gallery-hero__eyebrow {
    font-size: 9.5px;
    gap: 6px;
  }

  .gallery-hero__issue {
    display: none;
  }

  .gallery-hero__title {
    margin-top: 18px;
    font-size: clamp(46px, 13vw, 64px);
    letter-spacing: -0.02em;
  }

  .gallery-hero__lede {
    font-size: 13px;
    line-height: 1.85;
  }

  .gallery-hero__lede br {
    display: none;
  }

  .gallery-hero__actions {
    margin-top: 24px;
  }

  .gallery-hero__actions .btn {
    height: 40px;
    min-height: 40px;
    padding-inline: 15px;
    font-size: 12.5px;
  }

  .gallery-hero__stats {
    gap: 24px;
    margin-top: 28px;
    padding-top: 15px;
  }

  .gallery-hero__stats dd {
    font-size: 23px;
  }

  .gallery-hero__mosaic {
    gap: 10px 14px;
    padding: 0 5px 12px 0;
  }

  .gallery-print__paper {
    padding: 6px 6px 1px;
  }

  .gallery-print__caption {
    gap: 5px;
    padding: 7px 2px 7px;
  }

  .gallery-print__title {
    font-size: 11.5px;
  }

  .gallery-print--3 {
    width: 84%;
  }

  .gallery-print--3 .gallery-print__title {
    font-size: 10.5px;
  }

  .gallery-print__cat {
    display: none;
  }

  .gallery-hero__stamp {
    width: 68px;
    height: 68px;
    right: -18px;
    bottom: -6px;
  }

  .gallery-hero__stamp strong {
    font-size: 13px;
  }

  .gallery-hero__stamp small {
    font-size: 4.5px;
  }

  .gallery-hero__stamp i {
    font-size: 5.5px;
  }

  .gallery-collection {
    padding-top: 38px;
    padding-bottom: 52px;
  }

  .gallery-collection__title {
    font-size: 29px;
  }

  .gallery-collection__desc {
    font-size: 12.5px;
  }

  .gallery-room {
    flex-basis: 150px;
    min-height: 102px;
    padding: 11px 12px 10px;
  }

  .gallery-room__name {
    margin-top: 11px;
    font-size: 22px;
  }

  .gallery-toolbar {
    gap: 9px;
    margin-top: 16px;
  }

  .gallery-orientation {
    padding-inline: 9px;
    font-size: 11.5px;
  }

  .gallery-sort > label {
    display: none;
  }

  .gallery-sort__control select {
    height: 33px;
    min-width: 104px;
    font-size: 11.5px;
  }

  .gallery-results {
    margin-top: 17px;
  }

  .gallery-results__bar {
    align-items: flex-start;
    gap: 8px;
    margin-bottom: 14px;
  }

  .gallery-results__summary {
    gap: 5px 7px;
    font-size: 11px;
  }

  .gallery-results__summary strong {
    font-size: 26px;
  }

  .gallery-results__summary > i {
    display: none;
  }

  .gallery-results__scope {
    font-size: 10px;
  }

  .gallery-skeleton {
    column-count: 1;
  }

  .gallery-state {
    min-height: 300px;
    padding-inline: 18px;
  }

  .gallery-state h3 {
    font-size: 22px;
  }
}

/* ============================== ADMIN GALLERY MANAGEMENT ============================== */

.gallery-admin {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 18px;
  margin-top: 14px;
  padding: 11px 14px 11px 16px;
  border: 1px solid #dbe4ff;
  border-radius: 10px;
  background:
    linear-gradient(100deg, rgba(238, 242, 255, 0.9), rgba(255, 255, 255, 0.6) 68%),
    var(--surface);
}

.gallery-admin__intro {
  display: flex;
  min-width: 0;
  flex: 1 1 320px;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 10px;
}

.gallery-admin__badge {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 5px;
  padding: 5px 9px;
  border-radius: 999px;
  color: #ffffff;
  background: #3730a3;
  font-family: var(--font-mono);
  font-size: 9.5px;
  font-weight: 600;
  letter-spacing: 0.04em;
  line-height: 1;
}

.gallery-admin__hint {
  margin: 0;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.55;
}

.gallery-admin__actions {
  display: flex;
  flex: 0 0 auto;
  flex-wrap: wrap;
  gap: 8px;
}

.gallery-admin__btn {
  display: inline-flex;
  height: 34px;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 0 13px;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  color: var(--paper-bright);
  background: var(--surface);
  font-family: var(--font-display);
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    transform var(--duration-mid) var(--ease-out);
}

.gallery-admin__btn:hover:not(:disabled) {
  border-color: #b8c2d6;
  background: #f8fafc;
  transform: translateY(-1px);
}

.gallery-admin__btn:disabled {
  cursor: not-allowed;
  opacity: 0.58;
}

.gallery-admin__btn--primary {
  border-color: var(--accent);
  color: #ffffff;
  background: var(--accent);
  box-shadow: 0 4px 12px rgba(44, 105, 232, 0.22);
}

.gallery-admin__btn--primary:hover:not(:disabled) {
  border-color: #1f56c8;
  color: #ffffff;
  background: #1f56c8;
}

.gallery-admin__btn.is-active {
  border-color: #f0b4ad;
  color: #b42318;
  background: #fff5f4;
}

.gallery-admin__notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 9px;
  padding: 8px 11px;
  border: 1px solid transparent;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.gallery-admin__notice--busy {
  border-color: #bfdbfe;
  color: #1d4ed8;
  background: #eff6ff;
}

.gallery-admin__notice--ok {
  border-color: #bbf7d0;
  color: #166534;
  background: #f0fdf4;
}

.gallery-admin__notice--error {
  border-color: #fecaca;
  color: #b42318;
  background: #fef2f2;
}

.gallery-confirm {
  position: fixed;
  z-index: 460;
  inset: 0;
  display: grid;
  padding: 22px;
  place-items: center;
  background: rgba(5, 8, 14, 0.6);
  backdrop-filter: blur(10px) saturate(115%);
}

.gallery-confirm__panel {
  width: min(440px, 100%);
  padding: 26px 26px 22px;
  border-radius: 16px;
  background: var(--surface);
  box-shadow:
    0 36px 90px rgba(0, 0, 0, 0.38),
    0 0 0 1px rgba(255, 255, 255, 0.08);
}

.gallery-confirm__mark {
  display: grid;
  width: 46px;
  height: 46px;
  place-items: center;
  border-radius: 50%;
  color: #b42318;
  background: #fef2f2;
  box-shadow: inset 0 0 0 1px #fecaca;
}

.gallery-confirm__eyebrow {
  margin-top: 16px;
  color: #b42318;
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.06em;
  line-height: 1.4;
}

.gallery-confirm__panel h2 {
  margin-top: 7px;
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 650;
  letter-spacing: -0.015em;
  line-height: 1.3;
}

.gallery-confirm__desc {
  margin-top: 12px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.8;
  overflow-wrap: anywhere;
}

.gallery-confirm__error {
  margin-top: 12px;
  padding: 8px 10px;
  border: 1px solid #fecaca;
  border-radius: 8px;
  color: #b42318;
  background: #fef2f2;
  font-size: 12px;
  line-height: 1.55;
}

.gallery-confirm__actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 20px;
}

.gallery-confirm__danger {
  display: inline-flex;
  height: 40px;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 0 18px;
  border-radius: 8px;
  color: #ffffff;
  background: #b42318;
  font-family: var(--font-display);
  font-size: 13px;
  font-weight: 600;
  line-height: 1;
  transition:
    background-color var(--duration-fast) var(--ease-soft),
    transform var(--duration-mid) var(--ease-out);
}

.gallery-confirm__danger:hover:not(:disabled) {
  background: #912018;
}

.gallery-confirm__danger:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.gallery-confirm__spinner {
  width: 13px;
  height: 13px;
  border: 2px solid rgba(255, 255, 255, 0.4);
  border-top-color: #ffffff;
  border-radius: 50%;
  animation: gallery-confirm-spin 0.8s linear infinite;
}

@keyframes gallery-confirm-spin {
  to {
    transform: rotate(360deg);
  }
}

.gallery-confirm-enter-active,
.gallery-confirm-leave-active {
  transition: opacity 180ms var(--ease-soft);
}

.gallery-confirm-enter-active .gallery-confirm__panel,
.gallery-confirm-leave-active .gallery-confirm__panel {
  transition:
    transform 220ms var(--ease-out),
    opacity 180ms var(--ease-soft);
}

.gallery-confirm-enter-from,
.gallery-confirm-leave-to {
  opacity: 0;
}

.gallery-confirm-enter-from .gallery-confirm__panel,
.gallery-confirm-leave-to .gallery-confirm__panel {
  opacity: 0;
  transform: translateY(10px) scale(0.97);
}

@media (max-width: 720px) {
  .gallery-admin {
    align-items: stretch;
    flex-direction: column;
    padding: 11px 12px;
  }

  .gallery-admin__intro,
  .gallery-admin__actions {
    flex: 0 0 auto;
  }

  .gallery-admin__actions {
    width: 100%;
  }

  .gallery-admin__btn {
    flex: 1 1 0;
    height: 36px;
  }

  .gallery-confirm__panel {
    padding: 22px 20px 18px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .gallery-confirm__spinner {
    animation: none;
  }

  .gallery-confirm-enter-active,
  .gallery-confirm-leave-active,
  .gallery-confirm-enter-active .gallery-confirm__panel,
  .gallery-confirm-leave-active .gallery-confirm__panel {
    transition: none;
  }
}
</style>
