export interface ReadingCategory {
  slug: string
  label: string
  count: number
}

export interface ReadingBook {
  id: number
  slug: string
  title: string
  author: string
  category: string
  categoryLabel: string
  coverUrl: string | null
  chapterCount: number
  characterCount: number
  readingMinutes: number
  sourceFormat: string
  featured: boolean
}

export interface ReadingCatalog {
  books: ReadingBook[]
  total: number
  categories: ReadingCategory[]
}

export interface ReadingChapterSummary {
  chapterNumber: number
  title: string
  characterCount: number
}

export interface ReadingBookDetail extends ReadingBook {
  description: string
  language: string
  publisher: string | null
  publishedYear: number | null
  chapters: ReadingChapterSummary[]
}

export interface ReadingChapter {
  bookId: number
  bookSlug: string
  bookTitle: string
  author: string
  chapterNumber: number
  chapterTitle: string
  contentHtml: string
  characterCount: number
  totalChapters: number
  previousChapter: number | null
  nextChapter: number | null
}

export interface ReadingProgress {
  bookSlug: string
  bookTitle: string
  author: string
  coverUrl: string | null
  chapterNumber: number
  chapterTitle: string
  chapterProgress: number
  progressPercent: number
  updatedAt: string
}

export interface ReadingProgressPayload {
  chapterNumber: number
  chapterProgress: number
}
