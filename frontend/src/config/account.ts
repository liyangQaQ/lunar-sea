import type { AccountPreferences } from '@/types/account'

export const LOCAL_ACCOUNTS_KEY = 'lunar-sea.accounts.v1'
export const AUTH_SESSION_KEY = 'lunar-sea.auth.v1'

export const DEMO_ACCOUNT = {
  email: 'demo@lunarsea.app',
  username: 'lunar',
  displayName: '月海旅人',
  password: 'lunar1234',
  bio: '在故事的潮汐里，打捞另一种人生。',
  avatarColor: '#2c69e8',
} as const

export const AVATAR_COLORS = [
  '#2c69e8',
  '#0f766e',
  '#b45309',
  '#7c3aed',
  '#be123c',
  '#475569',
] as const

export const DEFAULT_PREFERENCES: AccountPreferences = {
  favoriteTypes: [],
  weeklyDigest: true,
  releaseAlerts: true,
  reduceMotion: false,
  diaryImportEnabled: false,
}
