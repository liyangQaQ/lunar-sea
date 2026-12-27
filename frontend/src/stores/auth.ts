import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import {
  changePasswordAccount,
  fetchMe,
  loginAccount,
  logoutAccount,
  registerAccount,
  updateAvatarAccount,
  updatePreferencesAccount,
  updateProfileAccount,
} from '@/api/account'
import {
  getApiErrorMessage,
  isNetworkUnavailable,
  isUnauthorized,
  setAuthToken,
  shouldUseMock,
} from '@/api/http'
import { AUTH_SESSION_KEY } from '@/config/account'
import { useAppStore } from '@/stores/app'
import type {
  AccountPreferences,
  AccountUser,
  AuthMode,
  AuthResponse,
  AvatarUpdatePayload,
  LoginPayload,
  PasswordChangePayload,
  ProfileUpdatePayload,
  RegisterPayload,
} from '@/types/account'
import { normalizeAccountUser } from '@/utils/account'
import {
  localChangePassword,
  localDemoUser,
  localLogin,
  localRegister,
  localRestoreUser,
  localUpdateAvatar,
  localUpdatePreferences,
  localUpdateProfile,
} from '@/utils/localAuth'

interface PersistedSession {
  mode: AuthMode
  token: string
  user: AccountUser
  remember: boolean
  loginAt: string
  expiresAt: string | null
}

function readSession(): PersistedSession | null {
  for (const storage of [window.localStorage, window.sessionStorage]) {
    try {
      const raw = storage.getItem(AUTH_SESSION_KEY)
      if (!raw) {
        continue
      }
      const parsed = JSON.parse(raw) as Partial<PersistedSession> | null
      if (
        parsed &&
        (parsed.mode === 'api' || parsed.mode === 'local') &&
        typeof parsed.token === 'string' &&
        parsed.user &&
        typeof parsed.user.id === 'number'
      ) {
        if (parsed.expiresAt) {
          const expiry = Date.parse(parsed.expiresAt)
          if (Number.isFinite(expiry) && expiry <= Date.now()) {
            storage.removeItem(AUTH_SESSION_KEY)
            continue
          }
        }
        return {
          mode: parsed.mode,
          token: parsed.token,
          user: normalizeAccountUser(parsed.user),
          remember: parsed.remember !== false,
          loginAt: parsed.loginAt ?? new Date().toISOString(),
          expiresAt: parsed.expiresAt ?? null,
        }
      }
    } catch {
      // Ignore corrupted local session data.
    }
  }
  return null
}

function clearStoredSession(): void {
  try {
    window.localStorage.removeItem(AUTH_SESSION_KEY)
    window.sessionStorage.removeItem(AUTH_SESSION_KEY)
  } catch {
    // Storage can be unavailable in private or embedded contexts.
  }
}

function localToken(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `local-${crypto.randomUUID()}`
  }
  return `local-${Date.now()}-${Math.random().toString(36).slice(2)}`
}

export const useAuthStore = defineStore('auth', () => {
  const user = ref<AccountUser | null>(null)
  const token = ref<string | null>(null)
  const mode = ref<AuthMode | null>(null)
  const remember = ref(true)
  const loginAt = ref<string | null>(null)
  const expiresAt = ref<string | null>(null)
  const initialized = ref(false)

  let initPromise: Promise<void> | null = null

  const isAuthenticated = computed(() => Boolean(user.value && token.value))
  const isLocalMode = computed(() => mode.value === 'local')
  const isAdmin = computed(
    () =>
      mode.value === 'api' &&
      !useAppStore().demoMode &&
      user.value?.role === 'ADMIN',
  )

  function persist(): void {
    if (!user.value || !token.value || !mode.value) {
      return
    }
    const payload: PersistedSession = {
      mode: mode.value,
      token: token.value,
      user: user.value,
      remember: remember.value,
      loginAt: loginAt.value ?? new Date().toISOString(),
      expiresAt: expiresAt.value,
    }
    try {
      const target = remember.value ? window.localStorage : window.sessionStorage
      const other = remember.value ? window.sessionStorage : window.localStorage
      other.removeItem(AUTH_SESSION_KEY)
      target.setItem(AUTH_SESSION_KEY, JSON.stringify(payload))
    } catch {
      // Ignore quota / privacy-mode failures; the in-memory session still works.
    }
  }

  function restoreSession(): void {
    const session = readSession()
    if (!session) {
      return
    }
    user.value = session.user
    token.value = session.token
    mode.value = session.mode
    remember.value = session.remember
    loginAt.value = session.loginAt
    expiresAt.value = session.expiresAt
    setAuthToken(session.mode === 'api' ? session.token : null)
  }

  function clearAuth(): void {
    user.value = null
    token.value = null
    mode.value = null
    loginAt.value = null
    expiresAt.value = null
    setAuthToken(null)
    clearStoredSession()
  }

  function applySession(
    next: AuthResponse,
    nextMode: AuthMode,
    nextRemember: boolean,
  ): void {
    user.value = normalizeAccountUser(next.user)
    token.value = next.token
    mode.value = nextMode
    remember.value = nextRemember
    loginAt.value = new Date().toISOString()
    expiresAt.value = next.expiresAt
    setAuthToken(nextMode === 'api' ? next.token : null)
    persist()
  }

  async function verify(): Promise<void> {
    if (!user.value || !token.value || !mode.value) {
      return
    }
    if (mode.value === 'local') {
      try {
        user.value = await localRestoreUser(user.value.id)
        persist()
      } catch {
        clearAuth()
      }
      return
    }
    setAuthToken(token.value)
    try {
      user.value = normalizeAccountUser(await fetchMe())
      persist()
    } catch (error) {
      if (shouldUseMock(error)) {
        useAppStore().enableDemoMode()
        return
      }
      clearAuth()
    }
  }

  function init(): Promise<void> {
    if (initPromise) {
      return initPromise
    }
    restoreSession()
    initPromise = verify().finally(() => {
      initialized.value = true
    })
    return initPromise
  }

  async function login(payload: LoginPayload): Promise<void> {
    try {
      const result = await loginAccount({
        identifier: payload.identifier.trim(),
        password: payload.password,
        rememberMe: payload.rememberMe,
      })
      applySession(result, 'api', payload.rememberMe)
    } catch (error) {
      if (!isNetworkUnavailable(error)) {
        throw new Error(getApiErrorMessage(error, '登录失败，请检查账号和密码'))
      }
      try {
        const localUser = await localLogin(payload.identifier, payload.password)
        applySession(
          { token: localToken(), expiresAt: null, user: localUser },
          'local',
          payload.rememberMe,
        )
        useAppStore().enableDemoMode()
      } catch (localError) {
        const message = localError instanceof Error ? localError.message : '本地演示登录失败'
        throw new Error(`后端未连接：${message}`)
      }
    }
  }

  async function loginDemo(rememberMe = true): Promise<void> {
    const localUser = await localDemoUser()
    applySession(
      { token: localToken(), expiresAt: null, user: localUser },
      'local',
      rememberMe,
    )
  }

  async function register(payload: RegisterPayload): Promise<void> {
    try {
      const result = await registerAccount({
        email: payload.email.trim(),
        username: payload.username.trim(),
        displayName: payload.displayName.trim(),
        password: payload.password,
      })
      applySession(result, 'api', true)
    } catch (error) {
      if (!isNetworkUnavailable(error)) {
        throw new Error(getApiErrorMessage(error, '注册失败，请稍后再试'))
      }
      const localUser = await localRegister(payload)
      applySession(
        { token: localToken(), expiresAt: null, user: localUser },
        'local',
        true,
      )
      useAppStore().enableDemoMode()
    }
  }

  async function logout(): Promise<void> {
    if (mode.value === 'api' && token.value) {
      try {
        await logoutAccount()
      } catch {
        // Local logout must always succeed even if the server is unreachable.
      }
    }
    clearAuth()
  }

  async function updateProfile(payload: ProfileUpdatePayload): Promise<void> {
    if (!user.value || !mode.value) {
      throw new Error('请先登录')
    }
    if (mode.value === 'api') {
      try {
        user.value = normalizeAccountUser(await updateProfileAccount(payload))
        persist()
      } catch (error) {
        if (isUnauthorized(error)) {
          clearAuth()
        }
        throw new Error(getApiErrorMessage(error, '保存资料失败'))
      }
      return
    }
    try {
      user.value = await localUpdateProfile(user.value.id, payload)
      persist()
    } catch (error) {
      throw new Error(error instanceof Error ? error.message : '保存资料失败')
    }
  }

  async function updateAvatar(payload: AvatarUpdatePayload): Promise<void> {
    if (!user.value || !mode.value) {
      throw new Error('请先登录')
    }
    if (mode.value === 'api') {
      try {
        user.value = normalizeAccountUser(await updateAvatarAccount(payload))
        persist()
      } catch (error) {
        if (isUnauthorized(error)) {
          clearAuth()
        }
        throw new Error(getApiErrorMessage(error, '保存头像失败'))
      }
      return
    }
    try {
      user.value = await localUpdateAvatar(user.value.id, payload)
      persist()
    } catch (error) {
      throw new Error(error instanceof Error ? error.message : '保存头像失败')
    }
  }

  async function updatePreferences(preferences: AccountPreferences): Promise<void> {
    if (!user.value || !mode.value) {
      throw new Error('请先登录')
    }
    if (mode.value === 'api') {
      try {
        user.value = normalizeAccountUser(await updatePreferencesAccount(preferences))
        persist()
      } catch (error) {
        if (isUnauthorized(error)) {
          clearAuth()
        }
        throw new Error(getApiErrorMessage(error, '保存设置失败'))
      }
      return
    }
    try {
      user.value = await localUpdatePreferences(user.value.id, preferences)
      persist()
    } catch (error) {
      throw new Error(error instanceof Error ? error.message : '保存设置失败')
    }
  }

  async function changePassword(payload: PasswordChangePayload): Promise<void> {
    if (!user.value || !mode.value) {
      throw new Error('请先登录')
    }
    if (mode.value === 'api') {
      try {
        await changePasswordAccount(payload)
      } catch (error) {
        if (isUnauthorized(error)) {
          clearAuth()
        }
        throw new Error(getApiErrorMessage(error, '修改密码失败'))
      }
      return
    }
    try {
      await localChangePassword(user.value.id, payload.currentPassword, payload.newPassword)
    } catch (error) {
      throw new Error(error instanceof Error ? error.message : '修改密码失败')
    }
  }

  return {
    user,
    token,
    mode,
    remember,
    loginAt,
    expiresAt,
    initialized,
    isAuthenticated,
    isLocalMode,
    isAdmin,
    init,
    login,
    loginDemo,
    register,
    logout,
    updateProfile,
    updateAvatar,
    updatePreferences,
    changePassword,
  }
})
