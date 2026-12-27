import { http } from './http'
import type { ApiEnvelope, WorkStatus, WorkType } from '@/types/content'

export interface AdminVideoPayload {
  type: Extract<WorkType, 'movie' | 'tv' | 'anime'>
  title: string
  originalTitle?: string
  tagline?: string
  summary?: string
  slug?: string
  releaseYear?: number
  region?: string
  creator?: string
  status?: WorkStatus
  rating?: number
  genres?: string[]
  metadata?: Record<string, string | number>
  sourcePath: string
}

export interface AdminVideoResult {
  slug: string
  title: string
  type: 'movie' | 'tv' | 'anime'
  episodeCount: number
  videoCount: number
  subtitleCount: number
  warnings: string[]
}

export interface AdminNovelResult {
  slug: string
  title: string
  author: string
  chapterCount: number
  characterCount: number
  readingMinutes: number
  sourceFormat: string
}

export async function addVideoResource(payload: AdminVideoPayload): Promise<AdminVideoResult> {
  const { data } = await http.post<ApiEnvelope<AdminVideoResult>>('/admin/media/videos', payload, {
    timeout: 30 * 60 * 1000,
  })
  return data.data
}

export async function uploadNovelResource(file: File): Promise<AdminNovelResult> {
  const form = new FormData()
  form.append('file', file, file.name)
  const { data } = await http.post<ApiEnvelope<AdminNovelResult>>('/admin/media/novels', form, {
    timeout: 30 * 60 * 1000,
  })
  return data.data
}
