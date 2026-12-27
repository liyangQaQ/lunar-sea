import { useAppStore } from '@/stores/app'
import type { ApiEnvelope, PageResult } from '@/types/content'
import type {
  GalleryCategory,
  GalleryFilters,
  GalleryImage,
  GallerySort,
} from '@/types/gallery'
import { http, shouldUseMock } from './http'

interface MockGallery {
  categories: GalleryCategory[]
  images: GalleryImage[]
}

let cachedMockGallery: MockGallery | null = null

async function loadMockGallery(): Promise<MockGallery> {
  if (!cachedMockGallery) {
    const module = await import('@/mocks/gallery.json')
    cachedMockGallery = module.default as unknown as MockGallery
  }
  return cachedMockGallery
}

function activateDemoMode(): void {
  useAppStore().enableDemoMode()
}

function cleanParams(filters: GalleryFilters): Record<string, string | number | boolean> {
  const params: Record<string, string | number | boolean> = {}
  if (filters.category) params.category = filters.category
  if (filters.orientation) params.orientation = filters.orientation
  if (filters.keyword) params.keyword = filters.keyword
  if (filters.featured !== undefined) params.featured = filters.featured
  if (filters.sort) params.sort = filters.sort
  if (filters.page) params.page = filters.page
  if (filters.size) params.size = filters.size
  return params
}

function mockSorted(items: GalleryImage[], sort: GallerySort): GalleryImage[] {
  const sorted = [...items]
  switch (sort) {
    case 'latest':
      return sorted.sort(
        (a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt) || b.id - a.id,
      )
    case 'title':
      return sorted.sort(
        (a, b) => a.title.localeCompare(b.title, 'zh-Hans-CN') || a.id - b.id,
      )
    case 'curated':
    default:
      return sorted.sort((a, b) => (a.sortOrder ?? a.id) - (b.sortOrder ?? b.id))
  }
}

function mockList(mockGallery: MockGallery, filters: GalleryFilters): PageResult<GalleryImage> {
  const page = Math.max(1, filters.page ?? 1)
  const size = Math.min(48, Math.max(1, filters.size ?? 12))
  const keyword = filters.keyword?.trim().toLowerCase()
  let items = mockGallery.images.filter((image) => {
    if (filters.category && image.category.slug !== filters.category) return false
    if (filters.orientation && image.orientation !== filters.orientation) return false
    if (filters.featured !== undefined && image.featured !== filters.featured) return false
    if (keyword) {
      const haystack = [
        image.title,
        image.subtitle,
        image.description,
        image.sourceFile,
        image.sourceId ?? '',
        image.author,
        image.location,
      ]
        .join(' ')
        .toLowerCase()
      if (!haystack.includes(keyword)) return false
    }
    return true
  })
  items = mockSorted(items, filters.sort ?? 'curated')
  const total = items.length
  const start = (page - 1) * size
  return {
    items: items.slice(start, start + size),
    total,
    page,
    size,
    totalPages: Math.ceil(total / size),
  }
}

export async function getGalleryImages(
  filters: GalleryFilters = {},
): Promise<PageResult<GalleryImage>> {
  try {
    const { data } = await http.get<ApiEnvelope<PageResult<GalleryImage>>>('/gallery', {
      params: cleanParams(filters),
    })
    return data.data
  } catch (error) {
    if (!shouldUseMock(error)) throw error
    activateDemoMode()
    return mockList(await loadMockGallery(), filters)
  }
}

export async function getGalleryCategories(): Promise<GalleryCategory[]> {
  try {
    const { data } = await http.get<ApiEnvelope<GalleryCategory[]>>('/gallery/categories')
    return data.data
  } catch (error) {
    if (!shouldUseMock(error)) throw error
    activateDemoMode()
    const mockGallery = await loadMockGallery()
    return [...mockGallery.categories].sort(
      (a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0),
    )
  }
}
