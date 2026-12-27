import type { ApiEnvelope } from '@/types/content'
import type {
  ReadingBookDetail,
  ReadingCatalog,
  ReadingChapter,
  ReadingProgress,
  ReadingProgressPayload,
} from '@/types/reading'
import { http, isNotFound } from './http'

export class ReadingBookNotFoundError extends Error {
  constructor() {
    super('这本书不在书架上')
    this.name = 'ReadingBookNotFoundError'
  }
}

export class ReadingChapterNotFoundError extends Error {
  constructor() {
    super('这一章不在书中')
    this.name = 'ReadingChapterNotFoundError'
  }
}

export async function getReadingCatalog(): Promise<ReadingCatalog> {
  const { data } = await http.get<ApiEnvelope<ReadingCatalog>>('/reading/books')
  return data.data
}

export async function getReadingBook(slug: string): Promise<ReadingBookDetail> {
  try {
    const { data } = await http.get<ApiEnvelope<ReadingBookDetail>>(
      `/reading/books/${encodeURIComponent(slug)}`,
    )
    return data.data
  } catch (error) {
    if (isNotFound(error)) {
      throw new ReadingBookNotFoundError()
    }
    throw error
  }
}

export async function getReadingChapter(
  slug: string,
  chapterNumber: number,
): Promise<ReadingChapter> {
  try {
    const { data } = await http.get<ApiEnvelope<ReadingChapter>>(
      `/reading/books/${encodeURIComponent(slug)}/chapters/${chapterNumber}`,
      { timeout: 15000 },
    )
    return data.data
  } catch (error) {
    if (isNotFound(error)) {
      throw new ReadingChapterNotFoundError()
    }
    throw error
  }
}

export async function getReadingProgressList(): Promise<ReadingProgress[]> {
  const { data } = await http.get<ApiEnvelope<ReadingProgress[]>>(
    '/account/reading/progress',
  )
  return data.data ?? []
}

export async function getReadingProgress(slug: string): Promise<ReadingProgress | null> {
  const { data } = await http.get<ApiEnvelope<ReadingProgress | null>>(
    `/account/reading/progress/${encodeURIComponent(slug)}`,
  )
  return data.data
}

export async function saveReadingProgress(
  slug: string,
  payload: ReadingProgressPayload,
): Promise<ReadingProgress> {
  const { data } = await http.put<ApiEnvelope<ReadingProgress>>(
    `/account/reading/progress/${encodeURIComponent(slug)}`,
    payload,
    { timeout: 8000 },
  )
  return data.data
}
