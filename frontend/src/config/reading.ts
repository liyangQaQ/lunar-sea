export interface ReadingCategoryMeta {
  slug: string
  label: string
  englishLabel: string
  monogram: string
  accent: string
  tint: string
  blurb: string
}

export const READING_CATEGORY_ORDER = [
  'literature',
  'scifi',
  'science',
  'fantasy',
  'romance',
  'lightnovel',
  'humanities',
  'business',
  'growth',
]

export const READING_CATEGORIES: Record<string, ReadingCategoryMeta> = {
  literature: {
    slug: 'literature',
    label: '文学',
    englishLabel: 'LITERATURE',
    monogram: '文',
    accent: '#98663d',
    tint: '#f1e5d4',
    blurb: '在别人的一生里，认出自己的某个瞬间。',
  },
  scifi: {
    slug: 'scifi',
    label: '科幻',
    englishLabel: 'SCI-FI',
    monogram: '星',
    accent: '#275f78',
    tint: '#e1edf0',
    blurb: '从宇宙的尺度回望，人类的孤独与浪漫。',
  },
  science: {
    slug: 'science',
    label: '科普',
    englishLabel: 'SCIENCE',
    monogram: '问',
    accent: '#537462',
    tint: '#e8ede4',
    blurb: '保持好奇，答案常常比问题更有趣。',
  },
  fantasy: {
    slug: 'fantasy',
    label: '幻想',
    englishLabel: 'FANTASY',
    monogram: '幻',
    accent: '#3b5178',
    tint: '#e4e9f0',
    blurb: '山河、道法与少年心气，去另一重世界活一次。',
  },
  romance: {
    slug: 'romance',
    label: '言情',
    englishLabel: 'ROMANCE',
    monogram: '情',
    accent: '#9e4b54',
    tint: '#f5e5e2',
    blurb: '每一次心动，都落在字里行间。',
  },
  lightnovel: {
    slug: 'lightnovel',
    label: '轻小说',
    englishLabel: 'LIGHT NOVEL',
    monogram: '轻',
    accent: '#5c5ba1',
    tint: '#ebe9f6',
    blurb: '异世界、青春与小小的奇迹，都在下一页。',
  },
  humanities: {
    slug: 'humanities',
    label: '人文',
    englishLabel: 'HUMANITIES',
    monogram: '史',
    accent: '#7e6643',
    tint: '#f0e6d4',
    blurb: '从历史的潮汐，看向此刻的我们。',
  },
  business: {
    slug: 'business',
    label: '财经',
    englishLabel: 'BUSINESS',
    monogram: '财',
    accent: '#42664b',
    tint: '#e5ede3',
    blurb: '关于金钱、判断与长期主义的清醒之书。',
  },
  growth: {
    slug: 'growth',
    label: '成长',
    englishLabel: 'GROWTH',
    monogram: '行',
    accent: '#9b6d3e',
    tint: '#f3e8d8',
    blurb: '把认知变成行动，让改变从这一页开始。',
  },
}

export const READING_FORMAT_LABELS: Record<string, string> = {
  epub: 'EPUB',
  txt: 'TXT',
  pdf: 'PDF',
  azw3: 'AZW3',
}

export function readingCategoryMeta(slug: string): ReadingCategoryMeta {
  return (
    READING_CATEGORIES[slug] ?? {
      slug,
      label: '其他',
      englishLabel: 'OTHER',
      monogram: '书',
      accent: '#756b5f',
      tint: '#eee9e1',
      blurb: '另一段值得度过的时间。',
    }
  )
}

export function formatCharacterCount(count: number): string {
  if (count >= 10000) {
    const value = count / 10000
    return `${value >= 100 ? value.toFixed(0) : value >= 10 ? value.toFixed(1) : value.toFixed(2)} 万字`
  }
  return `${count.toLocaleString('zh-CN')} 字`
}

export function formatReadingMinutes(minutes: number): string {
  if (minutes < 60) {
    return `约 ${Math.max(1, minutes)} 分钟`
  }
  const hours = minutes / 60
  if (hours < 10) {
    const whole = Math.floor(hours)
    const rest = Math.round((hours - whole) * 60)
    return rest > 0 ? `约 ${whole} 小时 ${rest} 分钟` : `约 ${whole} 小时`
  }
  return `约 ${Math.round(hours)} 小时`
}

export function languageLabel(code: string): string {
  if (code === 'zh') return '中文'
  if (code === 'en') return '英文'
  if (code === 'ja') return '日文'
  if (code === 'ko') return '韩文'
  return code || '中文'
}

export function formatProgressPercent(value: number): string {
  if (!Number.isFinite(value) || value <= 0) return '0'
  if (value >= 99.95) return '100'
  return value.toFixed(1)
}
