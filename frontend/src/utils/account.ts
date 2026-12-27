import { CHANNEL_ORDER } from '@/config/catalog'
import { DEFAULT_PREFERENCES } from '@/config/account'
import type { AccountPreferences, AccountUser } from '@/types/account'

export function normalizePreferences(
  raw: Partial<AccountPreferences> | null | undefined,
): AccountPreferences {
  const favoriteTypes = Array.isArray(raw?.favoriteTypes)
    ? CHANNEL_ORDER.filter((type) => raw?.favoriteTypes?.includes(type))
    : []

  return {
    favoriteTypes,
    weeklyDigest:
      typeof raw?.weeklyDigest === 'boolean'
        ? raw.weeklyDigest
        : DEFAULT_PREFERENCES.weeklyDigest,
    releaseAlerts:
      typeof raw?.releaseAlerts === 'boolean'
        ? raw.releaseAlerts
        : DEFAULT_PREFERENCES.releaseAlerts,
    reduceMotion:
      typeof raw?.reduceMotion === 'boolean'
        ? raw.reduceMotion
        : DEFAULT_PREFERENCES.reduceMotion,
    diaryImportEnabled:
      typeof raw?.diaryImportEnabled === 'boolean'
        ? raw.diaryImportEnabled
        : DEFAULT_PREFERENCES.diaryImportEnabled,
  }
}

export function normalizeAccountUser(raw: AccountUser): AccountUser {
  return {
    id: raw.id,
    email: raw.email ?? '',
    username: raw.username ?? '',
    displayName: raw.displayName ?? raw.username ?? '月海用户',
    bio: raw.bio ?? '',
    avatarUrl: raw.avatarUrl?.trim() || null,
    avatarColor: raw.avatarColor || '#2c69e8',
    preferences: normalizePreferences(raw.preferences),
    role: raw.role === 'ADMIN' ? 'ADMIN' : 'USER',
    createdAt: raw.createdAt ?? new Date().toISOString(),
  }
}

export function formatJoinedDate(isoDate: string): string {
  const date = new Date(isoDate)
  if (Number.isNaN(date.getTime())) {
    return '—'
  }
  return `${new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: 'long' }).format(date)}加入`
}

export function formatSessionTime(isoDate: string | null): string {
  if (!isoDate) {
    return '—'
  }
  const date = new Date(isoDate)
  if (Number.isNaN(date.getTime())) {
    return '—'
  }
  return new Intl.DateTimeFormat('zh-CN', {
    month: 'long',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date)
}
