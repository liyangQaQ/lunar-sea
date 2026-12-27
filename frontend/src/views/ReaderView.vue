<script setup lang="ts">
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  reactive,
  ref,
  watch,
} from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { getApiErrorMessage } from '@/api/http'
import {
  getReadingBook,
  getReadingChapter,
  getReadingProgress,
  ReadingBookNotFoundError,
  ReadingChapterNotFoundError,
  saveReadingProgress,
} from '@/api/reading'
import ReaderIcon from '@/components/ReaderIcon.vue'
import { formatProgressPercent } from '@/config/reading'
import { useAuthStore } from '@/stores/auth'
import type {
  ReadingBookDetail,
  ReadingChapter,
  ReadingProgress,
} from '@/types/reading'
import {
  calculateBookProgress,
  clamp,
  getLocalReadingProgress,
  getResumeTarget,
  READER_SETTINGS_STORAGE_KEY,
  saveLocalReadingProgress,
} from '@/utils/reading'
import { sanitizeChapterHtml } from '@/utils/sanitize'

/* ------------------------------------------------------------------ */
/*  Reader model                                                       */
/* ------------------------------------------------------------------ */

type SheetKind = 'toc' | 'settings' | null
type ThemeId = 'mist' | 'paper' | 'celadon' | 'night'
type ReaderFont = 'serif' | 'sans'
type ReaderMode = 'auto' | 'spread' | 'single' | 'scroll'
type LayoutMode = 'spread' | 'single'
type PageSide = 'left' | 'right'

interface ReaderTheme {
  label: string
  desk: string
  deskColor: string
  cover: string
  paper: string
  paperEdge: string
  ink: string
  inkSoft: string
  muted: string
  faint: string
  accent: string
  accentSoft: string
  rule: string
  gutter: string
  uiBg: string
  uiText: string
  uiMuted: string
  uiBorder: string
  uiHover: string
  panel: string
  panelText: string
  panelMuted: string
  panelHover: string
  panelBorder: string
  skeleton: string
  dark: boolean
}

interface ReaderSettings {
  theme: ThemeId
  fontSize: number
  fontFamily: ReaderFont
  lineHeight: number
  mode: ReaderMode
  bookSize: number
}

interface BookLayout {
  mode: LayoutMode
  pageW: number
  pageH: number
  padX: number
  padTop: number
  padBottom: number
  contentW: number
  contentH: number
  gap: number
  flowW: number
  flowLeft: number
  flowTop: number
  spreadW: number
  spreadH: number
}

const FONT_SIZE_MIN = 15
const FONT_SIZE_MAX = 25
const BOOK_SIZE_MIN = 60
const BOOK_SIZE_MAX = 100
const DEFAULT_SETTINGS: ReaderSettings = {
  theme: 'paper',
  fontSize: 19,
  fontFamily: 'serif',
  lineHeight: 1.95,
  mode: 'auto',
  bookSize: 92,
}
const LINE_HEIGHT_OPTIONS = [
  { value: 1.75, label: '紧凑' },
  { value: 1.95, label: '舒适' },
  { value: 2.2, label: '疏朗' },
] as const
const READ_MODE_OPTIONS = [
  { id: 'auto', label: '自动', hint: '宽屏自动双页，窄屏自动单页' },
  { id: 'spread', label: '双页', hint: '左右摊开，适合大屏细读' },
  { id: 'single', label: '单页', hint: '一次一页，留白更从容' },
  { id: 'scroll', label: '竖读', hint: '长卷向下连续滚动' },
] as const satisfies ReadonlyArray<{ id: ReaderMode; label: string; hint: string }>

/** A closed pocket-book plate on the desk. Four moods, one library. */
const READER_THEMES: Record<ThemeId, ReaderTheme> = {
  mist: {
    label: '月白',
    desk: 'radial-gradient(120% 92% at 50% 6%, #40576b 0%, #253645 42%, #111b26 100%)',
    deskColor: '#172430',
    cover: '#223a4d',
    paper: '#f7f6f0',
    paperEdge: '#d1d0c4',
    ink: '#25312f',
    inkSoft: '#40504d',
    muted: '#6b7b7b',
    faint: '#91a09d',
    accent: '#2e6c5d',
    accentSoft: 'rgba(46, 108, 93, .12)',
    rule: 'rgba(39, 55, 55, .17)',
    gutter: 'rgba(16, 25, 34, .32)',
    uiBg: 'rgba(12, 21, 29, .50)',
    uiText: '#edf2f1',
    uiMuted: '#a9b8b7',
    uiBorder: 'rgba(255, 255, 255, .14)',
    uiHover: 'rgba(255, 255, 255, .10)',
    panel: '#fbfcf8',
    panelText: '#25322e',
    panelMuted: '#6d7b73',
    panelHover: 'rgba(37, 52, 46, .06)',
    panelBorder: 'rgba(37, 50, 46, .13)',
    skeleton: 'rgba(37, 50, 46, .10)',
    dark: false,
  },
  paper: {
    label: '羊皮纸',
    desk: 'radial-gradient(110% 88% at 52% 14%, #56533f 0%, #2e3026 38%, #151811 100%)',
    deskColor: '#1e2118',
    cover: '#2d3c32',
    paper: '#f7efdd',
    paperEdge: '#d3c4a5',
    ink: '#332a22',
    inkSoft: '#4e4135',
    muted: '#806f5a',
    faint: '#a1937d',
    accent: '#a25d3c',
    accentSoft: 'rgba(162, 93, 60, .13)',
    rule: 'rgba(86, 60, 32, .20)',
    gutter: 'rgba(42, 24, 8, .34)',
    uiBg: 'rgba(18, 20, 15, .52)',
    uiText: '#f4ead7',
    uiMuted: '#cdbfa8',
    uiBorder: 'rgba(255, 255, 255, .14)',
    uiHover: 'rgba(255, 255, 255, .10)',
    panel: '#fbf4e8',
    panelText: '#332a22',
    panelMuted: '#82715e',
    panelHover: 'rgba(81, 57, 35, .07)',
    panelBorder: 'rgba(72, 52, 31, .15)',
    skeleton: 'rgba(65, 45, 28, .11)',
    dark: false,
  },
  celadon: {
    label: '青瓷',
    desk: 'radial-gradient(115% 90% at 50% 10%, #466154 0%, #263b32 40%, #0c1712 100%)',
    deskColor: '#14241d',
    cover: '#1f463d',
    paper: '#edf2e6',
    paperEdge: '#c5d0ba',
    ink: '#26372f',
    inkSoft: '#3c5146',
    muted: '#617a6d',
    faint: '#879c90',
    accent: '#2c6953',
    accentSoft: 'rgba(44, 105, 83, .12)',
    rule: 'rgba(39, 62, 49, .19)',
    gutter: 'rgba(9, 27, 19, .34)',
    uiBg: 'rgba(7, 19, 14, .53)',
    uiText: '#edf1e5',
    uiMuted: '#adbfb0',
    uiBorder: 'rgba(255, 255, 255, .13)',
    uiHover: 'rgba(255, 255, 255, .09)',
    panel: '#f7f9ef',
    panelText: '#27382e',
    panelMuted: '#6b7f71',
    panelHover: 'rgba(37, 57, 44, .07)',
    panelBorder: 'rgba(39, 59, 45, .15)',
    skeleton: 'rgba(35, 57, 42, .11)',
    dark: false,
  },
  night: {
    label: '夜航',
    desk: 'radial-gradient(120% 95% at 50% 10%, #283239 0%, #0e161b 45%, #03070a 100%)',
    deskColor: '#070d11',
    cover: '#2a2833',
    paper: '#1b2127',
    paperEdge: '#2c343b',
    ink: '#d9d2c2',
    inkSoft: '#c1bbae',
    muted: '#929d98',
    faint: '#6f7c79',
    accent: '#d4ad75',
    accentSoft: 'rgba(212, 173, 117, .14)',
    rule: 'rgba(225, 218, 196, .16)',
    gutter: 'rgba(0, 0, 0, .48)',
    uiBg: 'rgba(6, 11, 15, .58)',
    uiText: '#e4dac8',
    uiMuted: '#9ca8a1',
    uiBorder: 'rgba(255, 255, 255, .11)',
    uiHover: 'rgba(255, 255, 255, .07)',
    panel: '#1b2927',
    panelText: '#d6ddcf',
    panelMuted: '#8d9c92',
    panelHover: 'rgba(236, 230, 210, .07)',
    panelBorder: 'rgba(226, 220, 197, .15)',
    skeleton: 'rgba(220, 225, 208, .10)',
    dark: true,
  },
}

const themeOptions = Object.entries(READER_THEMES).map(([id, item]) => ({
  id: id as ThemeId,
  label: item.label,
  bg: item.paper,
  accent: item.accent,
  text: item.ink,
}))

/* ------------------------------------------------------------------ */
/*  Layout: a measured Japanese bunko page (single or open spread)     */
/* ------------------------------------------------------------------ */

const PAGE_RATIO = 0.712
const stageSize = reactive({ width: 0, height: 0 })

function computeLayout(
  stageWidth: number,
  stageHeight: number,
  requestedMode: ReaderMode,
  bookSize: number,
): BookLayout {
  const width = Math.max(280, stageWidth || 1000)
  const height = Math.max(240, stageHeight || 600)
  const scale = Math.min(1, Math.max(0.55, bookSize / 100))
  const wantSpread = requestedMode === 'auto'
    ? width >= 1000 && height >= 560
    : requestedMode === 'spread' && width >= 780 && height >= 420

  if (wantSpread) {
    const maxByWidth = Math.floor((width - 56) / (2 * PAGE_RATIO))
    const fullPageH = Math.max(420, Math.min(880, Math.floor(height - 28), maxByWidth))
    const pageH = Math.max(340, Math.round(fullPageH * scale))
    const pageW = Math.round(pageH * PAGE_RATIO)
    const padX = Math.round(Math.max(30, Math.min(56, pageW * 0.09)))
    const padTop = Math.round(Math.max(34, Math.min(54, pageH * 0.068)))
    const padBottom = Math.round(Math.max(34, Math.min(56, pageH * 0.071)))
    const contentW = pageW - padX * 2
    const contentH = pageH - padTop - padBottom
    const gap = padX * 2
    return {
      mode: 'spread',
      pageW,
      pageH,
      padX,
      padTop,
      padBottom,
      contentW,
      contentH,
      gap,
      flowW: contentW * 2 + gap,
      flowLeft: padX,
      flowTop: padTop,
      spreadW: pageW * 2,
      spreadH: pageH,
    }
  }

  const fullPageW = Math.max(240, Math.min(width - 28, 640))
  const fullPageH = Math.max(220, Math.min(height - 24, 980))
  const pageW = Math.max(220, Math.round(fullPageW * scale))
  const pageH = Math.max(200, Math.round(fullPageH * scale))
  const padX = Math.round(Math.max(20, Math.min(48, pageW * 0.085)))
  const padTop = Math.round(Math.max(28, Math.min(46, pageH * 0.064)))
  const padBottom = Math.round(Math.max(30, Math.min(48, pageH * 0.068)))
  const contentW = pageW - padX * 2
  const contentH = pageH - padTop - padBottom
  const gap = Math.round(Math.max(24, Math.min(42, pageW * 0.07)))
  return {
    mode: 'single',
    pageW,
    pageH,
    padX,
    padTop,
    padBottom,
    contentW,
    contentH,
    gap,
    flowW: contentW,
    flowLeft: padX,
    flowTop: padTop,
    spreadW: pageW,
    spreadH: pageH,
  }
}

/* ------------------------------------------------------------------ */
/*  Component state                                                    */
/* ------------------------------------------------------------------ */

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const bookCache = new Map<string, ReadingBookDetail>()
const book = ref<ReadingBookDetail | null>(null)
const chapter = ref<ReadingChapter | null>(null)
const loading = ref(true)
const bookMissing = ref(false)
const chapterMissing = ref(false)
const error = ref('')
const chapterLoading = ref(false)
const isSwappingChapter = ref(false)
const pageCount = ref(0)
const pageIndex = ref(0)
const spreadIndex = ref(0)
const scrollFraction = ref(0)
const lastFraction = ref(0)
const animateFlow = ref(true)
const isFlipping = ref(false)
const resumeNotice = ref(false)
const sheet = ref<SheetKind>(null)
const tocQuery = ref('')
const tocLimit = ref(60)
const syncState = ref<'idle' | 'saving' | 'saved' | 'local'>('idle')
const stageRef = ref<HTMLElement | null>(null)
const flowRef = ref<HTMLElement | null>(null)
const scrollRef = ref<HTMLElement | null>(null)
const sheetCloseButton = ref<HTMLButtonElement | null>(null)

const slug = computed(() => String(route.params.slug ?? ''))
const bookDetailRoute = computed(() => ({
  name: 'book-detail',
  params: { slug: slug.value },
}))

const savedSettings = loadReaderSettings()
const settings = reactive<ReaderSettings>(savedSettings)
const theme = computed(() => READER_THEMES[settings.theme] ?? READER_THEMES.paper)
const layout = computed<BookLayout>(() => computeLayout(
  stageSize.width,
  stageSize.height,
  settings.mode,
  settings.bookSize,
))
const isScrollMode = computed(() => settings.mode === 'scroll')
const modeHint = computed(() => READ_MODE_OPTIONS.find((option) => option.id === settings.mode)?.hint ?? '')
const scrollPaperWidth = computed(() => {
  const available = stageSize.width > 100 ? stageSize.width : Math.min(window.innerWidth, 1280)
  const base = Math.min(840, Math.max(260, available - 28))
  const scale = Math.min(1, Math.max(0.55, settings.bookSize / 100))
  return Math.round(base * scale)
})

const readerVars = computed<Record<string, string>>(() => {
  const t = theme.value
  const L = layout.value
  return {
    '--reader-desk': t.desk,
    '--reader-cover': t.cover,
    '--reader-paper': t.paper,
    '--reader-paper-edge': t.paperEdge,
    '--reader-ink': t.ink,
    '--reader-ink-soft': t.inkSoft,
    '--reader-muted': t.muted,
    '--reader-faint': t.faint,
    '--reader-accent': t.accent,
    '--reader-accent-soft': t.accentSoft,
    '--reader-accent-contrast': t.dark ? '#1d1812' : '#ffffff',
    '--reader-rule': t.rule,
    '--reader-gutter': t.gutter,
    '--reader-ui-bg': t.uiBg,
    '--reader-ui-text': t.uiText,
    '--reader-ui-muted': t.uiMuted,
    '--reader-ui-border': t.uiBorder,
    '--reader-ui-hover': t.uiHover,
    '--reader-panel': t.panel,
    '--reader-panel-text': t.panelText,
    '--reader-panel-muted': t.panelMuted,
    '--reader-panel-hover': t.panelHover,
    '--reader-panel-border': t.panelBorder,
    '--reader-skeleton': t.skeleton,
    '--reader-hover': t.panelHover,
    '--reader-paper-glow': t.dark ? 'rgba(255, 255, 255, .045)' : 'rgba(255, 255, 255, .42)',
    '--reader-paper-lines': t.dark ? 'rgba(255, 255, 255, .012)' : 'rgba(96, 70, 32, .016)',
    '--reader-font-size': `${settings.fontSize}px`,
    '--reader-line-height': String(settings.lineHeight),
    '--reader-font': settings.fontFamily === 'serif'
      ? 'var(--font-reading-serif)'
      : 'var(--font-reading-sans)',
    '--page-w': `${L.pageW}px`,
    '--page-h': `${L.pageH}px`,
    '--pad-x': `${L.padX}px`,
    '--content-w': `${L.contentW}px`,
    '--content-h': `${L.contentH}px`,
    '--spread-w': `${L.spreadW}px`,
    '--chrome-top': `${Math.max(12, L.padTop - 28)}px`,
    '--chrome-bottom': `${Math.max(12, L.padBottom - 28)}px`,
    colorScheme: t.dark ? 'dark' : 'light',
  }
})

const isSpread = computed(() => layout.value.mode === 'spread')
const spreadCount = computed(() => Math.max(1, Math.ceil((pageCount.value + 1) / 2)))
const leftPageIndex = computed(() => (isSpread.value ? spreadIndex.value * 2 - 1 : pageIndex.value))
const rightPageIndex = computed(() => (isSpread.value ? spreadIndex.value * 2 : pageIndex.value))
const showInterleaf = computed(() => isSpread.value && spreadIndex.value === 0)

const chapterFraction = computed(() => {
  if (!chapter.value) return 0
  if (isScrollMode.value) return clamp(scrollFraction.value)
  const count = pageCount.value
  if (!count) return 0
  if (count <= 1) return 1
  if (isSpread.value) {
    const lastVisible = spreadIndex.value === 0 ? 0 : Math.min(count - 1, spreadIndex.value * 2)
    return clamp(lastVisible / (count - 1))
  }
  return clamp(pageIndex.value / (count - 1))
})

const overallPercent = computed(() => {
  if (!book.value || !chapter.value) return 0
  return calculateBookProgress(
    book.value.chapters,
    chapter.value.chapterNumber,
    lastFraction.value,
  )
})

const scrollPercent = computed(() => Math.round(clamp(lastFraction.value) * 100))

const chapterMinutes = computed(() => {
  if (!chapter.value) return 0
  return Math.max(1, Math.ceil(chapter.value.characterCount / 400))
})

const nextSummary = computed(() => {
  if (!book.value || !chapter.value?.nextChapter) return null
  return book.value.chapters.find((item) => item.chapterNumber === chapter.value?.nextChapter) ?? null
})

const filteredToc = computed(() => {
  if (!book.value) return []
  const tokens = tocQuery.value.trim().toLowerCase().split(/\s+/).filter(Boolean)
  if (!tokens.length) return book.value.chapters
  return book.value.chapters.filter((item) => {
    const haystack = `${item.chapterNumber} ${item.title}`.toLowerCase()
    return tokens.every((token) => haystack.includes(token))
  })
})
const visibleToc = computed(() => filteredToc.value.slice(0, tocLimit.value))
const tocRemaining = computed(() => Math.max(0, filteredToc.value.length - visibleToc.value.length))

const syncNote = computed(() => {
  if (auth.mode === 'api') {
    if (syncState.value === 'saving') return '正在把阅读进度同步到账号…'
    if (syncState.value === 'local') return '网络暂时走神，进度已保存在这台设备'
    return '已登录 · 阅读进度自动同步到账号'
  }
  return '游客阅读 · 进度自动保存在这台浏览器'
})

const pageRangeLabel = computed(() => {
  if (!pageCount.value) return '—'
  const pad = (value: number) => String(value).padStart(2, '0')
  if (!isSpread.value) return `P. ${pad(pageIndex.value + 1)}`
  const left = leftPageIndex.value
  const right = rightPageIndex.value
  if (!isValidPage(left)) return `P. ${pad(right + 1)}`
  if (!isValidPage(right)) return `P. ${pad(left + 1)}`
  return `P. ${pad(left + 1)}–${pad(right + 1)}`
})

const runningTitle = computed(() => {
  if (!book.value || !chapter.value) return ''
  if (!isSpread.value && pageIndex.value === 0) return book.value.title
  return chapter.value.chapterTitle
})

function isValidPage(index: number): boolean {
  return index >= 0 && index < pageCount.value
}

function folio(index: number): string {
  return String(index + 1).padStart(3, '0')
}

const flowOffset = computed(() => {
  if (!pageCount.value) return 0
  const stride = layout.value.contentW + layout.value.gap
  if (isSpread.value) return (spreadIndex.value * 2 - 1) * stride
  return pageIndex.value * stride
})

const viewportStyle = computed<Record<string, string>>(() => {
  const L = layout.value
  return {
    left: `${L.flowLeft}px`,
    top: `${L.flowTop}px`,
    width: `${L.flowW}px`,
    height: `${L.contentH}px`,
  }
})

const flowStyle = computed<Record<string, string>>(() => {
  const L = layout.value
  return {
    width: `${L.flowW}px`,
    height: `${L.contentH}px`,
    columnWidth: `${L.contentW}px`,
    columnGap: `${L.gap}px`,
    transform: `translate3d(${-flowOffset.value}px, 0, 0)`,
  }
})

function chromeStyle(side: PageSide): Record<string, string> {
  const L = layout.value
  if (L.mode === 'single') return { left: `${L.padX}px`, width: `${L.contentW}px` }
  return side === 'left'
    ? { left: `${L.padX}px`, width: `${L.contentW}px` }
    : { left: `${L.pageW + L.padX}px`, width: `${L.contentW}px` }
}

const canNext = computed(() => {
  if (!chapter.value || !pageCount.value) return false
  const inChapter = isSpread.value
    ? spreadIndex.value < spreadCount.value - 1
    : pageIndex.value < pageCount.value - 1
  return inChapter || Boolean(chapter.value.nextChapter)
})

const canPrev = computed(() => {
  if (!chapter.value || !pageCount.value) return false
  const inChapter = isSpread.value ? spreadIndex.value > 0 : pageIndex.value > 0
  return inChapter || Boolean(chapter.value.previousChapter)
})

const nextAriaLabel = computed(() => {
  if (!chapter.value) return '下一页'
  const inChapter = isSpread.value
    ? spreadIndex.value < spreadCount.value - 1
    : pageIndex.value < pageCount.value - 1
  return !inChapter && chapter.value.nextChapter ? '下一章' : '下一页'
})

const prevAriaLabel = computed(() => {
  if (!chapter.value) return '上一页'
  const inChapter = isSpread.value ? spreadIndex.value > 0 : pageIndex.value > 0
  return !inChapter && chapter.value.previousChapter ? '上一章' : '上一页'
})

/* ------------------------------------------------------------------ */
/*  Styles that live outside the component                             */
/* ------------------------------------------------------------------ */

let requestId = 0
let chapterLoadId = 0
let chapterTransitionQueued = false
let lastFocused: HTMLElement | null = null
let trackingEnabled = false
let localTimer: number | undefined
let serverTimer: number | undefined
let noticeTimer: number | undefined
let reflowTimer: number | undefined
let flipTimer: number | undefined
let stageObserver: ResizeObserver | null = null
let pendingReflowFraction: number | null = null
let pointerStart: { x: number; y: number; id: number } | null = null
let scrollRaf = 0
let scrollSaveTimer: number | undefined
let wheelAccumulator = 0
let wheelQuietTimer: number | undefined
let wheelCooldownUntil = 0

const root = document.documentElement
const originalRootStyle = root.getAttribute('style')
const originalBodyStyle = document.body.getAttribute('style')

function applyPageColors(): void {
  const current = theme.value
  root.style.backgroundColor = current.deskColor
  root.style.colorScheme = current.dark ? 'dark' : 'light'
  root.style.overflow = 'hidden'
  document.body.style.backgroundColor = current.deskColor
  document.body.style.overflow = 'hidden'
}

function restorePageStyles(): void {
  if (originalRootStyle === null) root.removeAttribute('style')
  else root.setAttribute('style', originalRootStyle)
  if (originalBodyStyle === null) document.body.removeAttribute('style')
  else document.body.setAttribute('style', originalBodyStyle)
}

function loadReaderSettings(): ReaderSettings {
  try {
    const raw = window.localStorage.getItem(READER_SETTINGS_STORAGE_KEY)
    if (!raw) return { ...DEFAULT_SETTINGS }
    const parsed = JSON.parse(raw) as Partial<ReaderSettings> | null
    if (!parsed || typeof parsed !== 'object') return { ...DEFAULT_SETTINGS }
    const themeId = parsed.theme && parsed.theme in READER_THEMES
      ? parsed.theme
      : DEFAULT_SETTINGS.theme
    const fontSize = typeof parsed.fontSize === 'number' && Number.isFinite(parsed.fontSize)
      ? Math.min(FONT_SIZE_MAX, Math.max(FONT_SIZE_MIN, Math.round(parsed.fontSize)))
      : DEFAULT_SETTINGS.fontSize
    const fontFamily: ReaderFont = parsed.fontFamily === 'sans' ? 'sans' : 'serif'
    const lineHeight = typeof parsed.lineHeight === 'number'
      && LINE_HEIGHT_OPTIONS.some((option) => Math.abs(option.value - parsed.lineHeight!) < 0.01)
      ? parsed.lineHeight
      : DEFAULT_SETTINGS.lineHeight
    const mode = READ_MODE_OPTIONS.some((option) => option.id === parsed.mode)
      ? parsed.mode as ReaderMode
      : DEFAULT_SETTINGS.mode
    const bookSize = typeof parsed.bookSize === 'number' && Number.isFinite(parsed.bookSize)
      ? Math.min(BOOK_SIZE_MAX, Math.max(BOOK_SIZE_MIN, Math.round(parsed.bookSize)))
      : DEFAULT_SETTINGS.bookSize
    return { theme: themeId, fontSize, fontFamily, lineHeight, mode, bookSize }
  } catch {
    return { ...DEFAULT_SETTINGS }
  }
}

watch(
  settings,
  (value) => {
    try {
      window.localStorage.setItem(READER_SETTINGS_STORAGE_KEY, JSON.stringify(value))
    } catch {
      // Preferences still work for this page.
    }
  },
  { deep: true },
)

watch(
  () => settings.theme,
  () => applyPageColors(),
  { immediate: true },
)

/* ------------------------------------------------------------------ */
/*  Measuring & paginating a chapter                                   */
/* ------------------------------------------------------------------ */

function waitForLayout(): Promise<void> {
  return new Promise((resolve) => {
    const fonts = document.fonts?.ready ?? Promise.resolve()
    const timeout = new Promise<void>((done) => window.setTimeout(done, 700))
    void Promise.race([fonts, timeout]).then(() => {
      requestAnimationFrame(() => requestAnimationFrame(() => resolve()))
    })
  })
}

function setPositionFromFraction(fraction: number, count: number): void {
  const f = clamp(fraction)
  if (isSpread.value) {
    const total = Math.max(1, Math.ceil((count + 1) / 2))
    spreadIndex.value = Math.min(total - 1, Math.max(0, Math.round(f * (total - 1))))
    return
  }
  pageIndex.value = Math.min(Math.max(0, count - 1), Math.max(0, Math.round(f * (count - 1))))
}

async function paginate(options: { restoreFraction?: number | null; toEnd?: boolean } = {}): Promise<void> {
  const flow = flowRef.value
  if (!flow || !chapter.value) {
    pageCount.value = 0
    return
  }
  await nextTick()
  const L = layout.value
  const stride = L.contentW + L.gap
  const width = flow.scrollWidth
  const count = Math.max(1, Math.round((width + L.gap) / Math.max(1, stride)))
  animateFlow.value = false
  pageCount.value = count
  if (options.toEnd) {
    if (isSpread.value) spreadIndex.value = Math.max(0, spreadCount.value - 1)
    else pageIndex.value = count - 1
  } else if (options.restoreFraction != null) {
    setPositionFromFraction(options.restoreFraction, count)
  } else {
    spreadIndex.value = 0
    pageIndex.value = 0
  }
  lastFraction.value = chapterFraction.value
  await nextTick()
  requestAnimationFrame(() => requestAnimationFrame(() => {
    animateFlow.value = true
  }))
}

async function runReflow(): Promise<void> {
  reflowTimer = undefined
  if (!chapter.value) {
    pendingReflowFraction = null
    return
  }
  const fraction = pendingReflowFraction ?? lastFraction.value
  pendingReflowFraction = null
  animateFlow.value = false
  await nextTick()
  await waitForLayout()
  if (isScrollMode.value) {
    scrollFraction.value = clamp(fraction)
    lastFraction.value = scrollFraction.value
    await nextTick()
    applyScrollFraction(scrollFraction.value)
  } else {
    if (!flowRef.value) return
    syncStageSize()
    await nextTick()
    await paginate({ restoreFraction: fraction })
  }
}

function requestReflow(fraction?: number | null): void {
  if (fraction !== undefined && fraction !== null && pendingReflowFraction === null) {
    pendingReflowFraction = fraction
  }
  if (reflowTimer) window.clearTimeout(reflowTimer)
  reflowTimer = window.setTimeout(() => { void runReflow() }, 60)
}

function updateStageSize(width: number, height: number): void {
  const nextWidth = Math.floor(width)
  const nextHeight = Math.floor(height)
  if (nextWidth < 100 || nextHeight < 100) return
  if (nextWidth === stageSize.width && nextHeight === stageSize.height) return
  const previous = chapter.value && (isScrollMode.value || pageCount.value > 0)
    ? lastFraction.value
    : null
  stageSize.width = nextWidth
  stageSize.height = nextHeight
  if (previous !== null) requestReflow(previous)
}

function syncStageSize(): void {
  const el = stageRef.value
  if (!el) return
  updateStageSize(el.clientWidth, el.clientHeight)
}

watch(
  [
    () => settings.mode,
    () => settings.bookSize,
    () => settings.fontSize,
    () => settings.fontFamily,
    () => settings.lineHeight,
  ],
  () => {
    if (!chapter.value || loading.value) return
    requestReflow(lastFraction.value)
  },
)

/* ------------------------------------------------------------------ */
/*  Progress                                                           */
/* ------------------------------------------------------------------ */

async function readBookProgress(bookSlug: string): Promise<ReadingProgress | null> {
  if (auth.mode === 'api') {
    try {
      return await getReadingProgress(bookSlug)
    } catch {
      // Offline readers continue with the local copy.
    }
  }
  return getLocalReadingProgress(bookSlug)
}

function buildProgressSnapshot(): ReadingProgress | null {
  if (!book.value || !chapter.value) return null
  const fraction = clamp(lastFraction.value)
  return {
    bookSlug: book.value.slug,
    bookTitle: book.value.title,
    author: book.value.author,
    coverUrl: book.value.coverUrl,
    chapterNumber: chapter.value.chapterNumber,
    chapterTitle: chapter.value.chapterTitle,
    chapterProgress: fraction,
    progressPercent: calculateBookProgress(
      book.value.chapters,
      chapter.value.chapterNumber,
      fraction,
    ),
    updatedAt: new Date().toISOString(),
  }
}

function persistLocalOnly(): void {
  if (localTimer) window.clearTimeout(localTimer)
  localTimer = undefined
  const snapshot = buildProgressSnapshot()
  if (snapshot) saveLocalReadingProgress(snapshot)
}

async function syncToServer(snapshot: ReadingProgress): Promise<void> {
  try {
    await saveReadingProgress(snapshot.bookSlug, {
      chapterNumber: snapshot.chapterNumber,
      chapterProgress: snapshot.chapterProgress,
    })
    syncState.value = 'saved'
  } catch {
    syncState.value = 'local'
  }
}

function persistProgress(scheduleServer = true): void {
  const snapshot = buildProgressSnapshot()
  if (!snapshot) return
  saveLocalReadingProgress(snapshot)
  if (auth.mode === 'api' && scheduleServer) {
    syncState.value = 'saving'
    if (serverTimer) window.clearTimeout(serverTimer)
    serverTimer = window.setTimeout(() => { void syncToServer(snapshot) }, 1200)
  } else if (auth.mode !== 'api') {
    syncState.value = 'saved'
  }
}

async function flushProgressNow(): Promise<void> {
  if (serverTimer) window.clearTimeout(serverTimer)
  serverTimer = undefined
  const snapshot = buildProgressSnapshot()
  if (!snapshot) return
  saveLocalReadingProgress(snapshot)
  if (auth.mode !== 'api') {
    syncState.value = 'saved'
    return
  }
  syncState.value = 'saving'
  await syncToServer(snapshot)
}

function announceResume(): void {
  resumeNotice.value = true
  if (noticeTimer) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => { resumeNotice.value = false }, 3200)
}

/* ------------------------------------------------------------------ */
/*  Page turning                                                       */
/* ------------------------------------------------------------------ */

function prefersReducedMotion(): boolean {
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

function updateScrollFraction(): void {
  const el = scrollRef.value
  if (!el || !isScrollMode.value) return
  const scrollable = el.scrollHeight - el.clientHeight
  const fraction = scrollable <= 2 ? 1 : clamp(el.scrollTop / scrollable)
  scrollFraction.value = fraction
  lastFraction.value = fraction
}

function applyScrollFraction(fraction: number): void {
  const el = scrollRef.value
  if (!el) return
  const scrollable = Math.max(0, el.scrollHeight - el.clientHeight)
  el.scrollTop = scrollable <= 2 ? 0 : clamp(fraction) * scrollable
  updateScrollFraction()
}

function onScroll(): void {
  if (!isScrollMode.value || scrollRaf) return
  scrollRaf = requestAnimationFrame(() => {
    scrollRaf = 0
    updateScrollFraction()
    if (!trackingEnabled) return
    if (scrollSaveTimer) window.clearTimeout(scrollSaveTimer)
    scrollSaveTimer = window.setTimeout(() => {
      scrollSaveTimer = undefined
      if (trackingEnabled) persistProgress()
    }, 180)
  })
}

function onStageWheel(event: WheelEvent): void {
  if (
    isScrollMode.value
    || sheet.value
    || loading.value
    || chapterLoading.value
    || isSwappingChapter.value
    || !book.value
    || !chapter.value
    || event.ctrlKey
    || event.metaKey
  ) return
  event.preventDefault()
  if (!pageCount.value) return
  let delta = event.deltaY
  if (event.deltaMode === 1) delta *= 16
  else if (event.deltaMode === 2) delta *= window.innerHeight
  if (!delta) delta = event.deltaX
  if (!delta) return
  const now = performance.now()
  wheelAccumulator += delta
  if (wheelQuietTimer) window.clearTimeout(wheelQuietTimer)
  wheelQuietTimer = window.setTimeout(() => {
    wheelAccumulator = 0
    wheelQuietTimer = undefined
  }, 160)
  if (now < wheelCooldownUntil) return
  if (Math.abs(wheelAccumulator) < 36 || isFlipping.value) return
  const direction = wheelAccumulator > 0 ? 1 : -1
  wheelAccumulator = 0
  wheelCooldownUntil = now + 460
  if (direction > 0) {
    if (canNext.value) void nextPage()
  } else if (canPrev.value) {
    void prevPage()
  }
}

function flip(mutator: () => void): void {
  animateFlow.value = true
  isFlipping.value = true
  mutator()
  lastFraction.value = chapterFraction.value
  persistProgress()
  if (flipTimer) window.clearTimeout(flipTimer)
  flipTimer = window.setTimeout(() => { isFlipping.value = false }, prefersReducedMotion() ? 30 : 430)
}

async function nextPage(): Promise<void> {
  if (
    isScrollMode.value
    || !book.value || !chapter.value || loading.value || chapterLoading.value
    || isSwappingChapter.value || isFlipping.value || !pageCount.value
  ) return
  if (isSpread.value) {
    if (spreadIndex.value < spreadCount.value - 1) {
      flip(() => { spreadIndex.value += 1 })
      return
    }
  } else if (pageIndex.value < pageCount.value - 1) {
    flip(() => { pageIndex.value += 1 })
    return
  }
  if (chapter.value.nextChapter) await goToChapter(chapter.value.nextChapter, 'start')
  else persistProgress()
}

async function prevPage(): Promise<void> {
  if (
    isScrollMode.value
    || !book.value || !chapter.value || loading.value || chapterLoading.value
    || isSwappingChapter.value || isFlipping.value || !pageCount.value
  ) return
  if (isSpread.value) {
    if (spreadIndex.value > 0) {
      flip(() => { spreadIndex.value -= 1 })
      return
    }
  } else if (pageIndex.value > 0) {
    flip(() => { pageIndex.value -= 1 })
    return
  }
  if (chapter.value.previousChapter) await goToChapter(chapter.value.previousChapter, 'end')
}

function onFlowPointerDown(event: PointerEvent): void {
  if (event.pointerType !== 'touch' && event.pointerType !== 'pen') return
  pointerStart = { x: event.clientX, y: event.clientY, id: event.pointerId }
}

function onFlowPointerUp(event: PointerEvent): void {
  if (!pointerStart || pointerStart.id !== event.pointerId) return
  const dx = event.clientX - pointerStart.x
  const dy = event.clientY - pointerStart.y
  pointerStart = null
  if (Math.abs(dx) < 48 || Math.abs(dx) < Math.abs(dy) * 1.4) return
  if (dx < 0) void nextPage()
  else void prevPage()
}

function onFlowPointerCancel(): void {
  pointerStart = null
}

/* ------------------------------------------------------------------ */
/*  Loading a book / chapter                                           */
/* ------------------------------------------------------------------ */

function parseChapterParam(): number | null {
  const raw = route.params.chapter
  if (raw === undefined || raw === null || raw === '') return null
  const parsed = Number(raw)
  return Number.isInteger(parsed) && parsed > 0 ? parsed : -1
}

async function openBook(): Promise<void> {
  const id = ++requestId
  loading.value = true
  bookMissing.value = false
  chapterMissing.value = false
  error.value = ''
  book.value = null
  chapter.value = null
  pageCount.value = 0
  pageIndex.value = 0
  spreadIndex.value = 0
  scrollFraction.value = 0
  lastFraction.value = 0
  pendingReflowFraction = null
  trackingEnabled = false
  closeSheet(false)

  const currentSlug = slug.value
  if (!currentSlug) {
    bookMissing.value = true
    loading.value = false
    return
  }

  let restoreFraction: number | null = null
  let restoreToEnd = false
  let showResume = false

  try {
    let bookData = bookCache.get(currentSlug)
    if (!bookData) {
      bookData = await getReadingBook(currentSlug)
      bookCache.set(currentSlug, bookData)
    }
    if (id !== requestId) return
    book.value = bookData
    document.title = `${bookData.title} · 阅海 · 月海 Lunar Sea`

    const loaded = await readBookProgress(currentSlug)
    if (id !== requestId) return

    const requested = parseChapterParam()
    let targetChapter: number
    if (requested === null) {
      const target = getResumeTarget({ chapterCount: bookData.chapterCount }, loaded)
      targetChapter = target.chapterNumber
      if (target.restoreScroll) {
        restoreFraction = target.fraction
        showResume = true
      }
    } else if (requested < 1 || requested > bookData.chapterCount) {
      chapterMissing.value = true
      return
    } else {
      targetChapter = requested
      const atEnd = route.query.at === 'end'
      const fresh = route.query.fresh === '1' || route.query.fresh === 'true'
      if (atEnd) {
        restoreToEnd = true
      } else if (
        !fresh && loaded
        && loaded.chapterNumber === requested
        && loaded.chapterProgress >= 0.015
        && loaded.chapterProgress < 0.985
      ) {
        restoreFraction = clamp(loaded.chapterProgress)
        showResume = true
      }
    }

    let chapterData: ReadingChapter
    try {
      chapterData = await getReadingChapter(currentSlug, targetChapter)
    } catch (caught) {
      if (caught instanceof ReadingChapterNotFoundError) {
        chapterMissing.value = true
        return
      }
      throw caught
    }
    if (id !== requestId) return
    chapter.value = chapterData
    document.title = `${chapterData.chapterTitle} · ${chapterData.bookTitle} · 月海阅海`
    loading.value = false
    await nextTick()
    await waitForLayout()
    if (isScrollMode.value) {
      scrollFraction.value = clamp(restoreToEnd ? 1 : (restoreFraction ?? 0))
      lastFraction.value = scrollFraction.value
      await nextTick()
      applyScrollFraction(scrollFraction.value)
    } else {
      syncStageSize()
      await nextTick()
      await paginate({ restoreFraction, toEnd: restoreToEnd })
    }
    if (id !== requestId) return
    trackingEnabled = true
    if (showResume) announceResume()
    if (route.query.fresh || route.query.at) {
      void router.replace({
        name: 'reader',
        params: { slug: currentSlug, chapter: String(targetChapter) },
        query: {},
      })
    }
  } catch (caught) {
    if (id !== requestId) return
    if (caught instanceof ReadingBookNotFoundError) {
      bookMissing.value = true
    } else {
      error.value = getApiErrorMessage(caught, '书页暂时翻不开，请稍后再试')
    }
  } finally {
    if (id === requestId) loading.value = false
  }
}

/**
 * Load the next / previous chapter without replacing the reader instance.
 * The outgoing page stays on the desk while the request is in flight.
 * Measuring and settling the new column run in one microtask turn before the
 * next paint, so no loading skeleton or half-paginated frame is painted.
 * This avoids the whole-screen flash that a route keyed by route.path caused
 * on every chapter change.
 */
async function switchChapterFromRoute(): Promise<void> {
  if (loading.value) return
  if (chapterLoading.value) {
    chapterTransitionQueued = true
    return
  }
  const currentBook = book.value
  const currentSlug = slug.value
  if (!currentBook || currentBook.slug !== currentSlug) return
  const requested = parseChapterParam()
  const id = ++chapterLoadId
  chapterLoading.value = true
  isSwappingChapter.value = false
  try {
    await flushProgressNow()
    let targetChapter: number
    let restoreFraction: number | null = null
    let restoreToEnd = false
    let showResume = false

    if (requested === null) {
      const loaded = await readBookProgress(currentSlug)
      if (id !== chapterLoadId) return
      const target = getResumeTarget({ chapterCount: currentBook.chapterCount }, loaded)
      targetChapter = target.chapterNumber
      if (target.restoreScroll) {
        restoreFraction = target.fraction
        showResume = true
      }
    } else if (requested < 1 || requested > currentBook.chapterCount) {
      chapterMissing.value = true
      return
    } else {
      targetChapter = requested
      const atEnd = route.query.at === 'end'
      const fresh = route.query.fresh === '1' || route.query.fresh === 'true'
      if (atEnd) {
        restoreToEnd = true
      } else if (!fresh) {
        const loaded = await readBookProgress(currentSlug)
        if (id !== chapterLoadId) return
        if (
          loaded
          && loaded.chapterNumber === requested
          && loaded.chapterProgress >= 0.015
          && loaded.chapterProgress < 0.985
        ) {
          restoreFraction = clamp(loaded.chapterProgress)
          showResume = true
        }
      }
    }
    if (id !== chapterLoadId) return

    if (targetChapter === chapter.value?.chapterNumber) {
      if (route.query.fresh || route.query.at) {
        void router.replace({
          name: 'reader',
          params: { slug: currentSlug, chapter: String(targetChapter) },
          query: {},
        })
      }
      return
    }

    let chapterData: ReadingChapter
    try {
      chapterData = await getReadingChapter(currentSlug, targetChapter)
    } catch (caught) {
      if (caught instanceof ReadingChapterNotFoundError) {
        chapterMissing.value = true
        return
      }
      throw caught
    }
    if (id !== chapterLoadId || currentBook !== book.value) return

    // Swap only the paper flow. The cover, desk, header and dock stay put.
    animateFlow.value = false
    isSwappingChapter.value = true
    chapter.value = chapterData
    chapterMissing.value = false
    error.value = ''
    document.title = `${chapterData.chapterTitle} · ${chapterData.bookTitle} · 月海阅海`
    pageCount.value = 0
    pageIndex.value = 0
    spreadIndex.value = 0
    scrollFraction.value = 0
    lastFraction.value = 0
    pendingReflowFraction = null
    await nextTick()
    if (isScrollMode.value) {
      scrollFraction.value = clamp(restoreToEnd ? 1 : (restoreFraction ?? 0))
      lastFraction.value = scrollFraction.value
      await nextTick()
      applyScrollFraction(scrollFraction.value)
    } else {
      syncStageSize()
      await nextTick()
      await paginate({ restoreFraction, toEnd: restoreToEnd })
    }
    if (id !== chapterLoadId) return
    trackingEnabled = true
    await nextTick()
    requestAnimationFrame(() => {
      if (id !== chapterLoadId) return
      isSwappingChapter.value = false
      animateFlow.value = true
    })
    if (showResume) announceResume()
    if (route.query.fresh || route.query.at) {
      void router.replace({
        name: 'reader',
        params: { slug: currentSlug, chapter: String(targetChapter) },
        query: {},
      })
    }
  } catch (caught) {
    if (id !== chapterLoadId) return
    isSwappingChapter.value = false
    if (caught instanceof ReadingChapterNotFoundError) {
      chapterMissing.value = true
    } else {
      error.value = getApiErrorMessage(caught, '这一页暂时翻不开，请稍后再试')
    }
  } finally {
    if (id === chapterLoadId) {
      chapterLoading.value = false
      if (chapterTransitionQueued) {
        chapterTransitionQueued = false
        window.setTimeout(() => { void switchChapterFromRoute() }, 0)
      }
    }
  }
}

/* ------------------------------------------------------------------ */
/*  Sheets, keyboard, lifecycle                                        */
/* ------------------------------------------------------------------ */

function closeSheet(restoreFocus = true): void {
  if (!sheet.value) return
  sheet.value = null
  if (restoreFocus) {
    void nextTick(() => {
      if (lastFocused?.isConnected) lastFocused.focus()
    })
  }
}

function scrollCurrentTocIntoView(): void {
  const active = document.querySelector<HTMLElement>('.toc-item.is-current')
  active?.scrollIntoView({ block: 'center', behavior: 'auto' })
}

function openSheet(kind: Exclude<SheetKind, null>): void {
  if (!book.value) return
  lastFocused = document.activeElement instanceof HTMLElement ? document.activeElement : null
  if (kind === 'toc') {
    tocQuery.value = ''
    tocLimit.value = Math.max(60, (chapter.value?.chapterNumber ?? 1) + 15)
  }
  sheet.value = kind
  void nextTick(() => {
    sheetCloseButton.value?.focus()
    if (kind === 'toc') window.setTimeout(scrollCurrentTocIntoView, 140)
  })
}

async function goToChapter(chapterNumber: number, position: 'start' | 'end' = 'start'): Promise<void> {
  if (
    !book.value
    || chapterNumber < 1
    || chapterNumber > book.value.chapterCount
    || chapterLoading.value
  ) return
  if (chapterNumber === chapter.value?.chapterNumber) {
    closeSheet(false)
    if (position === 'start') {
      animateFlow.value = true
      spreadIndex.value = 0
      pageIndex.value = 0
      if (isScrollMode.value) {
        scrollFraction.value = 0
        lastFraction.value = 0
        await nextTick()
        applyScrollFraction(0)
      }
      persistProgress()
    }
    return
  }
  await flushProgressNow()
  closeSheet(false)
  await router.push({
    name: 'reader',
    params: { slug: book.value.slug, chapter: String(chapterNumber) },
    query: position === 'end' ? { at: 'end' } : { fresh: '1' },
  })
}

function goPreviousChapter(): void {
  const previous = chapter.value?.previousChapter
  if (previous) void goToChapter(previous, 'start')
}

function goNextChapter(): void {
  const next = chapter.value?.nextChapter
  if (next) void goToChapter(next, 'start')
}

function changeFontSize(delta: number): void {
  settings.fontSize = Math.min(FONT_SIZE_MAX, Math.max(FONT_SIZE_MIN, settings.fontSize + delta))
}

function changeBookSize(delta: number): void {
  settings.bookSize = Math.min(BOOK_SIZE_MAX, Math.max(BOOK_SIZE_MIN, settings.bookSize + delta))
}

function resetSettings(): void {
  Object.assign(settings, DEFAULT_SETTINGS)
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && sheet.value) {
    event.preventDefault()
    closeSheet()
    return
  }
  if (sheet.value) return
  if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey) return
  const target = event.target as HTMLElement | null
  if (target && (
    target.tagName === 'INPUT'
    || target.tagName === 'TEXTAREA'
    || target.tagName === 'SELECT'
    || target.isContentEditable
  )) return
  if (isScrollMode.value) {
    if (event.key === 'ArrowLeft') {
      const previous = chapter.value?.previousChapter
      if (previous) {
        event.preventDefault()
        void goToChapter(previous, 'start')
      }
      return
    }
    if (event.key === 'ArrowRight') {
      const next = chapter.value?.nextChapter
      if (next) {
        event.preventDefault()
        void goToChapter(next, 'start')
      }
      return
    }
    const el = scrollRef.value
    if (!el) return
    const interactive = target?.closest('button, a, [role="button"]')
    if (event.key === 'Home' || event.key === 'End') {
      event.preventDefault()
      el.scrollTo({
        top: event.key === 'Home' ? 0 : el.scrollHeight,
        behavior: prefersReducedMotion() ? 'auto' : 'smooth',
      })
    } else if (
      event.key === 'ArrowDown'
      || event.key === 'PageDown'
      || (event.key === ' ' && !interactive)
    ) {
      event.preventDefault()
      el.scrollBy({
        top: Math.max(120, Math.round(el.clientHeight * 0.82)),
        behavior: prefersReducedMotion() ? 'auto' : 'smooth',
      })
    } else if (event.key === 'ArrowUp' || event.key === 'PageUp') {
      event.preventDefault()
      el.scrollBy({
        top: -Math.max(120, Math.round(el.clientHeight * 0.82)),
        behavior: prefersReducedMotion() ? 'auto' : 'smooth',
      })
    }
    return
  }
  if (event.key === 'ArrowLeft' || event.key === 'PageUp') {
    if (canPrev.value) {
      event.preventDefault()
      void prevPage()
    }
  } else if (event.key === 'ArrowRight' || event.key === 'PageDown') {
    if (canNext.value) {
      event.preventDefault()
      void nextPage()
    }
  }
}

function onVisibilityChange(): void {
  if (document.visibilityState === 'hidden' && trackingEnabled) void flushProgressNow()
}

function onPageHide(): void {
  if (trackingEnabled) void flushProgressNow()
}

function onBeforeUnload(): void {
  persistLocalOnly()
}

watch(tocQuery, () => { tocLimit.value = 120 })

watch(
  () => route.params.chapter,
  (value, previous) => {
    if (value === previous) return
    if (String(route.params.slug) !== book.value?.slug) return
    if (loading.value) return
    void switchChapterFromRoute()
  },
)

watch(
  () => route.fullPath,
  () => {
    if (!sheet.value) return
    closeSheet(false)
  },
)

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('pagehide', onPageHide)
  window.addEventListener('beforeunload', onBeforeUnload)
  document.addEventListener('visibilitychange', onVisibilityChange)
  if (stageRef.value) {
    syncStageSize()
    stageObserver = new ResizeObserver((entries) => {
      const rect = entries[0]?.contentRect
      if (rect) updateStageSize(rect.width, rect.height)
    })
    stageObserver.observe(stageRef.value)
  }
  void openBook()
})

onBeforeUnmount(() => {
  const wasTracking = trackingEnabled
  requestId += 1
  chapterLoadId += 1
  chapterTransitionQueued = false
  trackingEnabled = false
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('pagehide', onPageHide)
  window.removeEventListener('beforeunload', onBeforeUnload)
  document.removeEventListener('visibilitychange', onVisibilityChange)
  stageObserver?.disconnect()
  stageObserver = null
  if (localTimer) window.clearTimeout(localTimer)
  if (serverTimer) window.clearTimeout(serverTimer)
  if (noticeTimer) window.clearTimeout(noticeTimer)
  if (reflowTimer) window.clearTimeout(reflowTimer)
  if (flipTimer) window.clearTimeout(flipTimer)
  if (wheelQuietTimer) window.clearTimeout(wheelQuietTimer)
  if (scrollSaveTimer) window.clearTimeout(scrollSaveTimer)
  if (scrollRaf) cancelAnimationFrame(scrollRaf)
  if (wasTracking) void flushProgressNow()
  else persistLocalOnly()
  restorePageStyles()
})
</script>

<template>
  <div
    class="reader-scene"
    :class="[
      `theme-${settings.theme}`,
      `mode-${layout.mode}`,
      { 'is-switching-chapter': isSwappingChapter },
    ]"
    :style="readerVars"
  >
    <header class="reader-top">
      <div class="reader-top__start">
        <RouterLink
          class="reader-round"
          :to="book ? bookDetailRoute : '/books'"
          aria-label="返回书籍详情"
        >
          <ReaderIcon name="arrow-left" :size="19" />
        </RouterLink>
        <div class="reader-top__book">
          <span class="reader-top__imprint">月海阅海 · 文库本</span>
          <RouterLink v-if="book" class="reader-top__title" :to="bookDetailRoute">
            {{ book.title }}
          </RouterLink>
          <span v-else class="reader-top__title">正在翻开书页</span>
        </div>
      </div>
      <div
        v-if="book && chapter && !loading && !error && !chapterMissing"
        class="reader-top__end"
      >
        <span class="reader-top__pct">全书 {{ formatProgressPercent(overallPercent) }}%</span>
        <span class="reader-top__mode">
          {{ isScrollMode ? '长卷竖读' : isSpread ? '双页摊开' : '单页翻阅' }}
        </span>
      </div>
      <span
        class="reader-top__line"
        :style="{ width: `${Math.max(0, Math.min(100, overallPercent))}%` }"
        aria-hidden="true"
      ></span>
    </header>

    <div ref="stageRef" class="reader-stage" @wheel="onStageWheel">
      <!-- Loading: an unopened pocket book on the desk -->
      <div v-if="loading" class="reader-loading" role="status" aria-live="polite">
        <div class="book-loading" aria-hidden="true">
          <div class="book-loading__page">
            <span class="book-loading__eyebrow"></span>
            <span class="book-loading__title"></span>
            <span class="book-loading__title book-loading__title--short"></span>
            <span v-for="line in 5" :key="line" class="book-loading__line"></span>
          </div>
          <div class="book-loading__page book-loading__page--right">
            <span
              v-for="line in 10"
              :key="line"
              class="book-loading__line"
              :class="{ 'book-loading__line--short': line === 10 }"
            ></span>
          </div>
        </div>
        <span class="visually-hidden">正在翻开这一章…</span>
      </div>

      <!-- Book or chapter vanished -->
      <section v-else-if="bookMissing || error" class="reader-message" role="alert">
        <span class="reader-message__icon"><ReaderIcon name="book" :size="26" /></span>
        <p class="reader-message__eyebrow" lang="en">
          {{ bookMissing ? 'LOST ON THE SHELF' : 'THE PAGE IS RESTING' }}
        </p>
        <h1>{{ bookMissing ? '这本书不在书架上' : '书页暂时翻不开' }}</h1>
        <p>
          {{
            bookMissing
              ? '它可能被重新归类，或暂时离开了阅海。回书库找一找吧。'
              : error
          }}
        </p>
        <div class="reader-message__actions">
          <button type="button" class="reader-message__button reader-message__button--solid" @click="openBook">
            再翻一次
          </button>
          <RouterLink to="/books" class="reader-message__button">
            <ReaderIcon name="book" :size="15" />
            回到书架
          </RouterLink>
        </div>
      </section>

      <section v-else-if="chapterMissing" class="reader-message" role="alert">
        <span class="reader-message__icon"><ReaderIcon name="book" :size="26" /></span>
        <p class="reader-message__eyebrow" lang="en">A MISSING LEAF</p>
        <h1>这一页没有找到</h1>
        <p>这一章可能被重新编排了。翻回目录，再找一页读下去吧。</p>
        <div class="reader-message__actions">
          <button
            v-if="book"
            type="button"
            class="reader-message__button reader-message__button--solid"
            @click="openSheet('toc')"
          >
            <ReaderIcon name="list" :size="15" />
            打开目录
          </button>
          <RouterLink v-if="book" class="reader-message__button" :to="bookDetailRoute">
            回到书籍
          </RouterLink>
        </div>
      </section>

      <!-- Vertical scroll: one long paper sheet read downward -->
      <div
        v-else-if="book && chapter && isScrollMode"
        ref="scrollRef"
        class="scroll-reader"
        role="region"
        aria-label="竖读正文"
        tabindex="-1"
        @scroll.passive="onScroll"
      >
        <article class="scroll-paper" :style="{ width: `${scrollPaperWidth}px` }">
          <header class="scroll-head">
            <span class="book-chapter-leaf__kicker">
              <i>CHAPTER</i>
              {{ String(chapter.chapterNumber).padStart(2, '0') }}
            </span>
            <h1 class="scroll-head__title">{{ chapter.chapterTitle }}</h1>
            <span class="scroll-head__ornament"></span>
            <p class="scroll-head__book">《{{ book.title }}》</p>
            <p class="scroll-head__meta">
              {{ chapterMinutes }} 分钟读完 · {{ chapter.characterCount.toLocaleString('zh-CN') }} 字
            </p>
          </header>

          <div class="book-prose" v-html="sanitizeChapterHtml(chapter.contentHtml)"></div>

          <footer class="book-endmark scroll-endmark" aria-hidden="true">
            <div class="book-endmark__rule"><span></span><i></i><span></span></div>
            <p>{{ chapter.nextChapter ? '本章完' : '全书完' }}</p>
            <small>
              {{
                chapter.nextChapter
                  ? '向下继续，下一章在等您。'
                  : '谢谢你读到这里，海风把这一页轻轻合上。'
              }}
            </small>
          </footer>

          <div v-if="chapter.nextChapter" class="scroll-next">
            <span>下一章</span>
            <button type="button" @click="goNextChapter">
              <strong>{{ nextSummary?.title ?? `第 ${chapter.nextChapter} 章` }}</strong>
              <ReaderIcon name="arrow-right" :size="16" />
            </button>
          </div>
          <div v-else class="scroll-fin">
            <span>全书终章</span>
            <RouterLink :to="bookDetailRoute">回到书籍详情</RouterLink>
          </div>
        </article>
        <div class="scroll-rail" aria-hidden="true">
          <i :style="{ height: `${Math.round(chapterFraction * 100)}%` }"></i>
        </div>
      </div>

      <!-- The book: two facing paper pages, or one on narrow screens -->
      <div
        v-else-if="book && chapter"
        class="book"
        :class="[`is-${layout.mode}`, { 'is-flipping': isFlipping }]"
        :style="{ width: `${layout.spreadW}px`, height: `${layout.spreadH}px` }"
      >
        <span class="book-cover" aria-hidden="true"></span>
        <span class="book-ribbon" aria-hidden="true"></span>

        <div class="book-pages" aria-hidden="true">
          <div class="book-page book-page--left"></div>
          <div class="book-page book-page--right"></div>
        </div>
        <span v-if="isSpread" class="book-gutter" aria-hidden="true"></span>

        <div v-if="showInterleaf" class="book-interleaf" aria-hidden="true">
          <span class="book-interleaf__imprint">
            月海文库
            <small>LUNAR SEA LIBRARY</small>
          </span>
          <span class="book-interleaf__rule"></span>
          <span class="book-interleaf__title">{{ book.title }}</span>
          <span class="book-interleaf__author">{{ book.author }}</span>
          <span class="book-interleaf__chapter">第 {{ chapter.chapterNumber }} 章</span>
        </div>

        <template v-if="isSpread">
          <template v-if="!showInterleaf">
            <div
              class="book-running book-running--left"
              :style="chromeStyle('left')"
              aria-hidden="true"
            >
              {{ book.title }}
            </div>
            <div
              v-if="isValidPage(leftPageIndex)"
              class="book-folio book-folio--left"
              :style="chromeStyle('left')"
              aria-hidden="true"
            >
              {{ folio(leftPageIndex) }}
            </div>
          </template>
          <div
            v-if="isValidPage(rightPageIndex)"
            class="book-running book-running--right"
            :style="chromeStyle('right')"
            aria-hidden="true"
          >
            {{ chapter.chapterTitle }}
          </div>
          <div
            v-if="isValidPage(rightPageIndex)"
            class="book-folio book-folio--right"
            :style="chromeStyle('right')"
            aria-hidden="true"
          >
            {{ folio(rightPageIndex) }}
          </div>
        </template>
        <template v-else>
          <div class="book-running book-running--single" :style="chromeStyle('right')" aria-hidden="true">
            {{ runningTitle }}
          </div>
          <div class="book-folio book-folio--single" :style="chromeStyle('right')" aria-hidden="true">
            {{ folio(pageIndex) }}
          </div>
        </template>

        <div class="book-viewport" :style="viewportStyle">
          <div
            ref="flowRef"
            class="book-flow"
            :class="{ 'is-snap': !animateFlow }"
            :style="flowStyle"
            aria-label="正文"
            @pointerdown="onFlowPointerDown"
            @pointerup="onFlowPointerUp"
            @pointercancel="onFlowPointerCancel"
          >
            <header class="book-chapter-leaf" aria-hidden="true">
              <span class="book-chapter-leaf__kicker">
                <i>CHAPTER</i>
                {{ String(chapter.chapterNumber).padStart(2, '0') }}
              </span>
              <h1 class="book-chapter-leaf__title">{{ chapter.chapterTitle }}</h1>
              <span class="book-chapter-leaf__ornament"></span>
              <p class="book-chapter-leaf__book">《{{ book.title }}》</p>
              <p class="book-chapter-leaf__meta">
                {{ chapterMinutes }} 分钟读完 · {{ chapter.characterCount.toLocaleString('zh-CN') }} 字
              </p>
              <span class="book-chapter-leaf__next">
                <i>{{ chapter.nextChapter ? 'NEXT' : 'FIN' }}</i>
                {{
                  chapter.nextChapter
                    ? '下一章 · ' + (nextSummary?.title ?? `第 ${chapter.nextChapter} 章`)
                    : '已是全书最后一章'
                }}
              </span>
            </header>

            <div class="book-prose" v-html="sanitizeChapterHtml(chapter.contentHtml)"></div>

            <footer class="book-endmark" aria-hidden="true">
              <div class="book-endmark__rule"><span></span><i></i><span></span></div>
              <p>{{ chapter.nextChapter ? '本章完' : '全书完' }}</p>
              <small>
                {{
                  chapter.nextChapter
                    ? '翻过这一页，下一章继续。'
                    : '谢谢你读到这里，海风把这一页轻轻合上。'
                }}
              </small>
            </footer>
          </div>
        </div>
      </div>
    </div>

    <footer class="reader-dock-wrap">
      <nav
        v-if="book && chapter && !loading && !error && !chapterMissing && (isScrollMode || pageCount)"
        class="reader-dock"
        aria-label="翻页与阅读工具"
      >
        <template v-if="isScrollMode">
          <button
            type="button"
            class="dock-btn dock-btn--turn"
            :disabled="!chapter.previousChapter"
            aria-label="上一章"
            @click="goPreviousChapter"
          >
            <ReaderIcon name="chevron-left" :size="18" />
          </button>
          <div class="dock-page" role="status" aria-live="polite">
            <span class="dock-page__label">竖读 · {{ scrollPercent }}%</span>
            <span class="dock-page__sub">
              第 {{ chapter.chapterNumber }} / {{ chapter.totalChapters }} 章 · 向下滚动
            </span>
          </div>
          <button
            type="button"
            class="dock-btn dock-btn--turn"
            :disabled="!chapter.nextChapter"
            aria-label="下一章"
            @click="goNextChapter"
          >
            <ReaderIcon name="chevron-right" :size="18" />
          </button>
        </template>
        <template v-else>
          <button
            type="button"
            class="dock-btn dock-btn--turn"
            :disabled="!canPrev"
            :aria-label="prevAriaLabel"
            @click="prevPage"
          >
            <ReaderIcon name="chevron-left" :size="18" />
          </button>
          <div class="dock-page" role="status" aria-live="polite">
            <span class="dock-page__label">{{ pageRangeLabel }}</span>
            <span class="dock-page__sub">
              共 {{ pageCount }} 页 · 第 {{ chapter.chapterNumber }} / {{ chapter.totalChapters }} 章
            </span>
          </div>
          <button
            type="button"
            class="dock-btn dock-btn--turn"
            :disabled="!canNext"
            :aria-label="nextAriaLabel"
            @click="nextPage"
          >
            <ReaderIcon name="chevron-right" :size="18" />
          </button>
        </template>
        <span class="dock-rule" aria-hidden="true"></span>
        <button type="button" class="dock-btn" aria-haspopup="dialog" @click="openSheet('toc')">
          <ReaderIcon name="list" :size="16" />
          <span>目录</span>
        </button>
        <button
          type="button"
          class="dock-btn"
          aria-haspopup="dialog"
          aria-label="阅读版式"
          @click="openSheet('settings')"
        >
          <span class="dock-aa" aria-hidden="true">Aa</span>
          <span>版式</span>
        </button>
      </nav>
    </footer>

    <Transition name="reader-toast">
      <div v-if="resumeNotice" class="reader-toast" role="status">
        <ReaderIcon name="book" :size="15" />
        <span>已回到上次读到的这一页</span>
      </div>
    </Transition>

    <Transition name="sheet">
      <div v-if="sheet" class="reader-sheet-layer" @click.self="closeSheet()">
        <aside
          class="reader-sheet"
          :class="{ 'reader-sheet--settings': sheet === 'settings' }"
          role="dialog"
          aria-modal="true"
          :aria-label="sheet === 'toc' ? '目录' : '阅读设置'"
        >
          <header class="sheet-head">
            <div>
              <p class="sheet-eyebrow" lang="en">
                {{ sheet === 'toc' ? 'CONTENTS' : 'READING PREFERENCES' }}
              </p>
              <h2>{{ sheet === 'toc' ? '目录' : '阅读版式' }}</h2>
            </div>
            <button
              ref="sheetCloseButton"
              type="button"
              class="sheet-close"
              aria-label="关闭"
              @click="closeSheet()"
            >
              <ReaderIcon name="close" :size="20" />
            </button>
          </header>

          <!-- Table of contents -->
          <template v-if="sheet === 'toc'">
            <div class="sheet-book">
              <p>{{ book?.title }}</p>
              <span>{{ book?.author }}</span>
            </div>
            <label class="toc-search">
              <ReaderIcon name="search" :size="16" />
              <span class="visually-hidden">搜索章节</span>
              <input
                v-model="tocQuery"
                type="search"
                autocomplete="off"
                placeholder="搜索章节标题或章号"
              />
              <button
                v-if="tocQuery"
                type="button"
                aria-label="清除章节搜索"
                @click="tocQuery = ''"
              >
                <ReaderIcon name="close" :size="13" />
              </button>
            </label>
            <div class="toc-meta">
              <span>{{ tocQuery.trim() ? `找到 ${filteredToc.length} 章` : '全书目录' }}</span>
              <span v-if="chapter">第 {{ chapter.chapterNumber }} / {{ chapter.totalChapters }} 章</span>
            </div>

            <div v-if="visibleToc.length" class="toc-list">
              <button
                v-for="item in visibleToc"
                :key="item.chapterNumber"
                type="button"
                class="toc-item"
                :class="{ 'is-current': item.chapterNumber === chapter?.chapterNumber }"
                @click="goToChapter(item.chapterNumber)"
              >
                <span class="toc-item__no">{{ String(item.chapterNumber).padStart(2, '0') }}</span>
                <span class="toc-item__title">{{ item.title }}</span>
                <span
                  v-if="item.chapterNumber === chapter?.chapterNumber"
                  class="toc-item__current"
                >
                  在读
                </span>
              </button>
            </div>
            <div v-else class="toc-empty">
              <p>目录里没有找到这一章。</p>
              <button type="button" @click="tocQuery = ''">清除搜索</button>
            </div>

            <div v-if="tocRemaining > 0" class="toc-more">
              <button type="button" @click="tocLimit += 200">
                再显示 {{ Math.min(200, tocRemaining) }} 章
                <ReaderIcon name="chevron-down" :size="14" />
              </button>
              <span>已显示 {{ visibleToc.length }} / {{ filteredToc.length }}</span>
            </div>
            <p v-else-if="visibleToc.length" class="toc-footnote">
              — 共 {{ filteredToc.length }} 章，已经到底了 —
            </p>
          </template>

          <!-- Reading preferences -->
          <template v-else>
            <div class="settings-scroll">
              <div class="settings-preview">
                <p class="settings-preview__eyebrow" lang="en">PREVIEW</p>
                <p class="settings-preview__text">让文字慢下来，<br />让夜晚长一点。</p>
                <span class="settings-preview__folio" aria-hidden="true">012</span>
              </div>

              <section class="settings-group">
                <div class="settings-label">
                  <span>阅读模式</span>
                  <span class="settings-label__value">自动 / 双页 / 单页 / 竖读</span>
                </div>
                <div class="settings-segment settings-segment--modes" role="radiogroup" aria-label="阅读模式">
                  <button
                    v-for="option in READ_MODE_OPTIONS"
                    :key="option.id"
                    type="button"
                    role="radio"
                    :class="{ 'is-active': settings.mode === option.id }"
                    :aria-checked="settings.mode === option.id"
                    @click="settings.mode = option.id"
                  >
                    {{ option.label }}
                  </button>
                </div>
                <p class="mode-hint">{{ modeHint }}</p>
              </section>

              <section class="settings-group">
                <div class="settings-label">
                  <span>书本大小</span>
                  <span class="settings-label__value">{{ settings.bookSize }}%</span>
                </div>
                <div class="font-size-row">
                  <button
                    type="button"
                    :disabled="settings.bookSize <= BOOK_SIZE_MIN"
                    aria-label="缩小书本"
                    @click="changeBookSize(-2)"
                  >
                    <ReaderIcon name="minus" :size="17" />
                  </button>
                  <input
                    v-model.number="settings.bookSize"
                    type="range"
                    :min="BOOK_SIZE_MIN"
                    :max="BOOK_SIZE_MAX"
                    step="1"
                    aria-label="书本大小"
                  />
                  <button
                    type="button"
                    :disabled="settings.bookSize >= BOOK_SIZE_MAX"
                    aria-label="放大书本"
                    @click="changeBookSize(2)"
                  >
                    <ReaderIcon name="plus" :size="17" />
                  </button>
                </div>
                <p class="mode-hint">纸页的宽高比例；竖读时控制正文栏宽</p>
              </section>

              <section class="settings-group">
                <div class="settings-label">
                  <span>书桌与纸色</span>
                  <span class="settings-label__value">{{ theme.label }}</span>
                </div>
                <div class="theme-options" role="radiogroup" aria-label="阅读背景">
                  <button
                    v-for="option in themeOptions"
                    :key="option.id"
                    type="button"
                    class="theme-option"
                    :class="{ 'is-active': settings.theme === option.id }"
                    role="radio"
                    :aria-checked="settings.theme === option.id"
                    :aria-label="option.label"
                    :style="{ '--sw-bg': option.bg, '--sw-accent': option.accent, '--sw-ink': option.text }"
                    @click="settings.theme = option.id"
                  >
                    <span class="theme-option__disc"><i></i></span>
                    <span>{{ option.label }}</span>
                  </button>
                </div>
              </section>

              <section class="settings-group">
                <div class="settings-label">
                  <span>字体</span>
                </div>
                <div class="settings-segment" role="group" aria-label="正文字体">
                  <button
                    type="button"
                    :class="{ 'is-active': settings.fontFamily === 'serif' }"
                    :aria-pressed="settings.fontFamily === 'serif'"
                    @click="settings.fontFamily = 'serif'"
                  >
                    <span class="settings-segment__serif" aria-hidden="true">宋</span>
                    宋体
                  </button>
                  <button
                    type="button"
                    :class="{ 'is-active': settings.fontFamily === 'sans' }"
                    :aria-pressed="settings.fontFamily === 'sans'"
                    @click="settings.fontFamily = 'sans'"
                  >
                    <span class="settings-segment__sans" aria-hidden="true">黑</span>
                    黑体
                  </button>
                </div>
              </section>

              <section class="settings-group">
                <div class="settings-label">
                  <span>字号</span>
                  <span class="settings-label__value">{{ settings.fontSize }} px</span>
                </div>
                <div class="font-size-row">
                  <button
                    type="button"
                    :disabled="settings.fontSize <= FONT_SIZE_MIN"
                    aria-label="减小字号"
                    @click="changeFontSize(-1)"
                  >
                    <ReaderIcon name="minus" :size="17" />
                  </button>
                  <input
                    v-model.number="settings.fontSize"
                    type="range"
                    :min="FONT_SIZE_MIN"
                    :max="FONT_SIZE_MAX"
                    step="1"
                    aria-label="字号"
                  />
                  <button
                    type="button"
                    :disabled="settings.fontSize >= FONT_SIZE_MAX"
                    aria-label="增大字号"
                    @click="changeFontSize(1)"
                  >
                    <ReaderIcon name="plus" :size="17" />
                  </button>
                </div>
              </section>

              <section class="settings-group settings-group--last">
                <div class="settings-label">
                  <span>行距</span>
                </div>
                <div class="settings-segment" role="group" aria-label="正文行距">
                  <button
                    v-for="option in LINE_HEIGHT_OPTIONS"
                    :key="option.value"
                    type="button"
                    :class="{ 'is-active': Math.abs(settings.lineHeight - option.value) < 0.01 }"
                    :aria-pressed="Math.abs(settings.lineHeight - option.value) < 0.01"
                    @click="settings.lineHeight = option.value"
                  >
                    {{ option.label }}
                  </button>
                </div>
              </section>
            </div>

            <footer class="settings-foot">
              <p>
                <ReaderIcon :name="auth.mode === 'api' ? 'check' : 'book'" :size="14" />
                <span>{{ syncNote }}</span>
              </p>
              <button type="button" @click="resetSettings">恢复默认</button>
            </footer>
          </template>
        </aside>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.reader-scene {
  position: fixed;
  inset: 0;
  z-index: 30;
  display: flex;
  flex-direction: column;
  height: 100dvh;
  max-height: 100dvh;
  overflow: hidden;
  background: var(--reader-desk);
  color: var(--reader-ui-text);
  font-family: var(--font-reading-sans);
  -webkit-font-smoothing: antialiased;
  isolation: isolate;
}

.reader-scene::before {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
  background:
    radial-gradient(ellipse 68% 55% at 50% 38%, rgba(255, 255, 255, .13), transparent 68%),
    repeating-linear-gradient(97deg, rgba(255, 255, 255, .018) 0 1px, transparent 1px 6px),
    linear-gradient(180deg, rgba(0, 0, 0, .16), transparent 22%, transparent 76%, rgba(0, 0, 0, .2));
  mix-blend-mode: soft-light;
}

.reader-scene button,
.reader-scene input {
  font: inherit;
}

.reader-scene button {
  cursor: pointer;
}

.reader-scene button:focus-visible,
.reader-scene a:focus-visible {
  outline: 2px solid var(--reader-accent);
  outline-offset: 3px;
}

/* ---------------------------------------------------------------- */
/*  Desk chrome                                                      */
/* ---------------------------------------------------------------- */

.reader-top {
  position: relative;
  z-index: 20;
  display: flex;
  flex: 0 0 56px;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 0 clamp(14px, 3vw, 32px);
  color: var(--reader-ui-text);
}

.reader-top::before {
  content: '';
  position: absolute;
  inset: 0;
  z-index: -1;
  pointer-events: none;
  background: linear-gradient(180deg, rgba(0, 0, 0, .27), transparent);
}

.reader-top__start {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.reader-round {
  display: grid;
  flex: none;
  place-items: center;
  width: 36px;
  height: 36px;
  border: 1px solid var(--reader-ui-border);
  border-radius: 50%;
  background: var(--reader-ui-bg);
  color: var(--reader-ui-text);
  backdrop-filter: blur(12px);
  transition: background 180ms ease, border-color 180ms ease, transform 180ms ease;
}

.reader-round:hover {
  border-color: rgba(255, 255, 255, .3);
  background: var(--reader-ui-hover);
  transform: translateX(-1px);
}

.reader-top__book {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.reader-top__imprint {
  color: var(--reader-ui-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 8.5px;
  letter-spacing: .12em;
  line-height: 1.2;
  white-space: nowrap;
}

.reader-top__title {
  overflow: hidden;
  max-width: min(38vw, 440px);
  color: var(--reader-ui-text);
  font-family: var(--font-reading-serif);
  font-size: 14px;
  font-weight: 600;
  letter-spacing: .02em;
  line-height: 1.35;
  text-decoration: none;
  text-overflow: ellipsis;
  white-space: nowrap;
}

a.reader-top__title:hover {
  color: #fff;
}

.reader-top__end {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 12px;
}

.reader-top__pct {
  color: var(--reader-ui-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 10px;
  letter-spacing: .04em;
  white-space: nowrap;
}

.reader-top__mode {
  padding: 4px 9px;
  border: 1px solid var(--reader-ui-border);
  border-radius: 999px;
  color: var(--reader-ui-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 8px;
  letter-spacing: .09em;
  white-space: nowrap;
}

.reader-top__line {
  position: absolute;
  bottom: 0;
  left: 0;
  height: 1.5px;
  max-width: 100%;
  pointer-events: none;
  background: var(--reader-accent);
  opacity: .9;
  transition: width 360ms cubic-bezier(.22, .8, .25, 1);
}

.reader-dock-wrap {
  position: relative;
  z-index: 20;
  display: flex;
  flex: 0 0 72px;
  align-items: flex-end;
  justify-content: center;
  padding: 6px 16px 14px;
  pointer-events: none;
}

.reader-dock {
  display: flex;
  align-items: center;
  gap: 2px;
  padding: 5px 7px;
  border: 1px solid var(--reader-ui-border);
  border-radius: 999px;
  background: var(--reader-ui-bg);
  box-shadow: 0 10px 28px rgba(0, 0, 0, .28);
  color: var(--reader-ui-text);
  pointer-events: auto;
  backdrop-filter: blur(16px) saturate(125%);
}

.dock-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 34px;
  min-width: 34px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 999px;
  background: transparent;
  color: var(--reader-ui-muted);
  font-family: var(--font-reading-sans);
  font-size: 11px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  transition: color 160ms ease, background 160ms ease;
}

.dock-btn:hover:not(:disabled) {
  background: var(--reader-ui-hover);
  color: var(--reader-ui-text);
}

.dock-btn:disabled {
  cursor: default;
  opacity: .27;
}

.dock-btn--turn {
  width: 34px;
  padding: 0;
  color: var(--reader-ui-text);
}

.dock-page {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-width: 128px;
  padding: 0 8px;
  line-height: 1.15;
  text-align: center;
}

.dock-page__label {
  color: var(--reader-ui-text);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 10.5px;
  letter-spacing: .05em;
  white-space: nowrap;
}

.dock-page__sub {
  margin-top: 3px;
  color: var(--reader-ui-muted);
  font-family: var(--font-reading-sans);
  font-size: 8.5px;
  letter-spacing: .02em;
  white-space: nowrap;
}

.dock-rule {
  width: 1px;
  height: 18px;
  margin: 0 4px;
  background: var(--reader-ui-border);
}

.dock-aa {
  font-family: Georgia, 'Times New Roman', serif;
  font-size: 14px;
  font-weight: 600;
  line-height: 1;
}

/* ---------------------------------------------------------------- */
/*  Stage, messages, loading                                         */
/* ---------------------------------------------------------------- */

.reader-stage {
  position: relative;
  z-index: 2;
  display: flex;
  flex: 1 1 auto;
  align-items: center;
  justify-content: center;
  min-height: 0;
}

.reader-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 18px;
  width: 100%;
  height: 100%;
}

.book-loading {
  display: flex;
  width: min(860px, 76vw);
  height: min(580px, 66vh);
  overflow: hidden;
  border-radius: 6px;
  background: var(--reader-paper);
  box-shadow: 0 36px 60px rgba(0, 0, 0, .4), 0 10px 20px rgba(0, 0, 0, .25);
}

.book-loading__page {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 14px;
  padding: 13% 11%;
  background-color: var(--reader-paper);
  background-image: radial-gradient(120% 78% at 14% 0%, var(--reader-paper-glow), transparent 54%);
}

.book-loading__page--right {
  border-left: 1px solid var(--reader-gutter);
}

.book-loading__eyebrow,
.book-loading__title,
.book-loading__line {
  display: block;
  border-radius: 3px;
  background: linear-gradient(90deg, var(--reader-skeleton) 25%, color-mix(in srgb, var(--reader-skeleton) 55%, var(--reader-paper)) 50%, var(--reader-skeleton) 75%);
  background-size: 220% 100%;
  animation: reader-shimmer 1.8s ease-in-out infinite;
}

.book-loading__eyebrow { width: 26%; height: 8px; margin-bottom: 12px; }
.book-loading__title { width: 76%; height: 25px; }
.book-loading__title--short { width: 48%; margin-bottom: 20px; }
.book-loading__line { width: 100%; height: 10px; opacity: .75; }
.book-loading__line--short { width: 62%; }

@keyframes reader-shimmer {
  from { background-position: 100% 0; }
  to { background-position: -120% 0; }
}

.reader-message {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: min(460px, calc(100vw - 40px));
  margin: auto;
  padding: 34px 30px 30px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 12px;
  background: var(--reader-panel);
  box-shadow: 0 26px 54px rgba(0, 0, 0, .3);
  color: var(--reader-panel-text);
  text-align: center;
}

.reader-message__icon {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  margin-bottom: 15px;
  border-radius: 50%;
  background: var(--reader-accent-soft);
  color: var(--reader-accent);
}

.reader-message__eyebrow {
  margin: 0 0 8px;
  color: var(--reader-panel-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 9px;
  letter-spacing: .17em;
}

.reader-message h1 {
  margin: 0 0 10px;
  font-family: var(--font-reading-serif);
  font-size: 25px;
  font-weight: 650;
  letter-spacing: .02em;
  line-height: 1.35;
}

.reader-message p:not(.reader-message__eyebrow) {
  margin: 0;
  color: var(--reader-panel-muted);
  font-size: 13px;
  line-height: 1.85;
}

.reader-message__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 22px;
}

.reader-message__button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 15px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 999px;
  background: transparent;
  color: var(--reader-panel-text);
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
  transition: background 160ms ease, transform 160ms ease;
}

.reader-message__button:hover {
  background: var(--reader-panel-hover);
  transform: translateY(-1px);
}

.reader-message__button--solid {
  border-color: transparent;
  background: var(--reader-accent);
  color: var(--reader-accent-contrast);
}

.reader-message__button--solid:hover {
  background: var(--reader-accent);
  filter: brightness(1.06);
}

/* ---------------------------------------------------------------- */
/*  The paper object: cover, pages, gutter, ribbon                   */
/* ---------------------------------------------------------------- */

.book {
  position: relative;
  flex: none;
  isolation: isolate;
  color: var(--reader-ink);
}

.book-cover {
  position: absolute;
  inset: -10px -11px -12px;
  z-index: 0;
  border-radius: 8px;
  background:
    linear-gradient(135deg, color-mix(in srgb, var(--reader-cover) 84%, white) 0%, var(--reader-cover) 38%, color-mix(in srgb, var(--reader-cover) 74%, black) 100%);
  box-shadow:
    0 34px 58px rgba(0, 0, 0, .44),
    0 10px 20px rgba(0, 0, 0, .3),
    inset 0 0 0 1px rgba(255, 255, 255, .1);
}

.book-cover::before {
  content: '';
  position: absolute;
  inset: 5px;
  border: 1px solid rgba(217, 187, 132, .28);
  border-radius: 5px;
}

.book::after {
  content: '';
  position: absolute;
  right: 9px;
  bottom: -8px;
  left: 9px;
  z-index: 0;
  height: 8px;
  border-radius: 0 0 3px 3px;
  background: repeating-linear-gradient(180deg, var(--reader-paper-edge) 0 1px, var(--reader-paper) 1px 2px, var(--reader-paper-edge) 2px 3px);
  box-shadow: 0 3px 6px rgba(0, 0, 0, .22);
  opacity: .85;
}

.book-pages {
  position: absolute;
  inset: 0;
  z-index: 1;
  display: grid;
  grid-template-columns: 1fr 1fr;
}

.book.is-single .book-pages {
  grid-template-columns: 1fr;
}

.book.is-single .book-page--left {
  display: none;
}

.book-page {
  position: relative;
  overflow: hidden;
  min-width: 0;
  background-color: var(--reader-paper);
  background-image:
    radial-gradient(120% 78% at 14% 0%, var(--reader-paper-glow), transparent 54%),
    repeating-linear-gradient(0deg, var(--reader-paper-lines) 0 1px, transparent 1px 3px),
    repeating-linear-gradient(90deg, var(--reader-paper-lines) 0 1px, transparent 1px 4px);
}

.book.is-spread .book-page--left {
  border-radius: 4px 0 0 4px;
  box-shadow:
    inset -26px 0 30px -21px var(--reader-gutter),
    inset 1px 0 0 rgba(255, 255, 255, .25);
}

.book.is-spread .book-page--right {
  border-radius: 0 4px 4px 0;
  box-shadow:
    inset 26px 0 30px -21px var(--reader-gutter),
    inset -1px 0 0 rgba(255, 255, 255, .2);
}

.book.is-single .book-page--right {
  border-radius: 5px;
  box-shadow:
    inset 0 0 0 1px rgba(255, 255, 255, .14),
    inset 0 0 70px rgba(32, 18, 5, .05);
}

.book-gutter {
  position: absolute;
  top: 0;
  bottom: 0;
  left: calc(var(--page-w) - 1px);
  z-index: 4;
  width: 2px;
  pointer-events: none;
  background: linear-gradient(180deg, transparent, var(--reader-gutter) 12% 88%, transparent);
  opacity: .55;
}

.book-ribbon {
  position: absolute;
  top: -8px;
  z-index: 5;
  width: 17px;
  height: 82px;
  pointer-events: none;
  background: linear-gradient(180deg, var(--reader-accent), color-mix(in srgb, var(--reader-accent) 70%, #000));
  clip-path: polygon(0 0, 100% 0, 100% 100%, 50% 85%, 0 100%);
  filter: drop-shadow(0 3px 3px rgba(0, 0, 0, .22));
  opacity: .92;
}

.book.is-spread .book-ribbon {
  left: calc(var(--spread-w) - var(--pad-x) / 2 - 8px);
}

.book.is-single .book-ribbon {
  left: calc(var(--page-w) - var(--pad-x) / 2 - 8px);
}

/* Chapter interleaf on the blank left-hand page of every opening spread */
.book-interleaf {
  position: absolute;
  top: 0;
  left: 0;
  z-index: 5;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: var(--page-w);
  height: var(--page-h);
  padding: 12% 11%;
  box-sizing: border-box;
  color: var(--reader-ink);
  pointer-events: none;
  text-align: center;
}

.book-interleaf__imprint {
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: 11px;
  letter-spacing: .18em;
  line-height: 1.3;
}

.book-interleaf__imprint small {
  display: block;
  margin-top: 6px;
  color: var(--reader-faint);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 7.5px;
  letter-spacing: .26em;
}

.book-interleaf__rule {
  position: relative;
  width: 42px;
  height: 1px;
  margin: 31px 0 26px;
  background: var(--reader-accent);
  opacity: .65;
}

.book-interleaf__rule::after {
  content: '';
  position: absolute;
  top: -2px;
  left: 50%;
  width: 5px;
  height: 5px;
  margin-left: -2.5px;
  background: var(--reader-accent);
  opacity: .85;
  transform: rotate(45deg);
}

.book-interleaf__title {
  display: -webkit-box;
  overflow: hidden;
  max-width: 100%;
  color: var(--reader-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(22px, 2.1vw, 30px);
  font-weight: 600;
  letter-spacing: .04em;
  line-height: 1.5;
  text-wrap: balance;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
}

.book-interleaf__author {
  margin-top: 14px;
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: 12.5px;
  letter-spacing: .08em;
  line-height: 1.5;
}

.book-interleaf__chapter {
  margin-top: 34px;
  color: var(--reader-faint);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 9.5px;
  letter-spacing: .16em;
}

/* Running heads and folios drawn outside the text column */
.book-running,
.book-folio {
  position: absolute;
  z-index: 6;
  overflow: hidden;
  height: 18px;
  color: var(--reader-muted);
  font-size: 9.5px;
  line-height: 1.3;
  white-space: nowrap;
  pointer-events: none;
  text-overflow: ellipsis;
  opacity: .78;
}

.book-running {
  top: var(--chrome-top);
  font-family: var(--font-reading-sans);
  letter-spacing: .09em;
}

.book-running--right,
.book-running--single {
  text-align: right;
}

.book-running--single {
  text-align: left;
}

.book-folio {
  bottom: var(--chrome-bottom);
  font-family: var(--font-mono, ui-monospace, monospace);
  letter-spacing: .12em;
}

.book-folio::before {
  content: '— ';
  opacity: .55;
}

.book-folio::after {
  content: ' —';
  opacity: .55;
}

.book-folio--left {
  text-align: left;
}

.book-folio--right {
  text-align: right;
}

.book-folio--single {
  text-align: center;
}

/* ---------------------------------------------------------------- */
/*  Column pagination                                                */
/* ---------------------------------------------------------------- */

.book-viewport {
  position: absolute;
  z-index: 2;
  overflow: hidden;
}

.book-flow {
  display: block;
  margin: 0;
  column-fill: auto;
  -webkit-column-fill: auto;
  transition: transform 440ms cubic-bezier(.22, .78, .22, 1);
  will-change: transform;
}

.book-flow.is-snap {
  transition: none;
}

.book-chapter-leaf {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  justify-content: center;
  width: 100%;
  height: var(--content-h);
  margin: 0;
  padding: 2% 0 5%;
  box-sizing: border-box;
  break-after: column;
  break-inside: avoid;
  color: var(--reader-ink);
}

.book-chapter-leaf__kicker {
  display: flex;
  align-items: center;
  gap: 9px;
  color: var(--reader-accent);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 10px;
  letter-spacing: .13em;
  line-height: 1.2;
}

.book-chapter-leaf__kicker i {
  font-style: normal;
  font-size: 8px;
  letter-spacing: .2em;
  opacity: .72;
}

.book-chapter-leaf__kicker::before {
  content: '';
  display: block;
  width: 22px;
  height: 1px;
  background: var(--reader-accent);
  opacity: .6;
}

.book-chapter-leaf__title {
  display: -webkit-box;
  overflow: hidden;
  max-width: 100%;
  margin: 22px 0 0;
  color: var(--reader-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(27px, 2.8vw, 44px);
  font-weight: 650;
  letter-spacing: -.005em;
  line-height: 1.36;
  text-wrap: balance;
  word-break: break-word;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 4;
}

.book-chapter-leaf__ornament {
  display: block;
  width: 72px;
  height: 1px;
  margin-top: 27px;
  background: linear-gradient(90deg, var(--reader-ink), transparent);
  opacity: .35;
}

.book-chapter-leaf__book {
  margin: 18px 0 0;
  color: var(--reader-ink-soft);
  font-family: var(--font-reading-serif);
  font-size: 15px;
  letter-spacing: .04em;
  line-height: 1.6;
}

.book-chapter-leaf__meta {
  margin: 5px 0 0;
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  letter-spacing: .04em;
  line-height: 1.6;
}

.book-chapter-leaf__next {
  display: flex;
  align-items: baseline;
  gap: 8px;
  max-width: 100%;
  margin-top: auto;
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  letter-spacing: .03em;
  line-height: 1.55;
}

.book-chapter-leaf__next i {
  flex: none;
  color: var(--reader-faint);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 8px;
  font-style: normal;
  letter-spacing: .17em;
}

.book-prose {
  display: contents;
  color: var(--reader-ink);
  font-family: var(--reader-font);
  font-size: var(--reader-font-size);
  letter-spacing: .02em;
  line-height: var(--reader-line-height);
  text-align: justify;
  word-break: normal;
  overflow-wrap: break-word;
  line-break: strict;
}

.book-prose :deep(p) {
  margin: 0 0 .7em;
  text-indent: 2em;
  text-align: justify;
  orphans: 2;
  widows: 2;
  break-inside: auto;
}

.book-prose :deep(p:first-child) {
  margin-top: 0;
}

.book-prose :deep(h2),
.book-prose :deep(h3),
.book-prose :deep(h4) {
  margin: 1.1em 0 .7em;
  color: var(--reader-ink);
  font-family: var(--font-reading-serif);
  font-weight: 700;
  line-height: 1.5;
  letter-spacing: .01em;
  text-align: left;
  text-indent: 0;
  break-after: avoid;
}

.book-prose :deep(h2) { font-size: 1.32em; }
.book-prose :deep(h3) { font-size: 1.16em; }
.book-prose :deep(h4) { font-size: 1.04em; }

.book-prose :deep(blockquote) {
  margin: 1.1em 0;
  padding: .1em 0 .1em 1.05em;
  border-left: 2px solid var(--reader-accent);
  color: var(--reader-ink-soft);
  font-size: .95em;
  line-height: 1.85;
  text-align: left;
}

.book-prose :deep(.book-li) {
  position: relative;
  margin: .35em 0;
  padding-left: 1.15em;
  text-indent: 0;
  text-align: left;
}

.book-prose :deep(.book-li)::before {
  content: '';
  position: absolute;
  top: .78em;
  left: .18em;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--reader-accent);
  opacity: .75;
}

.book-prose :deep(.book-table) {
  margin: .6em 0;
  color: var(--reader-ink-soft);
  font-family: var(--font-reading-sans);
  font-size: .84em;
  line-height: 1.8;
  text-align: left;
  text-indent: 0;
}

.book-prose :deep(.book-caption) {
  margin: 1.2em 0 .8em;
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: .78em;
  line-height: 1.7;
  letter-spacing: .04em;
  text-align: center;
  text-indent: 0;
}

.book-prose :deep(pre) {
  margin: 1em 0;
  padding: .8em 1em;
  border: 1px solid var(--reader-rule);
  border-radius: 4px;
  background: var(--reader-accent-soft);
  color: var(--reader-ink-soft);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: .8em;
  line-height: 1.7;
  text-align: left;
  white-space: pre-wrap;
  word-break: break-word;
}

.book-prose :deep(hr) {
  width: 38%;
  height: 1px;
  margin: 1.6em auto;
  border: 0;
  background: var(--reader-rule);
}

.book-prose :deep(a) {
  color: var(--reader-accent);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.book-prose :deep(img) {
  max-width: 100%;
  height: auto;
}

/* Full-page illustration plates occupy a page of their own */
.book-prose :deep(.ln-plate) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: var(--content-h);
  margin: 0;
  padding: 0;
  box-sizing: border-box;
  break-before: column;
  break-after: column;
  break-inside: avoid;
  text-align: center;
}

.book-prose :deep(.ln-plate img) {
  display: block;
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  border-radius: 2px;
  box-shadow: 0 12px 26px rgba(25, 14, 4, .18);
  background: transparent;
}

/* Small inline images stay in the flow, never taller than half a leaf */
.book-prose :deep(.ln-inline) {
  display: block;
  margin: 1.15em auto;
  break-inside: avoid;
  text-align: center;
}

.book-prose :deep(.ln-inline img) {
  display: inline-block;
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: calc(var(--content-h) * .46);
  object-fit: contain;
  border-radius: 2px;
  box-shadow: 0 8px 20px rgba(25, 14, 4, .16);
}

.book-endmark {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  margin: 2.5em auto 1em;
  padding: 0;
  break-inside: avoid;
  color: var(--reader-muted);
  font-family: var(--font-reading-serif);
  text-align: center;
}

.book-endmark__rule {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 104px;
  margin-bottom: 4px;
}

.book-endmark__rule span {
  flex: 1;
  height: 1px;
  background: var(--reader-rule);
}

.book-endmark__rule i {
  width: 4px;
  height: 4px;
  background: var(--reader-accent);
  opacity: .7;
  transform: rotate(45deg);
}

.book-endmark p {
  margin: 0;
  font-size: 15px;
  letter-spacing: .18em;
  line-height: 1.5;
}

.book-endmark small {
  color: var(--reader-faint);
  font-family: var(--font-reading-sans);
  font-size: 9.5px;
  letter-spacing: .04em;
  line-height: 1.6;
}

/* ---------------------------------------------------------------- */
/*  Long scroll mode: one continuous sheet read downward             */
/* ---------------------------------------------------------------- */

.scroll-reader {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 100%;
  height: 100%;
  padding: 18px 14px 96px;
  box-sizing: border-box;
  overflow-x: hidden;
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-color: var(--reader-ui-border) transparent;
  scrollbar-width: thin;
  outline: none;
}

.scroll-paper {
  position: relative;
  flex: none;
  min-height: 260px;
  padding: clamp(30px, 5vw, 66px) clamp(22px, 5vw, 64px) 58px;
  box-sizing: border-box;
  border-radius: 4px;
  background-color: var(--reader-paper);
  background-image:
    radial-gradient(120% 60% at 14% 0%, var(--reader-paper-glow), transparent 52%),
    repeating-linear-gradient(0deg, var(--reader-paper-lines) 0 1px, transparent 1px 3px),
    repeating-linear-gradient(90deg, var(--reader-paper-lines) 0 1px, transparent 1px 4px);
  box-shadow:
    0 28px 54px rgba(0, 0, 0, .34),
    0 4px 0 -1px var(--reader-paper-edge),
    0 7px 0 -3px var(--reader-paper),
    0 10px 16px rgba(0, 0, 0, .2),
    inset 0 0 0 1px rgba(255, 255, 255, .13);
  color: var(--reader-ink);
  transition: width 200ms cubic-bezier(.22, .8, .25, 1);
}

.scroll-paper::before {
  content: '';
  position: absolute;
  top: 13px;
  right: 15px;
  left: 15px;
  height: 1px;
  pointer-events: none;
  background: linear-gradient(90deg, transparent, var(--reader-rule), transparent);
}

.scroll-head {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  margin-bottom: clamp(30px, 5vw, 56px);
  color: var(--reader-ink);
}

.scroll-head .book-chapter-leaf__kicker {
  margin-bottom: 0;
}

.scroll-head__title {
  display: -webkit-box;
  overflow: hidden;
  max-width: 100%;
  margin: 20px 0 0;
  color: var(--reader-ink);
  font-family: var(--font-reading-serif);
  font-size: clamp(27px, 2.8vw, 44px);
  font-weight: 650;
  letter-spacing: -.005em;
  line-height: 1.36;
  text-wrap: balance;
  word-break: break-word;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 4;
}

.scroll-head__ornament {
  display: block;
  width: 72px;
  height: 1px;
  margin-top: 25px;
  background: linear-gradient(90deg, var(--reader-ink), transparent);
  opacity: .35;
}

.scroll-head__book {
  margin: 17px 0 0;
  color: var(--reader-ink-soft);
  font-family: var(--font-reading-serif);
  font-size: 15px;
  letter-spacing: .04em;
  line-height: 1.6;
}

.scroll-head__meta {
  margin: 5px 0 0;
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  letter-spacing: .04em;
  line-height: 1.6;
}

.scroll-reader .book-prose {
  display: block;
  width: 100%;
  text-align: justify;
}

.scroll-reader .book-prose :deep(.ln-plate) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: auto;
  margin: 1.6em auto;
  padding: 0;
  break-before: auto;
  break-after: auto;
  break-inside: avoid;
}

.scroll-reader .book-prose :deep(.ln-plate img) {
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: 88vh;
  object-fit: contain;
  box-shadow: 0 12px 26px rgba(25, 14, 4, .16);
}

.scroll-reader .book-prose :deep(.ln-inline) {
  margin: 1.2em auto;
  break-inside: avoid;
}

.scroll-reader .book-prose :deep(.ln-inline img) {
  max-width: 100%;
  max-height: 60vh;
}

.scroll-endmark {
  margin-top: 2.1em;
}

.scroll-next {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 9px;
  margin-top: 32px;
  padding-top: 22px;
  border-top: 1px solid var(--reader-rule);
}

.scroll-next > span,
.scroll-fin > span {
  color: var(--reader-muted);
  font-family: var(--font-reading-sans);
  font-size: 9.5px;
  letter-spacing: .16em;
}

.scroll-next button {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  width: 100%;
  padding: 13px 15px;
  border: 1px solid var(--reader-rule);
  border-radius: 5px;
  background: var(--reader-accent-soft);
  color: var(--reader-ink);
  text-align: left;
  transition: background 160ms ease, border-color 160ms ease;
}

.scroll-next button:hover {
  border-color: var(--reader-accent);
  background: color-mix(in srgb, var(--reader-accent-soft) 70%, var(--reader-paper));
}

.scroll-next button strong {
  overflow: hidden;
  font-family: var(--font-reading-serif);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.55;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.scroll-next button :deep(svg) {
  flex: none;
  color: var(--reader-accent);
}

.scroll-fin {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  margin-top: 28px;
  padding-top: 20px;
  border-top: 1px solid var(--reader-rule);
}

.scroll-fin a {
  color: var(--reader-accent);
  font-family: var(--font-reading-serif);
  font-size: 14px;
  text-decoration: none;
  border-bottom: 1px solid color-mix(in srgb, var(--reader-accent) 50%, transparent);
  padding-bottom: 2px;
}

.scroll-rail {
  position: absolute;
  top: 50%;
  right: 16px;
  z-index: 6;
  width: 2px;
  height: 160px;
  overflow: hidden;
  border-radius: 2px;
  background: var(--reader-ui-border);
  pointer-events: none;
  transform: translateY(-50%);
}

.scroll-rail i {
  display: block;
  width: 100%;
  min-height: 2px;
  border-radius: 2px;
  background: var(--reader-accent);
  transition: height 140ms linear;
}

/* ---------------------------------------------------------------- */
/*  Toast                                                            */
/* ---------------------------------------------------------------- */

.reader-toast {
  position: absolute;
  bottom: 88px;
  left: 50%;
  z-index: 40;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  border: 1px solid var(--reader-ui-border);
  border-radius: 999px;
  background: var(--reader-ui-bg);
  box-shadow: 0 10px 30px rgba(0, 0, 0, .3);
  color: var(--reader-ui-text);
  font-size: 12px;
  letter-spacing: .02em;
  white-space: nowrap;
  pointer-events: none;
  backdrop-filter: blur(14px);
  transform: translateX(-50%);
}

.reader-toast-enter-active,
.reader-toast-leave-active {
  transition: opacity 220ms ease, transform 220ms ease;
}

.reader-toast-enter-from,
.reader-toast-leave-to {
  opacity: 0;
  transform: translate(-50%, 6px);
}

/* ---------------------------------------------------------------- */
/*  TOC & reading preferences drawers                                */
/* ---------------------------------------------------------------- */

.reader-sheet-layer {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: flex;
  align-items: stretch;
  justify-content: flex-end;
  background: rgba(4, 7, 9, .56);
  backdrop-filter: blur(6px);
}

.reader-sheet {
  display: flex;
  flex-direction: column;
  width: min(430px, 100vw);
  height: 100%;
  overflow: hidden;
  padding: 26px 24px 20px;
  border-left: 1px solid var(--reader-panel-border);
  background: var(--reader-panel);
  box-shadow: -24px 0 64px rgba(0, 0, 0, .34);
  color: var(--reader-panel-text);
}

.reader-sheet--settings {
  width: min(452px, 100vw);
}

.sheet-head {
  display: flex;
  flex: none;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.sheet-eyebrow {
  margin: 0 0 7px;
  color: var(--reader-panel-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 9px;
  letter-spacing: .17em;
  line-height: 1.3;
}

.sheet-head h2 {
  margin: 0;
  color: var(--reader-panel-text);
  font-family: var(--font-reading-serif);
  font-size: 27px;
  font-weight: 650;
  letter-spacing: .04em;
  line-height: 1.2;
}

.sheet-close {
  display: grid;
  flex: none;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 50%;
  background: transparent;
  color: var(--reader-panel-text);
  transition: background 160ms ease;
}

.sheet-close:hover {
  background: var(--reader-panel-hover);
}

.sheet-book {
  flex: none;
  margin-bottom: 14px;
  padding-bottom: 15px;
  border-bottom: 1px solid var(--reader-panel-border);
}

.sheet-book p {
  margin: 0 0 5px;
  color: var(--reader-panel-text);
  font-family: var(--font-reading-serif);
  font-size: 15px;
  font-weight: 600;
  line-height: 1.45;
}

.sheet-book span {
  color: var(--reader-panel-muted);
  font-size: 11px;
  letter-spacing: .04em;
}

.toc-search {
  display: flex;
  flex: none;
  align-items: center;
  gap: 9px;
  height: 42px;
  padding: 0 12px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 10px;
  background: var(--reader-panel-hover);
  color: var(--reader-panel-muted);
}

.toc-search:focus-within {
  border-color: var(--reader-accent);
  box-shadow: 0 0 0 3px var(--reader-accent-soft);
}

.toc-search input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--reader-panel-text);
  font-family: var(--font-reading-sans);
  font-size: 13px;
}

.toc-search input::placeholder {
  color: var(--reader-panel-muted);
  opacity: .72;
}

.toc-search input::-webkit-search-cancel-button {
  display: none;
}

.toc-search button {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  border: 0;
  background: transparent;
  color: var(--reader-panel-muted);
}

.toc-meta {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  padding: 13px 3px 10px;
  color: var(--reader-panel-muted);
  font-size: 10.5px;
  letter-spacing: .03em;
}

.toc-list {
  flex: 1;
  min-height: 0;
  margin: 0 -6px;
  padding: 0 6px 8px;
  overflow-y: auto;
  scrollbar-color: var(--reader-panel-border) transparent;
  scrollbar-width: thin;
}

.toc-item {
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) auto;
  align-items: baseline;
  gap: 8px;
  width: 100%;
  padding: 11px 9px;
  border: 0;
  border-bottom: 1px solid color-mix(in srgb, var(--reader-panel-border) 66%, transparent);
  border-radius: 4px;
  background: transparent;
  color: var(--reader-panel-text);
  text-align: left;
  transition: background 160ms ease;
}

.toc-item:hover {
  background: var(--reader-panel-hover);
}

.toc-item.is-current {
  background: var(--reader-accent-soft);
}

.toc-item__no {
  color: var(--reader-panel-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 9.5px;
  letter-spacing: .05em;
}

.toc-item.is-current .toc-item__no {
  color: var(--reader-accent);
}

.toc-item__title {
  font-family: var(--font-reading-serif);
  font-size: 14px;
  line-height: 1.5;
}

.toc-item__current {
  color: var(--reader-accent);
  font-family: var(--font-reading-sans);
  font-size: 9px;
  letter-spacing: .08em;
  white-space: nowrap;
}

.toc-empty {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--reader-panel-muted);
  font-family: var(--font-reading-serif);
  font-size: 14px;
}

.toc-empty p {
  margin: 0;
}

.toc-empty button {
  padding: 7px 12px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 999px;
  background: transparent;
  color: var(--reader-panel-text);
  font-family: var(--font-reading-sans);
  font-size: 11px;
}

.toc-more {
  display: flex;
  flex: none;
  flex-direction: column;
  align-items: stretch;
  gap: 7px;
  padding-top: 12px;
}

.toc-more button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 36px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 999px;
  background: transparent;
  color: var(--reader-panel-text);
  font-family: var(--font-reading-sans);
  font-size: 11.5px;
}

.toc-more span {
  color: var(--reader-panel-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 9px;
  letter-spacing: .05em;
  text-align: center;
}

.toc-footnote {
  flex: none;
  margin: 10px 0 0;
  color: var(--reader-panel-muted);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  letter-spacing: .06em;
  text-align: center;
}

.settings-scroll {
  flex: 1;
  min-height: 0;
  margin: 0 -4px;
  padding: 0 4px 8px;
  overflow-y: auto;
  scrollbar-color: var(--reader-panel-border) transparent;
  scrollbar-width: thin;
}

.settings-preview {
  position: relative;
  overflow: hidden;
  margin-bottom: 20px;
  padding: 20px 22px 18px;
  border-radius: 8px;
  background-color: var(--reader-paper);
  background-image: radial-gradient(120% 78% at 14% 0%, var(--reader-paper-glow), transparent 54%);
  box-shadow: 0 8px 20px rgba(0, 0, 0, .15), inset 0 0 0 1px rgba(255, 255, 255, .1);
  color: var(--reader-ink);
}

.settings-preview__eyebrow {
  margin: 0 0 7px;
  color: var(--reader-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 8px;
  letter-spacing: .2em;
}

.settings-preview__text {
  margin: 0;
  color: var(--reader-ink);
  font-family: var(--reader-font);
  font-size: 17px;
  letter-spacing: .02em;
  line-height: 1.9;
}

.settings-preview__folio {
  position: absolute;
  right: 18px;
  bottom: 12px;
  color: var(--reader-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 8px;
  letter-spacing: .12em;
}

.settings-group {
  padding: 14px 0 17px;
  border-top: 1px solid var(--reader-panel-border);
}

.settings-group--last {
  border-bottom: 1px solid var(--reader-panel-border);
}

.settings-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 11px;
  color: var(--reader-panel-text);
  font-family: var(--font-reading-sans);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: .05em;
}

.settings-label__value {
  color: var(--reader-panel-muted);
  font-family: var(--font-mono, ui-monospace, monospace);
  font-size: 9px;
  font-weight: 400;
  letter-spacing: .04em;
}

.theme-options {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.theme-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  padding: 9px 4px 8px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  color: var(--reader-panel-muted);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  transition: background 160ms ease, border-color 160ms ease;
}

.theme-option:hover {
  background: var(--reader-panel-hover);
}

.theme-option.is-active {
  border-color: var(--reader-panel-border);
  background: var(--reader-panel-hover);
  color: var(--reader-panel-text);
}

.theme-option__disc {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background: var(--sw-bg);
  box-shadow: inset 0 0 0 1px rgba(0, 0, 0, .08), 0 2px 7px rgba(0, 0, 0, .12);
}

.theme-option__disc i {
  position: relative;
  display: block;
  width: 13px;
  height: 13px;
  border-radius: 50%;
  background: var(--sw-accent);
}

.theme-option__disc i::after {
  content: '';
  position: absolute;
  top: -9px;
  bottom: -9px;
  left: 5px;
  width: 2px;
  border-radius: 2px;
  background: color-mix(in srgb, var(--sw-ink) 35%, transparent);
}

.theme-option.is-active .theme-option__disc {
  box-shadow:
    0 0 0 2px var(--reader-panel),
    0 0 0 3px var(--reader-accent),
    0 3px 9px rgba(0, 0, 0, .15);
}

.settings-segment {
  display: flex;
  gap: 2px;
  padding: 3px;
  border-radius: 9px;
  background: var(--reader-panel-hover);
}

.settings-segment button {
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 34px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--reader-panel-muted);
  font-family: var(--font-reading-sans);
  font-size: 12px;
  transition: background 160ms ease, color 160ms ease;
}

.settings-segment button:hover {
  color: var(--reader-panel-text);
}

.settings-segment button.is-active {
  background: var(--reader-panel);
  box-shadow: 0 1px 4px rgba(0, 0, 0, .1);
  color: var(--reader-panel-text);
  font-weight: 600;
}

.settings-segment--modes {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
}

.settings-segment--modes button {
  min-width: 0;
  padding: 0 2px;
  font-size: 11.5px;
  letter-spacing: .02em;
}

.mode-hint {
  margin: 8px 2px 0;
  color: var(--reader-panel-muted);
  font-family: var(--font-reading-sans);
  font-size: 10px;
  line-height: 1.55;
  letter-spacing: .02em;
}

.settings-segment__serif {
  font-family: var(--font-reading-serif);
  font-size: 14px;
  line-height: 1;
}

.settings-segment__sans {
  font-family: var(--font-reading-sans);
  font-size: 14px;
  line-height: 1;
}

.font-size-row {
  display: flex;
  align-items: center;
  gap: 11px;
}

.font-size-row > button {
  display: grid;
  flex: none;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 1px solid var(--reader-panel-border);
  border-radius: 50%;
  background: transparent;
  color: var(--reader-panel-text);
}

.font-size-row > button:disabled {
  cursor: default;
  opacity: .35;
}

.font-size-row input[type='range'] {
  flex: 1;
  accent-color: var(--reader-accent);
  cursor: pointer;
}

.settings-foot {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 14px;
  color: var(--reader-panel-muted);
  font-family: var(--font-reading-sans);
  font-size: 10.5px;
  line-height: 1.5;
}

.settings-foot p {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  min-width: 0;
  margin: 0;
}

.settings-foot p svg {
  flex: none;
  margin-top: 1px;
}

.settings-foot > button {
  flex: none;
  padding: 4px 0;
  border: 0;
  background: transparent;
  color: var(--reader-panel-muted);
  font-size: 10.5px;
  text-decoration: underline;
  text-underline-offset: 3px;
  white-space: nowrap;
}

.sheet-enter-active,
.sheet-leave-active {
  transition: opacity 220ms ease;
}

.sheet-enter-active .reader-sheet,
.sheet-leave-active .reader-sheet {
  transition: transform 280ms cubic-bezier(.22, .8, .25, 1);
}

.sheet-enter-from,
.sheet-leave-to {
  opacity: 0;
}

.sheet-enter-from .reader-sheet,
.sheet-leave-to .reader-sheet {
  transform: translateX(100%);
}

/* ---------------------------------------------------------------- */
/*  Responsive desk                                                  */
/* ---------------------------------------------------------------- */

@media (max-width: 720px) {
  .reader-top {
    flex-basis: 50px;
    gap: 8px;
    padding: 0 12px;
  }

  .reader-round {
    width: 32px;
    height: 32px;
  }

  .reader-top__start {
    gap: 8px;
  }

  .reader-top__title {
    max-width: 48vw;
    font-size: 13px;
  }

  .reader-top__imprint {
    font-size: 7.5px;
    letter-spacing: .1em;
  }

  .reader-top__mode {
    display: none;
  }

  .reader-top__pct {
    font-size: 9px;
  }

  .reader-dock-wrap {
    flex-basis: 64px;
    padding: 4px 8px 10px;
  }

  .reader-dock {
    gap: 0;
    padding: 4px 5px;
  }

  .dock-btn {
    height: 34px;
    min-width: 32px;
    padding: 0 8px;
    font-size: 10px;
  }

  .dock-btn--turn {
    width: 32px;
  }

  .dock-page {
    min-width: 96px;
    padding: 0 4px;
  }

  .dock-page__label {
    font-size: 9.5px;
  }

  .dock-page__sub {
    font-size: 7.5px;
  }

  .dock-rule {
    margin: 0 2px;
  }

  .reader-toast {
    bottom: 74px;
    font-size: 11px;
  }

  .scroll-reader {
    padding: 12px 10px 82px;
  }

  .scroll-rail {
    display: none;
  }

  .scroll-head__title {
    font-size: clamp(26px, 8vw, 36px);
  }
}

@media (max-width: 560px) {
  .reader-sheet-layer {
    align-items: flex-end;
  }

  .reader-sheet,
  .reader-sheet--settings {
    width: 100%;
    height: auto;
    max-height: 88dvh;
    padding: 18px 18px 16px;
    border-top: 1px solid var(--reader-panel-border);
    border-left: 0;
    border-radius: 20px 20px 0 0;
    box-shadow: 0 -20px 60px rgba(0, 0, 0, .35);
  }

  .sheet-head {
    margin-bottom: 12px;
  }

  .sheet-head h2 {
    font-size: 24px;
  }

  .settings-foot {
    padding-top: 12px;
  }

  .sheet-enter-from .reader-sheet,
  .sheet-leave-to .reader-sheet {
    transform: translateY(100%);
  }

  .book-loading {
    width: min(360px, 84vw);
    height: min(540px, 64vh);
  }

  .book-loading__page--right {
    display: none;
  }

  .book-running,
  .book-folio {
    font-size: 8.5px;
  }

  .book-prose :deep(.ln-inline img) {
    max-height: calc(var(--content-h) * .36);
  }
}

@media (max-height: 620px) {
  .reader-top {
    flex-basis: 46px;
  }

  .reader-dock-wrap {
    flex-basis: 58px;
    padding-bottom: 8px;
  }

  .reader-message {
    padding: 22px 24px 20px;
  }

  .reader-message__icon {
    width: 46px;
    height: 46px;
    margin-bottom: 10px;
  }

  .reader-message h1 {
    font-size: 21px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .book-flow,
  .reader-top__line,
  .reader-toast-enter-active,
  .reader-toast-leave-active,
  .sheet-enter-active,
  .sheet-leave-active,
  .sheet-enter-active .reader-sheet,
  .sheet-leave-active .reader-sheet {
    transition: none !important;
  }

  .book-loading__eyebrow,
  .book-loading__title,
  .book-loading__line {
    animation: none;
  }
}
</style>
