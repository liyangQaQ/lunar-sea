export interface DiaryEntry {
  id: number
  entryDate: string
  title: string
  content: string
  sourceName: string
  createdAt: string
}

export interface DiaryEntryFilters {
  page?: number
  size?: number
}

export interface DiaryImportEntry {
  entryDate: string
  title: string
  content: string
  sourceName: string
}

export interface DiaryImportResult {
  imported: number
  skipped: number
  total: number
}
