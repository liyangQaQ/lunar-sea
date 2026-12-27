import type { WorkType } from '@/types/content'

export type AuthMode = 'api' | 'local'

export type AccountRole = 'USER' | 'ADMIN'

export interface AccountPreferences {
  favoriteTypes: WorkType[]
  weeklyDigest: boolean
  releaseAlerts: boolean
  reduceMotion: boolean
  diaryImportEnabled: boolean
}

export interface AccountUser {
  id: number
  email: string
  username: string
  displayName: string
  bio: string
  avatarUrl: string | null
  avatarColor: string
  preferences: AccountPreferences
  role: AccountRole
  createdAt: string
}

export interface AuthResponse {
  token: string
  expiresAt: string | null
  user: AccountUser
}

export interface LoginPayload {
  identifier: string
  password: string
  rememberMe: boolean
}

export interface RegisterPayload {
  email: string
  username: string
  displayName: string
  password: string
}

export interface AvatarPresignResponse {
  enabled: boolean
  uploadUrl: string | null
  objectKey: string | null
  publicUrl: string | null
  contentType: string
  expiresAt: string | null
}

export interface AvatarUpdatePayload {
  avatarUrl: string | null
  avatarKey?: string | null
  avatarColor: string
}

export interface ProfileUpdatePayload extends AvatarUpdatePayload {
  displayName: string
  username: string
  bio: string
}

export interface PasswordChangePayload {
  currentPassword: string
  newPassword: string
}
