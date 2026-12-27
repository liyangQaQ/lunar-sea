import type { ApiEnvelope, PageResult } from '@/types/content'
import type {
  DiaryEntry,
  DiaryEntryFilters,
  DiaryImportEntry,
  DiaryImportResult,
} from '@/types/diary'
import { http } from './http'

export async function getDiaryEntries(
  filters: DiaryEntryFilters = {},
): Promise<PageResult<DiaryEntry>> {
  const { data } = await http.get<ApiEnvelope<PageResult<DiaryEntry>>>('/diary', {
    params: {
      page: filters.page ?? 1,
      size: filters.size ?? 30,
    },
  })
  return data.data
}

export async function importDiaryEntries(
  entries: DiaryImportEntry[],
): Promise<DiaryImportResult> {
  const { data } = await http.post<ApiEnvelope<DiaryImportResult>>('/diary/import', { entries })
  return data.data
}
