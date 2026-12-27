<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { presignAvatarUpload, uploadBlobToPresignedUrl } from '@/api/account'
import AppIcon from '@/components/AppIcon.vue'
import CategoryGlyph from '@/components/CategoryGlyph.vue'
import SettingSwitch from '@/components/SettingSwitch.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { AVATAR_COLORS, DEFAULT_PREFERENCES } from '@/config/account'
import { CATEGORIES, CHANNEL_ORDER } from '@/config/catalog'
import { useAuthStore } from '@/stores/auth'
import type { AccountPreferences } from '@/types/account'
import type { WorkType } from '@/types/content'
import { formatJoinedDate, formatSessionTime, normalizePreferences } from '@/utils/account'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const tabs = [
  { id: 'profile', label: '个人资料', icon: 'user' },
  { id: 'security', label: '账号安全', icon: 'shield' },
  { id: 'preferences', label: '偏好设置', icon: 'settings' },
] as const

type TabId = (typeof tabs)[number]['id']

const activeTab = computed<TabId>(() => {
  const raw = route.query.tab
  const value = Array.isArray(raw) ? raw[0] : raw
  return tabs.some((tab) => tab.id === value) ? (value as TabId) : 'profile'
})

function tabRoute(id: TabId) {
  return { name: 'account', query: { ...route.query, tab: id } }
}

const categoryOptions = CHANNEL_ORDER.map((type) => CATEGORIES[type])

/* ---------- profile ---------- */

const profileForm = reactive({
  displayName: '',
  username: '',
  bio: '',
  avatarUrl: null as string | null,
  avatarColor: '#2c69e8',
})
const profileSnapshot = ref('')
const profileSaving = ref(false)
const profileError = ref('')
const profileMessage = ref('')
const avatarInput = ref<HTMLInputElement | null>(null)
const avatarSaving = ref(false)
const avatarError = ref('')
const avatarMessage = ref('')

const profileDirty = computed(() => JSON.stringify(profileForm) !== profileSnapshot.value)
const avatarPreview = computed(() => ({
  displayName: profileForm.displayName || auth.user?.displayName || '月海用户',
  username: profileForm.username || auth.user?.username || '',
  avatarUrl: profileForm.avatarUrl,
  avatarColor: profileForm.avatarColor,
}))

function syncProfile(): void {
  const user = auth.user
  if (!user) {
    return
  }
  profileForm.displayName = user.displayName
  profileForm.username = user.username
  profileForm.bio = user.bio
  profileForm.avatarUrl = user.avatarUrl
  profileForm.avatarColor = user.avatarColor
  profileSnapshot.value = JSON.stringify(profileForm)
  avatarError.value = ''
  avatarMessage.value = ''
}

function markAvatarSnapshot(): void {
  const user = auth.user
  if (!user) {
    return
  }
  const snapshot = JSON.parse(profileSnapshot.value) as Record<string, unknown>
  snapshot.avatarUrl = user.avatarUrl
  snapshot.avatarColor = user.avatarColor
  profileSnapshot.value = JSON.stringify(snapshot)
}

watch(
  () => auth.user?.id,
  () => syncProfile(),
  { immediate: true },
)

function openAvatarPicker(): void {
  if (avatarSaving.value || profileSaving.value) {
    return
  }
  avatarInput.value?.click()
}

async function persistAvatar(): Promise<void> {
  avatarError.value = ''
  avatarMessage.value = ''
  try {
    await auth.updateAvatar({
      avatarUrl: profileForm.avatarUrl?.trim() || null,
      avatarColor: profileForm.avatarColor,
    })
    markAvatarSnapshot()
    avatarMessage.value = '头像已保存'
  } catch (error) {
    // Keep the editor in sync with the last avatar that the server accepted.
    profileForm.avatarUrl = auth.user?.avatarUrl ?? null
    profileForm.avatarColor = auth.user?.avatarColor ?? '#2c69e8'
    avatarError.value = error instanceof Error ? error.message : '保存头像失败'
  }
}

async function removeAvatar(): Promise<void> {
  if (avatarSaving.value || profileSaving.value || !profileForm.avatarUrl) {
    return
  }
  profileForm.avatarUrl = null
  avatarSaving.value = true
  try {
    await persistAvatar()
  } finally {
    avatarSaving.value = false
  }
}

async function selectAvatarColor(color: string): Promise<void> {
  if (avatarSaving.value || profileSaving.value || profileForm.avatarColor === color) {
    return
  }
  profileForm.avatarColor = color
  avatarSaving.value = true
  try {
    await persistAvatar()
  } finally {
    avatarSaving.value = false
  }
}

function renderAvatarCanvas(file: File): Promise<HTMLCanvasElement> {
  return new Promise((resolve, reject) => {
    const objectUrl = URL.createObjectURL(file)
    const image = new Image()
    image.onload = () => {
      try {
        const size = 256
        const canvas = document.createElement('canvas')
        canvas.width = size
        canvas.height = size
        const context = canvas.getContext('2d')
        if (!context) {
          throw new Error('Canvas is not available')
        }
        const scale = Math.max(size / image.width, size / image.height)
        const width = image.width * scale
        const height = image.height * scale
        context.drawImage(image, (size - width) / 2, (size - height) / 2, width, height)
        resolve(canvas)
      } catch (error) {
        reject(error)
      } finally {
        URL.revokeObjectURL(objectUrl)
      }
    }
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl)
      reject(new Error('Image load failed'))
    }
    image.src = objectUrl
  })
}

function canvasToJpegBlob(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => {
        if (!blob) {
          reject(new Error('Blob conversion failed'))
          return
        }
        resolve(blob)
      },
      'image/jpeg',
      0.86,
    )
  })
}

async function handleAvatarChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || avatarSaving.value || profileSaving.value) {
    return
  }
  avatarError.value = ''
  avatarMessage.value = ''
  if (!/^image\/(png|jpeg|webp)$/.test(file.type)) {
    avatarError.value = '请选择 JPG、PNG 或 WebP 图片'
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    avatarError.value = '图片不能超过 5MB'
    return
  }
  avatarSaving.value = true
  try {
    let canvas: HTMLCanvasElement
    try {
      canvas = await renderAvatarCanvas(file)
    } catch {
      avatarError.value = '头像处理失败，请换一张图片'
      return
    }

    if (auth.mode === 'api') {
      try {
        const blob = await canvasToJpegBlob(canvas)
        const presign = await presignAvatarUpload('image/jpeg', blob.size)
        if (presign.enabled && presign.uploadUrl && presign.objectKey) {
          await uploadBlobToPresignedUrl(presign.uploadUrl, blob, presign.contentType)
          await auth.updateAvatar({
            avatarUrl: null,
            avatarKey: presign.objectKey,
            avatarColor: profileForm.avatarColor,
          })
          profileForm.avatarUrl = auth.user?.avatarUrl ?? presign.publicUrl
          markAvatarSnapshot()
          avatarMessage.value = '头像已上传至云端并保存'
          return
        }
      } catch (error) {
        profileForm.avatarUrl = auth.user?.avatarUrl ?? null
        avatarError.value = error instanceof Error ? error.message : '头像上传失败，请稍后重试'
        return
      }
    }

    profileForm.avatarUrl = canvas.toDataURL('image/jpeg', 0.86)
    await persistAvatar()
  } finally {
    avatarSaving.value = false
  }
}

async function saveProfile(): Promise<void> {
  profileError.value = ''
  profileMessage.value = ''
  if (avatarSaving.value) {
    profileError.value = '头像正在保存，请稍候'
    return
  }
  const displayName = profileForm.displayName.trim()
  const username = profileForm.username.trim()
  const bio = profileForm.bio.trim()
  if (displayName.length < 2 || displayName.length > 30) {
    profileError.value = '昵称长度需在 2–30 个字符之间'
    return
  }
  if (!/^[A-Za-z0-9_]{3,24}$/.test(username)) {
    profileError.value = '用户名需为 3–24 位字母、数字或下划线'
    return
  }
  if (bio.length > 300) {
    profileError.value = '个人简介不能超过 300 个字符'
    return
  }
  profileSaving.value = true
  try {
    await auth.updateProfile({
      displayName,
      username,
      bio,
      avatarUrl: profileForm.avatarUrl?.trim() || null,
      avatarColor: profileForm.avatarColor,
    })
    syncProfile()
    profileMessage.value = '个人资料已保存'
  } catch (saveError) {
    profileError.value = saveError instanceof Error ? saveError.message : '保存资料失败'
  } finally {
    profileSaving.value = false
  }
}

/* ---------- security ---------- */

const passwordForm = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
})
const passwordSaving = ref(false)
const passwordError = ref('')
const passwordMessage = ref('')

async function submitPassword(): Promise<void> {
  passwordError.value = ''
  passwordMessage.value = ''
  if (!passwordForm.currentPassword) {
    passwordError.value = '请输入当前密码'
    return
  }
  if (passwordForm.newPassword.length < 8 || passwordForm.newPassword.length > 72) {
    passwordError.value = '新密码长度需在 8–72 位之间'
    return
  }
  if (passwordForm.newPassword === passwordForm.currentPassword) {
    passwordError.value = '新密码不能与当前密码相同'
    return
  }
  if (passwordForm.newPassword !== passwordForm.confirmPassword) {
    passwordError.value = '两次输入的新密码不一致'
    return
  }
  passwordSaving.value = true
  try {
    await auth.changePassword({
      currentPassword: passwordForm.currentPassword,
      newPassword: passwordForm.newPassword,
    })
    passwordForm.currentPassword = ''
    passwordForm.newPassword = ''
    passwordForm.confirmPassword = ''
    passwordMessage.value = auth.isLocalMode
      ? '密码已更新（仅保存在当前浏览器）'
      : '密码已更新，其他设备上的登录会话已失效'
  } catch (changeError) {
    passwordError.value = changeError instanceof Error ? changeError.message : '修改密码失败'
  } finally {
    passwordSaving.value = false
  }
}

/* ---------- preferences ---------- */

const preferences = reactive<AccountPreferences>({
  ...DEFAULT_PREFERENCES,
  favoriteTypes: [],
})
const preferencesSnapshot = ref('')
const preferenceSaving = ref(false)
const preferenceError = ref('')
const preferenceMessage = ref('')

const preferencesDirty = computed(
  () => JSON.stringify(preferences) !== preferencesSnapshot.value,
)

function syncPreferences(): void {
  const normalized = normalizePreferences(auth.user?.preferences)
  preferences.favoriteTypes = [...normalized.favoriteTypes]
  preferences.weeklyDigest = normalized.weeklyDigest
  preferences.releaseAlerts = normalized.releaseAlerts
  preferences.reduceMotion = normalized.reduceMotion
  preferences.diaryImportEnabled = normalized.diaryImportEnabled
  preferencesSnapshot.value = JSON.stringify(preferences)
}

watch(
  () => auth.user?.id,
  () => syncPreferences(),
  { immediate: true },
)

function toggleFavoriteType(type: WorkType): void {
  const index = preferences.favoriteTypes.indexOf(type)
  if (index >= 0) {
    preferences.favoriteTypes.splice(index, 1)
  } else {
    preferences.favoriteTypes.push(type)
  }
}

async function savePreferences(): Promise<void> {
  preferenceError.value = ''
  preferenceMessage.value = ''
  preferenceSaving.value = true
  try {
    await auth.updatePreferences({
      favoriteTypes: [...preferences.favoriteTypes],
        weeklyDigest: preferences.weeklyDigest,
        releaseAlerts: preferences.releaseAlerts,
        reduceMotion: preferences.reduceMotion,
        diaryImportEnabled: preferences.diaryImportEnabled,
      })
    syncPreferences()
    preferenceMessage.value = '偏好设置已保存'
  } catch (saveError) {
    preferenceError.value = saveError instanceof Error ? saveError.message : '保存设置失败'
  } finally {
    preferenceSaving.value = false
  }
}

/* ---------- session ---------- */

watch(
  () => auth.isAuthenticated,
  (authenticated) => {
    if (!authenticated && route.name === 'account') {
      void router.replace({ name: 'login', query: { redirect: route.fullPath } })
    }
  },
)

async function handleLogout(): Promise<void> {
  await auth.logout()
}
</script>

<template>
  <section class="account">
    <div class="container">
      <header class="account__head">
        <div>
          <p class="eyebrow">Account / 账号主页</p>
          <h1>账号主页</h1>
          <p class="account__lede">管理你的头像、个人资料与内容偏好。</p>
        </div>
        <div class="account__badges">
          <span v-if="auth.isAdmin" class="account-mode account-mode--admin">
            <AppIcon name="shield" :size="12" />
            管理员
          </span>
          <span v-if="auth.isLocalMode" class="account-mode account-mode--local">本地演示账号</span>
          <span v-else class="account-mode">月海账号</span>
        </div>
      </header>

      <div v-if="auth.user" class="account__layout">
        <aside class="account-side">
          <div class="account-side__profile">
            <UserAvatar :user="auth.user" :size="64" />
            <div class="account-side__identity">
              <h2>{{ auth.user.displayName }}</h2>
              <p class="account-side__handle">@{{ auth.user.username }}</p>
            </div>
          </div>

          <nav class="account-nav" aria-label="账号设置">
            <RouterLink
              v-for="tab in tabs"
              :key="tab.id"
              class="account-nav__link"
              :class="{ 'is-active': activeTab === tab.id }"
              :to="tabRoute(tab.id)"
              :aria-current="activeTab === tab.id ? 'page' : undefined"
            >
              <AppIcon :name="tab.icon" :size="16" />
              {{ tab.label }}
            </RouterLink>
            <RouterLink
              v-if="auth.isAdmin"
              class="account-nav__link account-nav__link--admin"
              :to="{ name: 'gallery', query: { manage: '1' } }"
            >
              <AppIcon name="image" :size="16" />
              图库管理
            </RouterLink>
            <RouterLink
              v-if="auth.isAdmin"
              class="account-nav__link account-nav__link--admin"
              :to="{ name: 'admin-resources' }"
            >
              <AppIcon name="upload" :size="16" />
              资源管理
            </RouterLink>
          </nav>

          <div class="account-side__meta">
            <p>
              <span>加入月海</span>
              <strong>{{ formatJoinedDate(auth.user.createdAt) }}</strong>
            </p>
            <p>
              <span>账号类型</span>
              <strong>{{ auth.isLocalMode ? '本地演示' : '后端账号' }}</strong>
            </p>
            <p v-if="auth.isAdmin">
              <span>账号权限</span>
              <strong>图库管理员</strong>
            </p>
          </div>

          <button class="account-nav__logout" type="button" @click="handleLogout">
            <AppIcon name="log-out" :size="15" />
            退出登录
          </button>
        </aside>

        <div class="account-panel">
          <!-- ============================== PROFILE ============================== -->
          <template v-if="activeTab === 'profile'">
            <header class="panel-head">
              <h2>个人资料</h2>
              <p>这些信息会显示在你的账号主页上，修改后记得保存。</p>
            </header>

            <form class="account-form" novalidate @submit.prevent="saveProfile">
              <section class="account-card avatar-editor" :aria-busy="avatarSaving">
                <UserAvatar :user="avatarPreview" :size="88" />
                <div class="avatar-editor__body">
                  <div>
                    <h3>头像</h3>
                    <p class="avatar-editor__hint">
                      支持 JPG、PNG、WebP，最大 5MB；上传后会裁成 256×256 的正方形并自动保存。
                    </p>
                  </div>
                  <div class="avatar-editor__actions">
                    <button
                      class="btn btn--ghost"
                      type="button"
                      :disabled="avatarSaving || profileSaving"
                      @click="openAvatarPicker"
                    >
                      <AppIcon name="camera" :size="15" />
                      {{ avatarSaving ? '正在保存…' : '更换头像' }}
                    </button>
                    <button
                      v-if="profileForm.avatarUrl"
                      class="btn btn--text"
                      type="button"
                      :disabled="avatarSaving || profileSaving"
                      @click="removeAvatar"
                    >
                      <AppIcon name="trash" :size="14" />
                      移除头像
                    </button>
                    <input
                      ref="avatarInput"
                      class="visually-hidden"
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      :disabled="avatarSaving || profileSaving"
                      @change="handleAvatarChange"
                    />
                  </div>
                  <div class="avatar-colors" role="group" aria-label="头像底色">
                    <button
                      v-for="color in AVATAR_COLORS"
                      :key="color"
                      class="avatar-color"
                      :class="{ 'is-selected': profileForm.avatarColor === color }"
                      type="button"
                      :style="{ '--swatch': color }"
                      :aria-label="`使用头像底色 ${color}`"
                      :aria-pressed="profileForm.avatarColor === color"
                      :disabled="avatarSaving || profileSaving"
                      @click="selectAvatarColor(color)"
                    ></button>
                  </div>
                  <p
                    v-if="avatarError"
                    class="account-message account-message--error avatar-editor__status"
                    role="alert"
                  >
                    {{ avatarError }}
                  </p>
                  <p
                    v-else-if="avatarMessage"
                    class="account-message account-message--success avatar-editor__status"
                    role="status"
                  >
                    {{ avatarMessage }}
                  </p>
                </div>
              </section>

              <section class="account-card account-form__card">
                <div class="account-form__grid">
                  <label class="account-field">
                    <span class="account-field__label">昵称</span>
                    <input
                      v-model.trim="profileForm.displayName"
                      class="account-field__input"
                      type="text"
                      name="displayName"
                      maxlength="30"
                      autocomplete="nickname"
                    />
                  </label>

                  <label class="account-field">
                    <span class="account-field__label">
                      用户名
                      <span class="account-field__hint">3–24 位字母、数字或下划线</span>
                    </span>
                    <input
                      v-model.trim="profileForm.username"
                      class="account-field__input"
                      type="text"
                      name="username"
                      maxlength="24"
                      autocomplete="username"
                    />
                  </label>
                </div>

                <label class="account-field">
                  <span class="account-field__label">
                    邮箱
                    <span class="account-field__hint">登录邮箱暂不支持修改</span>
                  </span>
                  <input
                    class="account-field__input"
                    type="email"
                    :value="auth.user.email"
                    disabled
                  />
                </label>

                <label class="account-field">
                  <span class="account-field__label">
                    个人简介
                    <span class="account-field__hint">{{ profileForm.bio.length }} / 300</span>
                  </span>
                  <textarea
                    v-model="profileForm.bio"
                    class="account-field__textarea"
                    name="bio"
                    rows="3"
                    maxlength="300"
                    placeholder="介绍一下你喜欢的故事类型，或此刻的观看状态…"
                  ></textarea>
                </label>

                <p v-if="profileError" class="account-message account-message--error" role="alert">
                  {{ profileError }}
                </p>
                <p v-if="profileMessage" class="account-message account-message--success" role="status">
                  {{ profileMessage }}
                </p>

                <div class="account-form__actions">
                  <button
                    class="btn btn--primary"
                    type="submit"
                    :disabled="!profileDirty || profileSaving || avatarSaving"
                  >
                    {{ profileSaving ? '正在保存…' : '保存资料' }}
                  </button>
                  <button
                    class="btn btn--ghost"
                    type="button"
                    :disabled="!profileDirty || profileSaving || avatarSaving"
                    @click="syncProfile"
                  >
                    撤销修改
                  </button>
                </div>
              </section>
            </form>
          </template>

          <!-- ============================== SECURITY ============================== -->
          <template v-else-if="activeTab === 'security'">
            <header class="panel-head">
              <h2>账号安全</h2>
              <p>查看当前登录方式，或修改账号密码。</p>
            </header>

            <section class="account-card">
              <div class="security-card-head">
                <span class="security-icon" aria-hidden="true">
                  <AppIcon name="shield" :size="18" />
                </span>
                <div>
                  <h3>
                    {{ auth.isLocalMode ? '本地演示账号' : '月海账号 · 加密会话' }}
                  </h3>
                  <p>
                    {{
                      auth.isLocalMode
                        ? '资料、头像和密码只保存在当前浏览器中，不会上传到后端。'
                        : '通过后端 Bearer 会话登录，密码仅以 PBKDF2 哈希保存。'
                    }}
                  </p>
                </div>
              </div>

              <dl class="security-facts">
                <div>
                  <dt>登录邮箱</dt>
                  <dd>{{ auth.user.email }}</dd>
                </div>
                <div>
                  <dt>本次登录</dt>
                  <dd>{{ formatSessionTime(auth.loginAt) }}</dd>
                </div>
                <div>
                  <dt>会话有效期</dt>
                  <dd>
                    {{
                      auth.expiresAt
                        ? formatSessionTime(auth.expiresAt)
                        : auth.isLocalMode
                          ? '仅保存在当前浏览器'
                          : '—'
                    }}
                  </dd>
                </div>
              </dl>

              <button class="btn btn--ghost" type="button" @click="handleLogout">
                <AppIcon name="log-out" :size="15" />
                退出当前账号
              </button>
            </section>

            <section class="account-card">
              <h3>修改密码</h3>
              <p>修改后，其他设备上的登录会话会失效；当前会话保持不变。</p>

              <form class="security-form" novalidate @submit.prevent="submitPassword">
                <label class="account-field">
                  <span class="account-field__label">当前密码</span>
                  <input
                    v-model="passwordForm.currentPassword"
                    class="account-field__input"
                    type="password"
                    name="currentPassword"
                    autocomplete="current-password"
                  />
                </label>
                <label class="account-field">
                  <span class="account-field__label">新密码</span>
                  <input
                    v-model="passwordForm.newPassword"
                    class="account-field__input"
                    type="password"
                    name="newPassword"
                    autocomplete="new-password"
                    placeholder="至少 8 位字符"
                  />
                </label>
                <label class="account-field">
                  <span class="account-field__label">确认新密码</span>
                  <input
                    v-model="passwordForm.confirmPassword"
                    class="account-field__input"
                    type="password"
                    name="confirmPassword"
                    autocomplete="new-password"
                    placeholder="再输入一次新密码"
                  />
                </label>

                <p v-if="passwordError" class="account-message account-message--error" role="alert">
                  {{ passwordError }}
                </p>
                <p v-if="passwordMessage" class="account-message account-message--success" role="status">
                  {{ passwordMessage }}
                </p>

                <div class="account-form__actions">
                  <button class="btn btn--primary" type="submit" :disabled="passwordSaving">
                    {{ passwordSaving ? '正在更新…' : '更新密码' }}
                  </button>
                </div>
              </form>
            </section>
          </template>

          <!-- ============================== PREFERENCES ============================== -->
          <template v-else>
            <header class="panel-head">
              <h2>偏好设置</h2>
              <p>调整你希望看到的频道与通知方式。</p>
            </header>

            <form class="account-form" novalidate @submit.prevent="savePreferences">
              <section class="account-card">
                <div class="account-card__head">
                  <h3>频道偏好</h3>
                  <p>选中的频道会优先显示在首页的频道列表里。</p>
                </div>
                <div class="preference-types" role="group" aria-label="偏好频道">
                  <button
                    v-for="category in categoryOptions"
                    :key="category.type"
                    class="preference-type"
                    :class="{ 'is-selected': preferences.favoriteTypes.includes(category.type) }"
                    type="button"
                    :style="{ '--tone': category.color, '--tint': category.tint }"
                    :aria-pressed="preferences.favoriteTypes.includes(category.type)"
                    @click="toggleFavoriteType(category.type)"
                  >
                    <span class="preference-type__glyph">
                      <CategoryGlyph :glyph="category.glyph" :size="42" />
                    </span>
                    <span class="preference-type__copy">
                      <strong>{{ category.label }}</strong>
                      <small>{{ category.englishLabel }}</small>
                    </span>
                    <AppIcon
                      v-if="preferences.favoriteTypes.includes(category.type)"
                      name="check"
                      :size="15"
                    />
                  </button>
                </div>
              </section>

              <section class="account-card">
                <div class="account-card__head">
                  <h3>显示与体验</h3>
                  <p>更适合你的阅读节奏。</p>
                </div>
                <SettingSwitch
                  v-model="preferences.reduceMotion"
                  title="减少动效"
                  description="关闭滚动入场与大部分过渡动画，保存后立即生效。"
                />
              </section>

              <section v-if="auth.isAdmin" class="account-card">
                <div class="account-card__head">
                  <h3>个人日记</h3>
                  <p>仅当前管理员账号可见，其他账号看不到日记入口，也无法读取内容。</p>
                </div>
                <SettingSwitch
                  v-model="preferences.diaryImportEnabled"
                  title="允许导入日记"
                  description="开启并保存后，才能从顶部「日记」页导入 Markdown、TXT 或 JSON；关闭不会删除已有日记。"
                />
              </section>

              <section class="account-card">
                <div class="account-card__head">
                  <h3>通知偏好</h3>
                  <p>通知渠道尚在接入中，这里的选择会先保存在账号里。</p>
                </div>
                <SettingSwitch
                  v-model="preferences.weeklyDigest"
                  title="每周精选邮件"
                  description="每周收到一次编辑精选与频道更新摘要。"
                />
                <SettingSwitch
                  v-model="preferences.releaseAlerts"
                  title="新故事上线提醒"
                  description="偏好的频道有新故事上线时提醒我。"
                />
              </section>

              <p v-if="preferenceError" class="account-message account-message--error" role="alert">
                {{ preferenceError }}
              </p>
              <p v-if="preferenceMessage" class="account-message account-message--success" role="status">
                {{ preferenceMessage }}
              </p>

              <div class="account-actions">
                <button
                  class="btn btn--primary"
                  type="submit"
                  :disabled="!preferencesDirty || preferenceSaving"
                >
                  {{ preferenceSaving ? '正在保存…' : '保存设置' }}
                </button>
                <button
                  class="btn btn--ghost"
                  type="button"
                  :disabled="!preferencesDirty || preferenceSaving"
                  @click="syncPreferences"
                >
                  撤销修改
                </button>
              </div>
            </form>
          </template>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.account {
  padding-block: clamp(28px, 4vw, 52px) var(--section-gap);
}

.account__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 22px;
}

.account__head .eyebrow {
  color: var(--accent);
}

.account__head h1 {
  margin-top: 8px;
  font-size: clamp(28px, 3.6vw, 40px);
  font-weight: 650;
  letter-spacing: -0.015em;
  line-height: 1.18;
}

.account__lede {
  margin-top: 8px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.65;
}

.account-mode {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 5px;
  padding: 5px 8px;
  border: 1px solid var(--accent-tint);
  border-radius: var(--radius-sm);
  color: var(--accent);
  background: var(--accent-soft);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.02em;
  line-height: 1;
}

.account-mode--local {
  border-color: #f0dcb8;
  color: var(--warning);
  background: var(--warning-soft);
}

.account__badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.account-mode--admin {
  border-color: #c7d2fe;
  color: #3730a3;
  background: #eef2ff;
}

.account__layout {
  display: grid;
  grid-template-columns: 240px minmax(0, 1fr);
  align-items: start;
  gap: 22px;
}

.account-side {
  position: sticky;
  top: calc(var(--header-height) + 20px);
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}

.account-side__profile {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--line);
}

.account-side__identity {
  min-width: 0;
}

.account-side__identity h2 {
  overflow: hidden;
  font-size: 18px;
  font-weight: 650;
  letter-spacing: 0;
  line-height: 1.3;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.account-side__handle {
  margin-top: 2px;
  overflow: hidden;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.account-nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 12px 0;
  border-bottom: 1px solid var(--line);
}

.account-nav__link {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 9px;
  border-radius: var(--radius-sm);
  color: var(--paper-muted);
  font-size: 13px;
  font-weight: 500;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.account-nav__link:hover {
  color: var(--paper-bright);
  background: var(--surface-hover);
}

.account-nav__link.is-active {
  color: var(--accent);
  background: var(--accent-soft);
}

.account-nav__link--admin {
  color: #3730a3;
  background: #f5f7ff;
}

.account-nav__link--admin:hover {
  color: #312e81;
  background: #eef2ff;
}

.account-side__meta {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 12px 0;
  color: var(--paper-faint);
  font-size: 11px;
}

.account-side__meta p {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
}

.account-side__meta span {
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.02em;
}

.account-side__meta strong {
  color: var(--paper-soft);
  font-weight: 500;
}

.account-nav__logout {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 7px;
  padding: 9px;
  border-radius: var(--radius-sm);
  color: var(--paper-muted);
  font-size: 12px;
  text-align: left;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.account-nav__logout:hover {
  color: var(--danger);
  background: var(--danger-soft);
}

.account-panel {
  min-width: 0;
}

.panel-head {
  margin-bottom: 14px;
}

.panel-head h2 {
  font-size: clamp(20px, 2.2vw, 24px);
  font-weight: 650;
  letter-spacing: -0.01em;
  line-height: 1.3;
}

.panel-head p {
  margin-top: 5px;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.65;
}

.account-card {
  padding: 18px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}

.account-card + .account-card {
  margin-top: 14px;
}

.account-card h3 {
  font-size: 14px;
  font-weight: 650;
  letter-spacing: 0;
  line-height: 1.4;
}

.account-card > p {
  margin-top: 5px;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.65;
}

.account-card__head {
  margin-bottom: 12px;
}

.account-card__head p {
  margin-top: 4px;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.6;
}

.avatar-editor {
  display: flex;
  align-items: center;
  gap: 20px;
}

.avatar-editor__body {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 10px;
}

.avatar-editor__hint {
  margin-top: 4px;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.6;
}

.avatar-editor__body .avatar-editor__status {
  align-self: flex-start;
  margin-top: 0;
}

.avatar-editor__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.avatar-editor__actions .btn {
  height: 32px;
  min-height: 32px;
  padding: 0 10px;
  font-size: 12px;
}

.avatar-colors {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.avatar-color {
  width: 22px;
  height: 22px;
  border: 2px solid var(--surface);
  border-radius: 50%;
  outline: 1px solid var(--line-strong);
  background: var(--swatch);
  transition:
    transform var(--duration-fast) var(--ease-out),
    outline-color var(--duration-fast) var(--ease-soft);
}

.avatar-color:hover {
  transform: scale(1.08);
}

.avatar-color.is-selected {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.avatar-color:disabled {
  cursor: wait;
  opacity: 0.6;
  transform: none;
}

.account-form {
  margin-top: 0;
}

.account-form__card {
  margin-top: 14px;
}

.account-form__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}

.account-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-top: 12px;
}

.account-form__grid .account-field {
  margin-top: 0;
}

.account-field__label {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  color: var(--paper-soft);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
}

.account-field__hint {
  color: var(--paper-faint);
  font-size: 11px;
  font-weight: 400;
}

.account-field__input,
.account-field__textarea {
  width: 100%;
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-sm);
  outline: none;
  color: var(--paper);
  background: var(--surface);
  font-size: 13px;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.account-field__input {
  height: 38px;
  padding: 0 11px;
}

.account-field__textarea {
  min-height: 86px;
  padding: 9px 11px;
  line-height: 1.65;
  resize: vertical;
}

.account-field__input::placeholder,
.account-field__textarea::placeholder {
  color: var(--paper-faint);
}

.account-field__input:focus,
.account-field__textarea:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.account-field__input:disabled {
  color: var(--paper-muted);
  background: var(--surface-hover);
  cursor: not-allowed;
}

.account-form__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
}

.account-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
}

.account-panel .btn:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.account-message {
  margin-top: 12px;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  font-size: 12px;
  line-height: 1.55;
}

.account-message--error {
  border-color: var(--danger-tint);
  color: var(--danger);
  background: var(--danger-soft);
}

.account-message--success {
  border-color: var(--success-tint);
  color: var(--success);
  background: var(--success-soft);
}

.security-card-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.security-card-head p {
  margin-top: 4px;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.6;
}

.security-icon {
  display: grid;
  flex: 0 0 auto;
  width: 34px;
  height: 34px;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--accent);
  background: var(--accent-soft);
}

.security-facts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin: 14px 0;
  padding: 12px 0;
  border-top: 1px solid var(--line);
  border-bottom: 1px solid var(--line);
}

.security-facts dt {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.02em;
  line-height: 1.4;
}

.security-facts dd {
  margin: 4px 0 0;
  overflow-wrap: anywhere;
  color: var(--paper-soft);
  font-size: 12px;
  line-height: 1.5;
}

.security-form {
  margin-top: 14px;
}

.security-form .account-form__actions {
  margin-top: 14px;
}

.preference-types {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 8px;
}

.preference-type {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 11px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  color: var(--paper-soft);
  background: var(--surface);
  text-align: left;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    color var(--duration-fast) var(--ease-soft);
}

.preference-type:hover {
  border-color: var(--line-strong);
  background: var(--surface-hover);
}

.preference-type.is-selected {
  border-color: var(--tone);
  color: var(--paper-bright);
  background: var(--tint);
}

.preference-type__glyph {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  color: var(--tone);
}

.preference-type__copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 1px;
}

.preference-type__copy strong {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
}

.preference-type__copy small {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 8px;
  letter-spacing: 0.03em;
  line-height: 1.3;
}

.preference-type > :deep(svg) {
  flex: 0 0 auto;
  margin-left: auto;
  color: var(--tone);
}

@media (max-width: 900px) {
  .account__layout {
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
  }

  .account-side {
    position: static;
  }

  .account-side__profile {
    flex-direction: row;
    align-items: center;
    gap: 12px;
  }

  .account-nav {
    flex-direction: row;
    gap: 4px;
    padding: 10px 0 0;
    overflow-x: auto;
    border-bottom: 0;
    scrollbar-width: none;
  }

  .account-nav::-webkit-scrollbar {
    display: none;
  }

  .account-nav__link {
    flex: 0 0 auto;
  }

  .account-side__meta {
    display: none;
  }

  .account-nav__logout {
    margin-top: 8px;
  }
}

@media (max-width: 640px) {
  .account__head {
    align-items: flex-start;
    flex-direction: column;
    gap: 10px;
  }

  .account__head h1 {
    font-size: 30px;
  }

  .account-card {
    padding: 14px;
  }

  .account-form__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .avatar-editor {
    align-items: flex-start;
    flex-wrap: wrap;
    gap: 14px;
  }

  .security-facts {
    grid-template-columns: minmax(0, 1fr);
    gap: 10px;
  }

  .preference-types {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .account-nav__logout {
    width: auto;
    margin-top: 0;
  }
}
</style>
