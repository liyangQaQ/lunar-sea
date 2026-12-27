import type { DiaryImportEntry } from '@/types/diary'

export interface ParsedDiaryFiles {
  entries: DiaryImportEntry[]
  warnings: string[]
}

const MAX_FILE_BYTES = 8 * 1024 * 1024
const MAX_CONTENT_LENGTH = 200_000
const MAX_TITLE_LENGTH = 120
const MAX_SOURCE_NAME_LENGTH = 255
const SUPPORTED_EXTENSIONS = new Set(['txt', 'md', 'markdown', 'json'])

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function isoDate(year: number, month: number, day: number): string | null {
  if (year < 1000 || month < 1 || month > 12 || day < 1 || day > 31) {
    return null
  }
  const date = new Date(Date.UTC(year, month - 1, day))
  if (
    date.getUTCFullYear() !== year ||
    date.getUTCMonth() !== month - 1 ||
    date.getUTCDate() !== day
  ) {
    return null
  }
  return `${year}-${pad(month)}-${pad(day)}`
}

export function extractDiaryDate(value: string): string | null {
  const text = value.trim()
  const separated = text.match(/(\d{4})\s*(?:[-/.]|年)\s*(\d{1,2})\s*(?:[-/.]|月)\s*(\d{1,2})\s*日?/)
  if (separated) {
    return isoDate(Number(separated[1]), Number(separated[2]), Number(separated[3]))
  }
  const compact = text.match(/(?:^|\D)(\d{4})(\d{2})(\d{2})(?:\D|$)/)
  if (compact) {
    return isoDate(Number(compact[1]), Number(compact[2]), Number(compact[3]))
  }
  return null
}

function dateFromValue(value: unknown): string | null {
  if (typeof value === 'number' && Number.isFinite(value)) {
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) {
      return null
    }
    return isoDate(date.getFullYear(), date.getMonth() + 1, date.getDate())
  }
  if (typeof value === 'string') {
    return extractDiaryDate(value)
  }
  return null
}

function dateFromTimestamp(timestamp: number): string | null {
  const date = new Date(timestamp)
  if (Number.isNaN(date.getTime())) {
    return null
  }
  return isoDate(date.getFullYear(), date.getMonth() + 1, date.getDate())
}

function normalizeContent(value: string): string {
  return value.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n')
}

function normalizeTitle(value: string): string {
  return value.replace(/\s+/g, ' ').trim().slice(0, MAX_TITLE_LENGTH)
}

function normalizeSourceName(value: string): string {
  return value.trim().slice(0, MAX_SOURCE_NAME_LENGTH)
}

function titleFromFilename(name: string): string {
  const base = name.replace(/\.[^.]+$/, '')
  return normalizeTitle(
    base
      .replace(/\d{4}\s*(?:[-/.]|年)?\s*\d{1,2}\s*(?:[-/.]|月)?\s*\d{1,2}\s*日?/g, ' ')
      .replace(/[-_.]+/g, ' ')
      .replace(/^[_\s]+|[_\s]+$/g, ''),
  )
}

function extractLeadingHeading(content: string): { title: string; content: string } {
  const lines = content.split('\n')
  let index = 0
  while (index < lines.length && !lines[index].trim()) {
    index++
  }
  const heading = lines[index]?.trim().match(/^#{1,6}\s+(.+)$/)
  if (!heading) {
    return { title: '', content }
  }
  return {
    title: normalizeTitle(heading[1]),
    content: lines.slice(index + 1).join('\n'),
  }
}

function extractLeadingDate(content: string): { date: string | null; content: string } {
  const lines = content.split('\n')
  let index = 0
  while (index < lines.length && !lines[index].trim()) {
    index++
  }
  const firstLine = lines[index]?.trim() ?? ''
  const dateOnly = /^(?:\d{4}\s*(?:[-/.]|年)\s*\d{1,2}\s*(?:[-/.]|月)\s*\d{1,2}\s*日?|\d{8})$/
  if (!dateOnly.test(firstLine)) {
    return { date: null, content }
  }
  return {
    date: extractDiaryDate(firstLine),
    content: lines.slice(index + 1).join('\n'),
  }
}

function splitFrontMatter(text: string): { meta: Record<string, string>; body: string } {
  if (!text.startsWith('---\n')) {
    return { meta: {}, body: text }
  }
  const lines = text.split('\n')
  let closing = -1
  for (let index = 1; index < lines.length; index++) {
    const line = lines[index].trim()
    if (line === '---' || line === '...') {
      closing = index
      break
    }
  }
  if (closing < 0) {
    return { meta: {}, body: text }
  }
  const meta: Record<string, string> = {}
  for (const line of lines.slice(1, closing)) {
    const match = line.match(/^([A-Za-z0-9_-]+)\s*:\s*(.*)$/)
    if (!match) {
      continue
    }
    meta[match[1].toLowerCase()] = match[2]
      .trim()
      .replace(/^(['"])(.*)\1$/, '$2')
  }
  return { meta, body: lines.slice(closing + 1).join('\n') }
}

function textEntry(
  file: File,
  text: string,
  warnings: string[],
): DiaryImportEntry | null {
  const frontMatter = splitFrontMatter(text)
  const leadingDate = extractLeadingDate(frontMatter.body)
  let content = leadingDate.content

  let title = frontMatter.meta.title ? normalizeTitle(frontMatter.meta.title) : ''
  const heading = extractLeadingHeading(content)
  if (heading.title && (!title || normalizeTitle(title) === heading.title)) {
    title = heading.title
    content = heading.content
  }
  if (!title) {
    title = titleFromFilename(file.name)
  }

  const entryDate =
    dateFromValue(frontMatter.meta.date) ??
    extractDiaryDate(file.name) ??
    leadingDate.date ??
    dateFromTimestamp(file.lastModified)
  if (!entryDate) {
    warnings.push(`${file.name}：无法识别日期，已跳过`)
    return null
  }
  content = content.replace(/^\s*\n/, '').trim()
  if (!content) {
    warnings.push(`${file.name}：正文为空，已跳过`)
    return null
  }
  if (content.length > MAX_CONTENT_LENGTH) {
    warnings.push(`${file.name}：内容超过 20 万个字符，已跳过`)
    return null
  }
  return {
    entryDate,
    title,
    content,
    sourceName: normalizeSourceName(file.name),
  }
}

function valueFrom(item: Record<string, unknown>, keys: string[]): unknown {
  for (const key of keys) {
    if (item[key] !== undefined && item[key] !== null) {
      return item[key]
    }
  }
  return undefined
}

function jsonEntry(
  raw: unknown,
  index: number,
  sourceName: string,
  warnings: string[],
): DiaryImportEntry | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    warnings.push(`${sourceName}：第 ${index + 1} 条不是有效的日记对象，已跳过`)
    return null
  }
  const item = raw as Record<string, unknown>
  const entryDate = dateFromValue(
    valueFrom(item, ['entryDate', 'date', 'day', 'createdAt', 'created_at', 'time']),
  )
  if (!entryDate) {
    warnings.push(`${sourceName}：第 ${index + 1} 条缺少可识别的日期，已跳过`)
    return null
  }
  const rawTitle = valueFrom(item, ['title', 'name'])
  let title = normalizeTitle(typeof rawTitle === 'string' ? rawTitle : '')
  const rawContent = valueFrom(item, ['content', 'text', 'body', 'note', 'markdown'])
  if (typeof rawContent !== 'string') {
    warnings.push(`${sourceName}：第 ${index + 1} 条缺少正文，已跳过`)
    return null
  }
  let content: string = normalizeContent(rawContent)
  const heading = extractLeadingHeading(content)
  if (heading.title && (!title || title === heading.title)) {
    title = heading.title
    content = heading.content
  }
  content = content.trim()
  if (!content) {
    warnings.push(`${sourceName}：第 ${index + 1} 条正文为空，已跳过`)
    return null
  }
  if (content.length > MAX_CONTENT_LENGTH) {
    warnings.push(`${sourceName}：第 ${index + 1} 条超过 20 万个字符，已跳过`)
    return null
  }
  return {
    entryDate,
    title,
    content,
    sourceName: normalizeSourceName(sourceName),
  }
}

function jsonEntries(
  file: File,
  text: string,
  warnings: string[],
): DiaryImportEntry[] {
  let parsed: unknown
  try {
    parsed = JSON.parse(text)
  } catch {
    warnings.push(`${file.name}：不是有效的 JSON 文件，已跳过`)
    return []
  }

  let candidates: unknown[]
  if (Array.isArray(parsed)) {
    candidates = parsed
  } else if (parsed && typeof parsed === 'object') {
    const root = parsed as Record<string, unknown>
    if (Array.isArray(root.entries)) {
      candidates = root.entries
    } else if (Array.isArray(root.diaries)) {
      candidates = root.diaries
    } else if (Array.isArray(root.data)) {
      candidates = root.data
    } else if (valueFrom(root, ['content', 'text', 'body', 'note']) !== undefined) {
      candidates = [root]
    } else {
      warnings.push(`${file.name}：没有找到 entries 日记数组，已跳过`)
      return []
    }
  } else {
    warnings.push(`${file.name}：JSON 内容格式不正确，已跳过`)
    return []
  }

  if (!candidates.length) {
    warnings.push(`${file.name}：文件中没有日记，已跳过`)
    return []
  }
  return candidates
    .map((raw, index) => jsonEntry(raw, index, file.name, warnings))
    .filter((entry): entry is DiaryImportEntry => entry !== null)
}

export async function parseDiaryFiles(files: File[]): Promise<ParsedDiaryFiles> {
  const entries: DiaryImportEntry[] = []
  const warnings: string[] = []

  for (const file of files) {
    const extension = file.name.toLowerCase().split('.').pop() ?? ''
    if (!SUPPORTED_EXTENSIONS.has(extension)) {
      warnings.push(`${file.name}：只支持 Markdown、TXT 和 JSON 文件，已跳过`)
      continue
    }
    if (file.size > MAX_FILE_BYTES) {
      warnings.push(`${file.name}：文件超过 8MB，已跳过`)
      continue
    }
    let raw: string
    try {
      raw = await file.text()
    } catch {
      warnings.push(`${file.name}：读取失败，已跳过`)
      continue
    }
    const text = normalizeContent(raw)
    if (!text.trim()) {
      warnings.push(`${file.name}：文件内容为空，已跳过`)
      continue
    }
    if (extension === 'json') {
      entries.push(...jsonEntries(file, text, warnings))
    } else {
      const entry = textEntry(file, text, warnings)
      if (entry) {
        entries.push(entry)
      }
    }
  }

  return { entries, warnings }
}
