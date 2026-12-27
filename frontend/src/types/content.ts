export type WorkType = 'movie' | 'novel' | 'anime' | 'tv'

export type WorkStatus = 'completed' | 'ongoing' | 'upcoming'

export type SortKey = 'latest' | 'rating' | 'year' | 'title'

export interface Genre {
  slug: string
  name: string
}

export interface WorkCard {
  id: number
  slug: string
  type: WorkType
  typeLabel: string
  title: string
  originalTitle: string
  tagline: string
  summary: string
  coverUrl: string
  releaseYear: number
  status: WorkStatus
  statusLabel: string
  rating: number
  ratingCount: number
  creator: string
  region: string
  featured: boolean
  genres: Genre[]
  createdAt: string
}

export interface WorkDetail extends WorkCard {
  metadata: Record<string, string | number>
}

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  totalPages: number
}

export interface WorkFilters {
  type?: WorkType
  excludeType?: WorkType
  genre?: string
  keyword?: string
  year?: number
  status?: WorkStatus
  featured?: boolean
  sort?: SortKey
  page?: number
  size?: number
}

export interface CategoryStat {
  type: WorkType
  label: string
  englishLabel: string
  total: number
}

export interface HomePayload {
  featured: WorkCard[]
  ranking: WorkCard[]
  latest: WorkCard[]
  categories: CategoryStat[]
}

export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
  timestamp: string
}
