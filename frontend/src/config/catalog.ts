import type { SortKey, WorkType } from '@/types/content'

export type GlyphName = 'film' | 'book' | 'screen' | 'frame' | 'series'

interface CategoryConfig {
  type: WorkType
  label: string
  englishLabel: string
  description: string
  color: string
  tint: string
  glyph: GlyphName
}

// 站点导航与作品列表展示的频道；文字阅读统一由「阅海」承接。
export const CHANNEL_ORDER: WorkType[] = ['movie', 'anime', 'tv']

export function isChannelType(type: WorkType): boolean {
  return CHANNEL_ORDER.includes(type)
}

export const CATEGORIES: Record<WorkType, CategoryConfig> = {
  movie: {
    type: 'movie',
    label: '电影',
    englishLabel: 'FILM',
    description: '在两个小时里，活完另一种人生。',
    color: '#2c69e8',
    tint: 'rgba(44, 105, 232, 0.10)',
    glyph: 'film',
  },
  novel: {
    type: 'novel',
    label: '小说',
    englishLabel: 'NOVEL',
    description: '把时间折进字里行间，慢慢读完。',
    color: '#a56400',
    tint: 'rgba(165, 100, 0, 0.10)',
    glyph: 'book',
  },
  anime: {
    type: 'anime',
    label: '番剧',
    englishLabel: 'ANIME',
    description: '每一帧，都是通往异世界的一扇窗。',
    color: '#0e7f57',
    tint: 'rgba(14, 127, 87, 0.10)',
    glyph: 'screen',
  },
  tv: {
    type: 'tv',
    label: '电视剧',
    englishLabel: 'TV SERIES',
    description: '一集接一集，在别人的故事里多住几晚。',
    color: '#c2412d',
    tint: 'rgba(194, 65, 45, 0.10)',
    glyph: 'series',
  },
}

export const SORT_OPTIONS: { value: SortKey; label: string }[] = [
  { value: 'latest', label: '最近入库' },
  { value: 'rating', label: '评分最高' },
  { value: 'year', label: '年份从新到旧' },
  { value: 'title', label: '标题 A—Z' },
]

export const CREATOR_LABELS: Record<WorkType, string> = {
  movie: '导演',
  novel: '作者',
  anime: '监督',
  tv: '导演',
}

/**
 * JSONB does not preserve key order, so the detail page renders facts in a
 * deliberate, per-media order derived from this list.
 */
export const METADATA_ORDER: Record<WorkType, string[]> = {
  movie: ['runtimeMinutes', 'director', 'cast', 'language'],
  novel: ['wordCount', 'chapters', 'serialization', 'publisher'],
  anime: ['episodes', 'studio', 'season', 'director', 'voiceCast'],
  tv: ['episodes', 'episodeMinutes', 'director', 'cast', 'network', 'language'],
}

const METADATA_LABELS: Record<string, string> = {
  runtimeMinutes: '片长',
  director: '导演',
  cast: '主演',
  language: '语言',
  wordCount: '篇幅',
  chapters: '章节',
  serialization: '连载状态',
  publisher: '出版',
  episodes: '集数',
  studio: '制作',
  season: '放送',
  voiceCast: '声优',
  episodeMinutes: '单集片长',
  network: '播出平台',
}

const METADATA_SUFFIXES: Record<string, string> = {
  runtimeMinutes: ' 分钟',
  chapters: ' 章',
  episodes: ' 集',
  episodeMinutes: ' 分钟',
}

export function formatMetadataValue(key: string, value: string | number): string {
  return `${value}${METADATA_SUFFIXES[key] ?? ''}`
}

export function formatMetadataLabel(key: string): string {
  return METADATA_LABELS[key] ?? key
}
