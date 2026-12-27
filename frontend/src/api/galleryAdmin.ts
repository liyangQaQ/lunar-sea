import { http } from './http'
import type { ApiEnvelope } from '@/types/content'
import type { GalleryImage } from '@/types/gallery'

/**
 * Admin-only gallery management endpoints. The server checks the persisted
 * ADMIN role; hiding controls in the UI is only a convenience, never the
 * security boundary.
 */
export async function uploadGalleryImage(file: File, title?: string): Promise<GalleryImage> {
  const form = new FormData()
  form.append('file', file, file.name)
  const trimmedTitle = title?.trim()
  if (trimmedTitle) {
    form.append('title', trimmedTitle)
  }
  const { data } = await http.post<ApiEnvelope<GalleryImage>>('/admin/gallery', form, {
    timeout: 120_000,
  })
  return data.data
}

export async function deleteGalleryImage(slug: string): Promise<void> {
  await http.delete<ApiEnvelope<null>>(`/admin/gallery/${encodeURIComponent(slug)}`, {
    timeout: 30_000,
  })
}
