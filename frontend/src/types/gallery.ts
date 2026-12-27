export type GalleryOrientation = 'landscape' | 'portrait' | 'square'

export type GallerySort = 'curated' | 'latest' | 'title'

export interface GalleryCategoryRef {
  slug: string
  label: string
  englishLabel: string
  tone: string
  tint: string
}

export interface GalleryCategory extends GalleryCategoryRef {
  description: string
  total: number
  sortOrder?: number
}

export interface GalleryImage {
  id: number
  slug: string
  title: string
  subtitle: string
  description: string
  imageUrl: string
  thumbnailUrl: string
  sourceFile: string
  sourceId: string | null
  sourcePage: number
  sourcePages: number
  fileSize: number
  fileFormat: string
  width: number
  height: number
  orientation: GalleryOrientation
  category: GalleryCategoryRef
  author: string
  location: string
  year: number
  palette: string[]
  tags: string[]
  featured: boolean
  createdAt: string
  sortOrder?: number
}

export interface GalleryFilters {
  category?: string
  orientation?: GalleryOrientation
  keyword?: string
  featured?: boolean
  sort?: GallerySort
  page?: number
  size?: number
}
