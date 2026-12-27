export function formatRatingCount(count: number): string {
  if (count >= 10000) {
    const value = (count / 10000).toFixed(1).replace(/\.0$/, '')
    return `${value} 万人评分`
  }
  return `${count.toLocaleString('zh-CN')} 人评分`
}

export function formatScore(score: number): string {
  return score.toFixed(1)
}

export function resolvePosterUrl(coverUrl: string | null | undefined): string {
  if (coverUrl && coverUrl.trim()) {
    return coverUrl
  }
  return '/favicon.svg'
}

export function workAltText(title: string): string {
  return `${title} 封面`
}
