import { http } from './http'
import type {
  AccountPreferences,
  AccountUser,
  AuthResponse,
  AvatarPresignResponse,
  AvatarUpdatePayload,
  LoginPayload,
  PasswordChangePayload,
  ProfileUpdatePayload,
  RegisterPayload,
} from '@/types/account'
import type { ApiEnvelope } from '@/types/content'

export async function loginAccount(payload: LoginPayload): Promise<AuthResponse> {
  const { data } = await http.post<ApiEnvelope<AuthResponse>>('/auth/login', payload)
  return data.data
}

export async function registerAccount(payload: RegisterPayload): Promise<AuthResponse> {
  const { data } = await http.post<ApiEnvelope<AuthResponse>>('/auth/register', payload)
  return data.data
}

export async function fetchMe(): Promise<AccountUser> {
  const { data } = await http.get<ApiEnvelope<AccountUser>>('/auth/me')
  return data.data
}

export async function logoutAccount(): Promise<void> {
  await http.post<ApiEnvelope<null>>('/auth/logout')
}

export async function updateProfileAccount(payload: ProfileUpdatePayload): Promise<AccountUser> {
  const { data } = await http.put<ApiEnvelope<AccountUser>>('/account/profile', payload)
  return data.data
}

export async function presignAvatarUpload(
  contentType: string,
  fileSize: number,
): Promise<AvatarPresignResponse> {
  const { data } = await http.post<ApiEnvelope<AvatarPresignResponse>>('/account/avatar/presign', {
    contentType,
    fileSize,
  })
  return data.data
}

export async function uploadBlobToPresignedUrl(
  uploadUrl: string,
  blob: Blob,
  contentType: string,
): Promise<void> {
  const response = await fetch(uploadUrl, {
    method: 'PUT',
    headers: {
      'Content-Type': contentType,
    },
    body: blob,
  })
  if (!response.ok) {
    throw new Error(`对象存储上传失败（HTTP ${response.status}）`)
  }
}

export async function updateAvatarAccount(payload: AvatarUpdatePayload): Promise<AccountUser> {
  const { data } = await http.put<ApiEnvelope<AccountUser>>('/account/avatar', payload)
  return data.data
}

export async function updatePreferencesAccount(
  preferences: AccountPreferences,
): Promise<AccountUser> {
  const { data } = await http.put<ApiEnvelope<AccountUser>>('/account/preferences', {
    preferences,
  })
  return data.data
}

export async function changePasswordAccount(payload: PasswordChangePayload): Promise<void> {
  await http.post<ApiEnvelope<null>>('/account/password', payload)
}
