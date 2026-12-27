import { DEMO_ACCOUNT, LOCAL_ACCOUNTS_KEY } from '@/config/account'
import { safeAvatarUrl } from '@/utils/sanitize'
import type {
  AccountPreferences,
  AccountUser,
  AvatarUpdatePayload,
  ProfileUpdatePayload,
  RegisterPayload,
} from '@/types/account'
import { normalizePreferences } from '@/utils/account'

interface LocalAccount extends AccountUser {
  passwordSalt: string
  passwordHash: string
}

interface LocalAccountStore {
  nextId: number
  accounts: Record<string, LocalAccount>
}

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const USERNAME_PATTERN = /^[A-Za-z0-9_]{3,24}$/
const PBKDF2_ITERATIONS = 120_000

function emptyStore(): LocalAccountStore {
  return { nextId: 1, accounts: {} }
}

function loadStore(): LocalAccountStore {
  try {
    const raw = window.localStorage.getItem(LOCAL_ACCOUNTS_KEY)
    if (!raw) {
      return emptyStore()
    }
    const parsed = JSON.parse(raw) as Partial<LocalAccountStore>
    return {
      nextId: typeof parsed.nextId === 'number' ? parsed.nextId : 1,
      accounts:
        parsed.accounts && typeof parsed.accounts === 'object' ? parsed.accounts : {},
    }
  } catch {
    return emptyStore()
  }
}

function saveStore(store: LocalAccountStore): void {
  window.localStorage.setItem(LOCAL_ACCOUNTS_KEY, JSON.stringify(store))
}

function toUser(account: LocalAccount): AccountUser {
  return {
    id: account.id,
    email: account.email,
    username: account.username,
    displayName: account.displayName,
    bio: account.bio ?? '',
    avatarUrl: account.avatarUrl?.trim() || null,
    avatarColor: account.avatarColor || '#2c69e8',
    preferences: normalizePreferences(account.preferences),
    role: 'USER',
    createdAt: account.createdAt,
  }
}

function randomValue(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2)}`
}

function encodeBase64(bytes: Uint8Array): string {
  let binary = ''
  bytes.forEach((byte) => {
    binary += String.fromCharCode(byte)
  })
  return window.btoa(binary)
}

async function hashPassword(password: string, salt: string): Promise<string> {
  const subtle = typeof crypto !== 'undefined' ? crypto.subtle : undefined
  if (!subtle) {
    throw new Error('当前浏览器环境不支持本地演示账号')
  }
  const encoder = new TextEncoder()
  const key = await subtle.importKey(
    'raw',
    encoder.encode(password),
    'PBKDF2',
    false,
    ['deriveBits'],
  )
  const bits = await subtle.deriveBits(
    {
      name: 'PBKDF2',
      salt: encoder.encode(salt),
      iterations: PBKDF2_ITERATIONS,
      hash: 'SHA-256',
    },
    key,
    256,
  )
  return encodeBase64(new Uint8Array(bits))
}

async function ensureDemoAccount(store: LocalAccountStore): Promise<void> {
  if (store.accounts[DEMO_ACCOUNT.email]) {
    return
  }
  const salt = randomValue()
  store.accounts[DEMO_ACCOUNT.email] = {
    id: store.nextId++,
    email: DEMO_ACCOUNT.email,
    username: DEMO_ACCOUNT.username,
    displayName: DEMO_ACCOUNT.displayName,
    bio: DEMO_ACCOUNT.bio,
    avatarUrl: null,
    avatarColor: DEMO_ACCOUNT.avatarColor,
    preferences: normalizePreferences(undefined),
    role: 'USER',
    createdAt: new Date().toISOString(),
    passwordSalt: salt,
    passwordHash: await hashPassword(DEMO_ACCOUNT.password, salt),
  }
  saveStore(store)
}

function findByIdentifier(store: LocalAccountStore, identifier: string): LocalAccount | undefined {
  const normalized = identifier.trim().toLowerCase()
  return Object.values(store.accounts).find(
    (account) =>
      account.email.toLowerCase() === normalized ||
      account.username.toLowerCase() === normalized,
  )
}

function findById(store: LocalAccountStore, id: number): LocalAccount | undefined {
  return Object.values(store.accounts).find((account) => account.id === id)
}

function requireAccount(store: LocalAccountStore, id: number): LocalAccount {
  const account = findById(store, id)
  if (!account) {
    throw new Error('本地演示账号不存在，请重新登录')
  }
  return account
}

function assertRegistration(payload: RegisterPayload): void {
  if (!EMAIL_PATTERN.test(payload.email.trim())) {
    throw new Error('邮箱格式不正确')
  }
  if (!USERNAME_PATTERN.test(payload.username.trim())) {
    throw new Error('用户名需为 3–24 位字母、数字或下划线')
  }
  const displayName = payload.displayName.trim()
  if (displayName.length < 2 || displayName.length > 30) {
    throw new Error('昵称长度需在 2–30 个字符之间')
  }
  if (payload.password.length < 8 || payload.password.length > 72) {
    throw new Error('密码长度需在 8–72 位之间')
  }
}

export async function localDemoUser(): Promise<AccountUser> {
  const store = loadStore()
  await ensureDemoAccount(store)
  const account = store.accounts[DEMO_ACCOUNT.email]
  if (!account) {
    throw new Error('本地演示账号不可用')
  }
  return toUser(account)
}

export async function localLogin(identifier: string, password: string): Promise<AccountUser> {
  const store = loadStore()
  await ensureDemoAccount(store)
  const account = findByIdentifier(store, identifier)
  if (!account) {
    throw new Error('邮箱、用户名或密码不正确')
  }
  const candidate = await hashPassword(password, account.passwordSalt)
  if (candidate !== account.passwordHash) {
    throw new Error('邮箱、用户名或密码不正确')
  }
  return toUser(account)
}

export async function localRegister(payload: RegisterPayload): Promise<AccountUser> {
  assertRegistration(payload)
  const store = loadStore()
  await ensureDemoAccount(store)
  const email = payload.email.trim().toLowerCase()
  const username = payload.username.trim()

  if (Object.values(store.accounts).some((account) => account.email.toLowerCase() === email)) {
    throw new Error('这个邮箱已经注册过了')
  }
  if (
    Object.values(store.accounts).some(
      (account) => account.username.toLowerCase() === username.toLowerCase(),
    )
  ) {
    throw new Error('这个用户名已经被使用了')
  }

  const salt = randomValue()
  const account: LocalAccount = {
    id: store.nextId++,
    email,
    username,
    displayName: payload.displayName.trim(),
    bio: '',
    avatarUrl: null,
    avatarColor: '#2c69e8',
    preferences: normalizePreferences(undefined),
    role: 'USER',
    createdAt: new Date().toISOString(),
    passwordSalt: salt,
    passwordHash: await hashPassword(payload.password, salt),
  }
  store.accounts[email] = account
  saveStore(store)
  return toUser(account)
}

export async function localRestoreUser(id: number): Promise<AccountUser> {
  const store = loadStore()
  await ensureDemoAccount(store)
  return toUser(requireAccount(store, id))
}

export async function localUpdateProfile(
  userId: number,
  payload: ProfileUpdatePayload,
): Promise<AccountUser> {
  const store = loadStore()
  const account = requireAccount(store, userId)
  const username = payload.username.trim()
  const displayName = payload.displayName.trim()

  if (!USERNAME_PATTERN.test(username)) {
    throw new Error('用户名需为 3–24 位字母、数字或下划线')
  }
  if (displayName.length < 2 || displayName.length > 30) {
    throw new Error('昵称长度需在 2–30 个字符之间')
  }
  if (
    Object.values(store.accounts).some(
      (candidate) =>
        candidate.id !== account.id &&
        candidate.username.toLowerCase() === username.toLowerCase(),
    )
  ) {
    throw new Error('这个用户名已经被使用了')
  }
  if ((payload.bio ?? '').trim().length > 300) {
    throw new Error('个人简介不能超过 300 个字符')
  }
  if (payload.avatarUrl && payload.avatarUrl.length > 1_500_000) {
    throw new Error('头像图片过大，请重新上传')
  }
  const normalizedAvatar = payload.avatarUrl?.trim() ? safeAvatarUrl(payload.avatarUrl) : null
  if (payload.avatarUrl?.trim() && !normalizedAvatar) {
    throw new Error('头像必须是上传的图片或 https 地址')
  }

  account.displayName = displayName
  account.username = username
  account.bio = (payload.bio ?? '').trim()
  account.avatarUrl = normalizedAvatar
  account.avatarColor = payload.avatarColor
  saveStore(store)
  return toUser(account)
}

export async function localUpdateAvatar(
  userId: number,
  payload: AvatarUpdatePayload,
): Promise<AccountUser> {
  const store = loadStore()
  const account = requireAccount(store, userId)
  if (payload.avatarUrl && payload.avatarUrl.length > 1_500_000) {
    throw new Error('头像图片过大，请重新上传')
  }
  const normalizedAvatar = payload.avatarUrl?.trim() ? safeAvatarUrl(payload.avatarUrl) : null
  if (payload.avatarUrl?.trim() && !normalizedAvatar) {
    throw new Error('头像必须是上传的图片或 https 地址')
  }

  account.avatarUrl = normalizedAvatar
  account.avatarColor = payload.avatarColor
  saveStore(store)
  return toUser(account)
}

export async function localUpdatePreferences(
  userId: number,
  preferences: AccountPreferences,
): Promise<AccountUser> {
  const store = loadStore()
  const account = requireAccount(store, userId)
  account.preferences = normalizePreferences(preferences)
  saveStore(store)
  return toUser(account)
}

export async function localChangePassword(
  userId: number,
  currentPassword: string,
  newPassword: string,
): Promise<void> {
  const store = loadStore()
  const account = requireAccount(store, userId)
  const currentHash = await hashPassword(currentPassword, account.passwordSalt)
  if (currentHash !== account.passwordHash) {
    throw new Error('当前密码不正确')
  }
  const nextHash = await hashPassword(newPassword, account.passwordSalt)
  if (nextHash === currentHash) {
    throw new Error('新密码不能与当前密码相同')
  }
  if (newPassword.length < 8 || newPassword.length > 72) {
    throw new Error('新密码长度需在 8–72 位之间')
  }
  const salt = randomValue()
  account.passwordSalt = salt
  account.passwordHash = await hashPassword(newPassword, salt)
  saveStore(store)
}
