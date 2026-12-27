import { CATEGORIES, CHANNEL_ORDER, isChannelType } from '@/config/catalog'
import { useAppStore } from '@/stores/app'
import type {
  ApiEnvelope,
  CategoryStat,
  Genre,
  HomePayload,
  PageResult,
  WorkCard,
  WorkDetail,
  WorkFilters,
  WorkType,
} from '@/types/content'
import { http, isNotFound, shouldUseMock } from './http'

let cachedMockWorks: WorkDetail[] | null = null

async function loadMockWorks(): Promise<WorkDetail[]> {
  if (!cachedMockWorks) {
    const module = await import('@/mocks/works.json')
    cachedMockWorks = module.default as unknown as WorkDetail[]
  }
  return cachedMockWorks
}

export class ContentNotFoundError extends Error {
  constructor() {
    super('没有找到这部作品')
    this.name = 'ContentNotFoundError'
  }
}

function activateDemoMode(): void {
  useAppStore().enableDemoMode()
}

function cleanParams(filters: WorkFilters): Record<string, string | number | boolean> {
  const params: Record<string, string | number | boolean> = {}
  if (filters.type) params.type = filters.type
  if (filters.excludeType) params.excludeType = filters.excludeType
  if (filters.genre) params.genre = filters.genre
  if (filters.keyword) params.keyword = filters.keyword
  if (filters.year) params.year = filters.year
  if (filters.status) params.status = filters.status
  if (filters.featured !== undefined) params.featured = filters.featured
  if (filters.sort) params.sort = filters.sort
  if (filters.page) params.page = filters.page
  if (filters.size) params.size = filters.size
  return params
}

function mockSorted(items: WorkCard[], sort: WorkFilters['sort']): WorkCard[] {
  const sorted = [...items]
  switch (sort) {
    case 'rating':
      return sorted.sort((a, b) => b.rating - a.rating || b.ratingCount - a.ratingCount)
    case 'year':
      return sorted.sort((a, b) => b.releaseYear - a.releaseYear || b.id - a.id)
    case 'title':
      return sorted.sort((a, b) => a.title.localeCompare(b.title, 'zh-Hans-CN'))
    case 'latest':
    default:
      return sorted.sort(
        (a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt) || b.id - a.id,
      )
  }
}

function mockList(mockWorks: WorkDetail[], filters: WorkFilters): PageResult<WorkCard> {
  const page = Math.max(1, filters.page ?? 1)
  const size = Math.min(48, Math.max(1, filters.size ?? 12))
  const keyword = filters.keyword?.trim().toLowerCase()
  let items: WorkCard[] = mockWorks.filter((work) => {
    if (!isChannelType(work.type)) return false
    if (filters.type && work.type !== filters.type) return false
    if (filters.excludeType && work.type === filters.excludeType) return false
    if (filters.genre && !work.genres.some((genre) => genre.slug === filters.genre)) return false
    if (filters.year && work.releaseYear !== filters.year) return false
    if (filters.status && work.status !== filters.status) return false
    if (filters.featured !== undefined && work.featured !== filters.featured) return false
    if (keyword) {
      const haystack = [work.title, work.originalTitle, work.creator].join(' ').toLowerCase()
      if (!haystack.includes(keyword)) return false
    }
    return true
  })
  items = mockSorted(items, filters.sort)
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

function mockHome(mockWorks: WorkDetail[], limit: number): HomePayload {
  const featured = mockWorks
    .filter((work) => work.featured && isChannelType(work.type))
    .sort((a, b) => a.id - b.id)
    .slice(0, limit)
  const channelWorks = mockWorks.filter((work) => isChannelType(work.type))
  const ranking = mockSorted(channelWorks, 'rating').slice(0, 5)
  const latest = mockSorted(channelWorks, 'latest').slice(0, Math.min(limit, 8))
  const categories: CategoryStat[] = CHANNEL_ORDER.map((type) => ({
    type,
    label: CATEGORIES[type].label,
    englishLabel: CATEGORIES[type].englishLabel,
    total: mockWorks.filter((work) => work.type === type).length,
  }))
  return { featured, ranking, latest, categories }
}

function mockGenres(mockWorks: WorkDetail[], type?: WorkType): Genre[] {
  const map = new Map<string, Genre>()
  mockWorks
    .filter((work) => isChannelType(work.type) && (!type || work.type === type))
    .forEach((work) => work.genres.forEach((genre) => map.set(genre.slug, genre)))
  return [...map.values()].sort((a, b) => a.name.localeCompare(b.name, 'zh-Hans-CN'))
}

export async function getHome(limit = 6): Promise<HomePayload> {
  try {
    const { data } = await http.get<ApiEnvelope<HomePayload>>('/home', { params: { limit } })
    return data.data
  } catch (error) {
    if (!shouldUseMock(error)) throw error
    activateDemoMode()
    return mockHome(await loadMockWorks(), limit)
  }
}

export async function getWorks(filters: WorkFilters = {}): Promise<PageResult<WorkCard>> {
  try {
    const { data } = await http.get<ApiEnvelope<PageResult<WorkCard>>>('/works', {
      params: cleanParams(filters),
    })
    return data.data
  } catch (error) {
    if (!shouldUseMock(error)) throw error
    activateDemoMode()
    return mockList(await loadMockWorks(), filters)
  }
}

export async function getWork(slug: string): Promise<WorkDetail> {
  try {
    const { data } = await http.get<ApiEnvelope<WorkDetail>>(`/works/${encodeURIComponent(slug)}`)
    return data.data
  } catch (error) {
    if (!shouldUseMock(error)) {
      if (isNotFound(error)) throw new ContentNotFoundError()
      throw error
    }
    activateDemoMode()
    const mockWorks = await loadMockWorks()
    const found = mockWorks.find((work) => work.slug === slug)
    if (!found) throw new ContentNotFoundError()
    return found
  }
}

export async function getRelated(slug: string, limit = 4): Promise<WorkCard[]> {
  try {
    const { data } = await http.get<ApiEnvelope<WorkCard[]>>(
      `/works/${encodeURIComponent(slug)}/related`,
      { params: { limit } },
    )
    return data.data
  } catch (error) {
    if (isNotFound(error)) return []
    if (!shouldUseMock(error)) throw error
    activateDemoMode()
    const mockWorks = await loadMockWorks()
    const current = mockWorks.find((work) => work.slug === slug)
    if (!current) return []
    return mockSorted(
      mockWorks.filter((work) => work.type === current.type && work.id !== current.id),
      'rating',
    ).slice(0, limit)
  }
}

export async function getGenres(type?: WorkType): Promise<Genre[]> {
  try {
    const { data } = await http.get<ApiEnvelope<Genre[]>>('/meta/genres', {
      params: type ? { type } : undefined,
    })
    return data.data
  } catch (error) {
    if (!shouldUseMock(error)) throw error
    activateDemoMode()
    return mockGenres(await loadMockWorks(), type)
  }
}
