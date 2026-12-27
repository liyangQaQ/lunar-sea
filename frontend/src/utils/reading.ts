import type {
  ReadingBookDetail,
  ReadingChapterSummary,
  ReadingProgress,
} from '@/types/reading'

const READING_PROGRESS_STORAGE_KEY = 'lunar-sea.reading-progress.v1'
export const READER_SETTINGS_STORAGE_KEY = 'lunar-sea.reader-settings.v1'

const progressMap = new Map<string, ReadingProgress>()
let loadedLocal = false

function loadLocalMap(): void {
  if (loadedLocal) return
  loadedLocal = true
  try {
    const raw = window.localStorage.getItem(READING_PROGRESS_STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, Partial<ReadingProgress>> | null
    if (!parsed || typeof parsed !== 'object') return
    for (const [slug, value] of Object.entries(parsed)) {
      if (
        typeof value?.chapterNumber === 'number' &&
        value.chapterNumber >= 1 &&
        typeof value.chapterProgress === 'number' &&
        typeof value.progressPercent === 'number' &&
        typeof value.updatedAt === 'string'
      ) {
        progressMap.set(slug, {
          bookSlug: slug,
          bookTitle: value.bookTitle ?? '',
          author: value.author ?? '',
          coverUrl: value.coverUrl ?? null,
          chapterNumber: value.chapterNumber,
          chapterTitle: value.chapterTitle ?? '',
          chapterProgress: clamp(value.chapterProgress),
          progressPercent: clampPercent(value.progressPercent),
          updatedAt: value.updatedAt,
        })
      }
    }
  } catch {
    // Private mode or a corrupted browser entry: the reader still works without persistence.
  }
}

function persistLocalMap(): void {
  try {
    window.localStorage.setItem(
      READING_PROGRESS_STORAGE_KEY,
      JSON.stringify(Object.fromEntries(progressMap)),
    )
  } catch {
    // Storage can be full or unavailable; do not interrupt reading.
  }
}

export function getLocalReadingProgress(slug: string): ReadingProgress | null {
  loadLocalMap()
  return progressMap.get(slug) ?? null
}

export function getLocalReadingProgressList(): ReadingProgress[] {
  loadLocalMap()
  return [...progressMap.values()].sort(
    (left, right) => Date.parse(right.updatedAt) - Date.parse(left.updatedAt),
  )
}

export function saveLocalReadingProgress(progress: ReadingProgress): void {
  loadLocalMap()
  progressMap.set(progress.bookSlug, progress)
  persistLocalMap()
}

export function clamp(value: number, min = 0, max = 1): number {
  return Math.min(max, Math.max(min, Number.isFinite(value) ? value : 0))
}

function clampPercent(value: number): number {
  return Math.min(100, Math.max(0, Number.isFinite(value) ? value : 0))
}

/**
 * Weighted by characters, matching the server's calculation. Chapter summaries
 * are used so the displayed percentage stays stable while the user scrolls.
 */
export function calculateBookProgress(
  chapters: ReadingChapterSummary[],
  chapterNumber: number,
  chapterFraction: number,
): number {
  if (!chapters.length) return 0
  const total = chapters.reduce((sum, chapter) => sum + Math.max(1, chapter.characterCount), 0)
  let before = 0
  let current = 0
  for (const item of chapters) {
    if (item.chapterNumber < chapterNumber) {
      before += Math.max(1, item.characterCount)
    } else if (item.chapterNumber === chapterNumber) {
      current = Math.max(1, item.characterCount)
      break
    }
  }
  if (!current) return before >= total ? 100 : 0
  return clampPercent(((before + current * clamp(chapterFraction)) / Math.max(1, total)) * 100)
}

export interface ResumeTarget {
  chapterNumber: number
  fraction: number
  restoreScroll: boolean
}

export function getResumeTarget(
  book: Pick<ReadingBookDetail, 'chapterCount'>,
  progress: ReadingProgress | null,
): ResumeTarget {
  if (!progress || progress.progressPercent >= 99.5 || progress.chapterNumber > book.chapterCount) {
    return { chapterNumber: 1, fraction: 0, restoreScroll: false }
  }
  if (progress.chapterProgress >= 0.985 && progress.chapterNumber < book.chapterCount) {
    return { chapterNumber: progress.chapterNumber + 1, fraction: 0, restoreScroll: false }
  }
  return {
    chapterNumber: Math.max(1, progress.chapterNumber),
    fraction: progress.chapterProgress < 0.985 ? clamp(progress.chapterProgress) : 0,
    restoreScroll: progress.chapterProgress >= 0.015 && progress.chapterProgress < 0.985,
  }
}

export function readingProgressLabel(progress: ReadingProgress | null): string {
  if (!progress) return '尚未开始'
  if (progress.progressPercent >= 99.5) return '已读完'
  if (progress.chapterProgress >= 0.985 && progress.chapterTitle) {
    return `已读完 · ${progress.chapterTitle}`
  }
  return `读到 ${progress.chapterTitle || `第 ${progress.chapterNumber} 章`}`
}

export function formatRelativeTime(value: string): string {
  const time = Date.parse(value)
  if (!Number.isFinite(time)) return ''
  const diff = Date.now() - time
  if (diff < 60_000) return '刚刚'
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)} 分钟前`
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)} 小时前`
  if (diff < 30 * 86_400_000) return `${Math.floor(diff / 86_400_000)} 天前`
  return new Date(time).toLocaleDateString('zh-CN')
}
