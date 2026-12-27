<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import { DEMO_ACCOUNT } from '@/config/account'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import { safeRedirectPath } from '@/utils/sanitize'

const route = useRoute()
const router = useRouter()
const app = useAppStore()
const auth = useAuthStore()

const isRegister = computed(() => route.name === 'register')
const showDemoAccount = computed(() => import.meta.env.DEV || app.demoMode)

const form = reactive({
  identifier: '',
  email: '',
  username: '',
  displayName: '',
  password: '',
  confirmPassword: '',
  rememberMe: true,
})

const showPassword = ref(false)
const showConfirm = ref(false)
const submitting = ref(false)
const demoLoading = ref(false)
const error = ref('')

const redirectTarget = computed(() => safeRedirectPath(route.query.redirect, '/account'))

const switchQuery = computed(() =>
  redirectTarget.value !== '/account' ? { redirect: redirectTarget.value } : {},
)

watch(form, () => {
  if (error.value) {
    error.value = ''
  }
})

function validate(): string {
  if (!isRegister.value) {
    if (!form.identifier.trim()) {
      return '请输入邮箱或用户名'
    }
    if (!form.password) {
      return '请输入密码'
    }
    return ''
  }
  const displayName = form.displayName.trim()
  if (displayName.length < 2 || displayName.length > 30) {
    return '昵称长度需在 2–30 个字符之间'
  }
  if (!/^[A-Za-z0-9_]{3,24}$/.test(form.username.trim())) {
    return '用户名需为 3–24 位字母、数字或下划线'
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email.trim())) {
    return '邮箱格式不正确'
  }
  if (form.password.length < 8 || form.password.length > 72) {
    return '密码长度需在 8–72 位之间'
  }
  if (form.password !== form.confirmPassword) {
    return '两次输入的密码不一致'
  }
  return ''
}

async function submit(): Promise<void> {
  error.value = validate()
  if (error.value) {
    return
  }
  submitting.value = true
  try {
    if (isRegister.value) {
      await auth.register({
        email: form.email.trim(),
        username: form.username.trim(),
        displayName: form.displayName.trim(),
        password: form.password,
      })
    } else {
      await auth.login({
        identifier: form.identifier.trim(),
        password: form.password,
        rememberMe: form.rememberMe,
      })
    }
    await router.replace(redirectTarget.value)
  } catch (submitError) {
    error.value = submitError instanceof Error ? submitError.message : '操作失败，请稍后再试'
  } finally {
    submitting.value = false
  }
}

async function enterDemo(): Promise<void> {
  error.value = ''
  demoLoading.value = true
  try {
    await auth.loginDemo(true)
    await router.replace('/account')
  } catch (demoError) {
    error.value = demoError instanceof Error ? demoError.message : '演示账号登录失败'
  } finally {
    demoLoading.value = false
  }
}
</script>

<template>
  <section class="auth">
    <div class="auth__shell">
      <aside class="auth__story">
        <div class="auth__story-copy">
          <p class="auth__eyebrow eyebrow">Lunar Sea Account</p>
          <h1>
            一片属于你的<br />
            <span>月海。</span>
          </h1>
          <p class="auth__story-text">
            登录后管理头像、个人资料和浏览偏好，让每一次靠岸都更合你的口味。
          </p>
        </div>

        <ul class="auth__features">
          <li>
            <AppIcon name="check" :size="14" />
            自定义头像、昵称与个人简介
          </li>
          <li>
            <AppIcon name="check" :size="14" />
            保存频道偏好与内容设置
          </li>
          <li>
            <AppIcon name="check" :size="14" />
            管理密码与当前登录状态
          </li>
        </ul>

        <div class="auth__posters" aria-hidden="true">
          <div class="auth__poster auth__poster--back">
            <img src="/posters/far-side-of-the-moon.svg" alt="" />
          </div>
          <div class="auth__poster auth__poster--mid">
            <img src="/posters/letters-from-the-tide.svg" alt="" />
          </div>
          <div class="auth__poster auth__poster--front">
            <img src="/posters/train-of-starlight.svg" alt="" />
          </div>
        </div>
      </aside>

      <div class="auth__panel">
        <nav class="auth__tabs" aria-label="账号入口">
          <RouterLink
            class="auth__tab"
            :class="{ 'is-active': !isRegister }"
            :to="{ name: 'login', query: switchQuery }"
          >
            登录
          </RouterLink>
          <RouterLink
            class="auth__tab"
            :class="{ 'is-active': isRegister }"
            :to="{ name: 'register', query: switchQuery }"
          >
            注册
          </RouterLink>
        </nav>

        <div class="auth__heading">
          <h2>{{ isRegister ? '创建你的月海账号' : '欢迎回来' }}</h2>
          <p>
            {{
              isRegister
                ? '填写基本信息，开始管理你的资料与偏好。'
                : '使用邮箱或用户名登录，继续你的故事。'
            }}
          </p>
        </div>

        <form class="auth__form" novalidate @submit.prevent="submit">
          <template v-if="isRegister">
            <label class="field">
              <span class="field__label">
                <AppIcon name="user" :size="14" />
                昵称
              </span>
              <input
                v-model.trim="form.displayName"
                class="field__input"
                type="text"
                name="displayName"
                maxlength="30"
                autocomplete="nickname"
                placeholder="在月海里的名字"
              />
            </label>

            <label class="field">
              <span class="field__label">
                <AppIcon name="user" :size="14" />
                用户名
              </span>
              <input
                v-model.trim="form.username"
                class="field__input"
                type="text"
                name="username"
                maxlength="24"
                autocomplete="username"
                placeholder="3–24 位字母、数字或下划线"
              />
            </label>

            <label class="field">
              <span class="field__label">
                <AppIcon name="mail" :size="14" />
                邮箱
              </span>
              <input
                v-model.trim="form.email"
                class="field__input"
                type="email"
                name="email"
                maxlength="254"
                autocomplete="email"
                placeholder="you@example.com"
              />
            </label>

            <label class="field">
              <span class="field__label">
                <AppIcon name="lock" :size="14" />
                密码
              </span>
              <span class="field__control">
                <input
                  v-model="form.password"
                  class="field__input field__input--password"
                  :type="showPassword ? 'text' : 'password'"
                  name="password"
                  maxlength="72"
                  autocomplete="new-password"
                  placeholder="至少 8 位字符"
                />
                <button
                  class="field__toggle"
                  type="button"
                  :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                  @click="showPassword = !showPassword"
                >
                  <AppIcon :name="showPassword ? 'eye-off' : 'eye'" :size="16" />
                </button>
              </span>
            </label>

            <label class="field">
              <span class="field__label">
                <AppIcon name="lock" :size="14" />
                确认密码
              </span>
              <span class="field__control">
                <input
                  v-model="form.confirmPassword"
                  class="field__input field__input--password"
                  :type="showConfirm ? 'text' : 'password'"
                  name="confirmPassword"
                  maxlength="72"
                  autocomplete="new-password"
                  placeholder="再输入一次密码"
                />
                <button
                  class="field__toggle"
                  type="button"
                  :aria-label="showConfirm ? '隐藏密码' : '显示密码'"
                  @click="showConfirm = !showConfirm"
                >
                  <AppIcon :name="showConfirm ? 'eye-off' : 'eye'" :size="16" />
                </button>
              </span>
            </label>
          </template>

          <template v-else>
            <label class="field">
              <span class="field__label">
                <AppIcon name="user" :size="14" />
                邮箱或用户名
              </span>
              <input
                v-model.trim="form.identifier"
                class="field__input"
                type="text"
                name="identifier"
                maxlength="254"
                autocomplete="username"
                placeholder="输入邮箱或用户名"
              />
            </label>

            <label class="field">
              <span class="field__label">
                <AppIcon name="lock" :size="14" />
                密码
              </span>
              <span class="field__control">
                <input
                  v-model="form.password"
                  class="field__input field__input--password"
                  :type="showPassword ? 'text' : 'password'"
                  name="password"
                  maxlength="72"
                  autocomplete="current-password"
                  placeholder="输入密码"
                />
                <button
                  class="field__toggle"
                  type="button"
                  :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                  @click="showPassword = !showPassword"
                >
                  <AppIcon :name="showPassword ? 'eye-off' : 'eye'" :size="16" />
                </button>
              </span>
            </label>

            <div class="auth__options">
              <label class="auth__checkbox">
                <input v-model="form.rememberMe" type="checkbox" name="rememberMe" />
                记住我
              </label>
              <span class="auth__hint">30 天内保持登录</span>
            </div>
          </template>

          <p v-if="error" class="auth__error" role="alert" aria-live="polite">{{ error }}</p>

          <button class="btn btn--primary auth__submit" type="submit" :disabled="submitting">
            <span>{{ submitting ? (isRegister ? '正在创建账号…' : '正在登录…') : isRegister ? '创建账号并登录' : '登录' }}</span>
            <AppIcon v-if="!submitting" name="arrow-right" :size="16" />
          </button>
        </form>

        <div v-if="!isRegister && showDemoAccount" class="auth__demo">
          <div class="auth__demo-head">
            <span class="auth__demo-label">本地演示账号</span>
            <button
              class="auth__demo-button"
              type="button"
              :disabled="demoLoading"
              @click="enterDemo"
            >
              {{ demoLoading ? '正在进入…' : '用演示账号进入' }}
            </button>
          </div>
          <p>
            离线演示使用本地账号 <code>{{ DEMO_ACCOUNT.email }}</code>（默认密码
            <code>{{ DEMO_ACCOUNT.password }}</code>），数据仅保存在当前浏览器；点击
            「用演示账号进入」可直接体验。
          </p>
        </div>
        <p v-else-if="isRegister && showDemoAccount" class="auth__local-note">
          若后端未连接，账号会保存在当前浏览器的本地演示存储中。
        </p>

        <p class="auth__switch">
          {{ isRegister ? '已经有账号了？' : '还没有账号？' }}
          <RouterLink
            :to="{ name: isRegister ? 'login' : 'register', query: switchQuery }"
          >
            {{ isRegister ? '去登录' : '立即注册' }}
          </RouterLink>
        </p>
      </div>
    </div>
  </section>
</template>

<style scoped>
.auth {
  display: flex;
  min-height: calc(100vh - var(--header-height));
  align-items: center;
  padding-block: clamp(32px, 5vw, 64px);
}

.auth__shell {
  display: grid;
  width: min(100% - (var(--gutter) * 2), 1080px);
  margin-inline: auto;
  grid-template-columns: minmax(0, 0.95fr) minmax(380px, 1.05fr);
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
  box-shadow: var(--shadow-md);
}

.auth__story {
  display: flex;
  min-height: 580px;
  flex-direction: column;
  justify-content: space-between;
  gap: 28px;
  padding: clamp(28px, 4vw, 48px);
  background: var(--accent-soft);
}

.auth__eyebrow {
  color: var(--accent);
}

.auth__story h1 {
  margin-top: 18px;
  font-size: clamp(32px, 3.8vw, 50px);
  font-weight: 650;
  letter-spacing: -0.02em;
  line-height: 1.18;
}

.auth__story h1 span {
  color: var(--accent);
}

.auth__story-text {
  max-width: 340px;
  margin-top: 16px;
  color: var(--paper-soft);
  font-size: 14px;
  line-height: 1.8;
}

.auth__features {
  display: flex;
  flex-direction: column;
  gap: 9px;
  color: var(--paper-soft);
  font-size: 12px;
}

.auth__features li {
  display: flex;
  align-items: center;
  gap: 8px;
}

.auth__features :deep(svg) {
  color: var(--accent);
}

.auth__posters {
  position: relative;
  height: clamp(170px, 24vw, 230px);
  margin-top: auto;
}

.auth__poster {
  position: absolute;
  bottom: 0;
  width: clamp(108px, 12.5vw, 144px);
  overflow: hidden;
  border: 1px solid rgba(15, 20, 30, 0.1);
  border-radius: var(--radius-sm);
  background: var(--surface);
  box-shadow: 0 14px 30px rgba(16, 24, 40, 0.16);
}

.auth__poster img {
  width: 100%;
  aspect-ratio: 2 / 3;
  object-fit: cover;
}

.auth__poster--back {
  left: 0;
  z-index: 1;
  transform: translateY(-8px);
}

.auth__poster--mid {
  left: 26%;
  z-index: 3;
  transform: translateY(-33px);
}

.auth__poster--front {
  right: 0;
  z-index: 2;
  transform: translateY(-14px);
}

.auth__panel {
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: clamp(28px, 4vw, 48px);
}

.auth__tabs {
  display: flex;
  gap: 22px;
  margin-bottom: 20px;
  border-bottom: 1px solid var(--line);
}

.auth__tab {
  position: relative;
  padding: 0 0 11px;
  color: var(--paper-muted);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.2;
  transition: color var(--duration-fast) var(--ease-soft);
}

.auth__tab:hover {
  color: var(--paper-bright);
}

.auth__tab.is-active {
  color: var(--paper-bright);
}

.auth__tab.is-active::after {
  position: absolute;
  right: 0;
  bottom: -1px;
  left: 0;
  height: 2px;
  background: var(--accent);
  content: '';
}

.auth__heading h2 {
  font-size: clamp(22px, 2.4vw, 28px);
  font-weight: 650;
  letter-spacing: -0.01em;
  line-height: 1.25;
}

.auth__heading p {
  margin-top: 7px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.6;
}

.auth__form {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-top: 22px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--paper-soft);
  font-size: 12px;
  font-weight: 600;
}

.field__label :deep(svg) {
  color: var(--paper-faint);
}

.field__control {
  position: relative;
  display: flex;
  align-items: center;
}

.field__input {
  width: 100%;
  height: 42px;
  padding: 0 12px;
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-sm);
  outline: none;
  color: var(--paper);
  background: var(--surface);
  font-size: 14px;
  line-height: 1;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.field__input::placeholder {
  color: var(--paper-faint);
}

.field__input:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.field__input--password {
  padding-right: 42px;
}

.field__toggle {
  position: absolute;
  right: 5px;
  display: grid;
  width: 32px;
  height: 32px;
  place-items: center;
  border-radius: 4px;
  color: var(--paper-muted);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.field__toggle:hover {
  color: var(--accent);
  background: var(--surface-hover);
}

.auth__options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: -2px;
}

.auth__checkbox {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--paper-soft);
  font-size: 12px;
  cursor: pointer;
}

.auth__checkbox input {
  width: 15px;
  height: 15px;
  margin: 0;
  accent-color: var(--accent);
}

.auth__hint {
  color: var(--paper-faint);
  font-size: 11px;
}

.auth__error {
  padding: 9px 11px;
  border: 1px solid var(--danger-tint);
  border-radius: var(--radius-sm);
  color: var(--danger);
  background: var(--danger-soft);
  font-size: 12px;
  line-height: 1.55;
}

.auth__submit {
  width: 100%;
  height: 42px;
  margin-top: 2px;
  font-size: 14px;
}

.auth__submit:disabled,
.auth__demo-button:disabled {
  cursor: wait;
  opacity: 0.62;
}

.auth__demo {
  margin-top: 18px;
  padding: 11px 13px;
  border: 1px dashed var(--line-strong);
  border-radius: var(--radius-md);
  background: #fbfcfe;
}

.auth__demo-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.auth__demo-label {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.03em;
  text-transform: uppercase;
}

.auth__demo-button {
  color: var(--accent);
  font-size: 12px;
  font-weight: 600;
}

.auth__demo-button:hover {
  color: var(--accent-deep);
}

.auth__demo p {
  margin-top: 6px;
  color: var(--paper-muted);
  font-size: 11px;
  line-height: 1.6;
}

.auth__demo code {
  padding: 1px 4px;
  border-radius: 3px;
  color: var(--paper-soft);
  background: var(--surface-hover);
  font-family: var(--font-mono);
  font-size: 10px;
}

.auth__local-note {
  margin-top: 16px;
  color: var(--paper-faint);
  font-size: 11px;
  line-height: 1.6;
}

.auth__switch {
  margin-top: 18px;
  color: var(--paper-muted);
  font-size: 12px;
}

.auth__switch a {
  color: var(--accent);
  font-weight: 600;
}

.auth__switch a:hover {
  color: var(--accent-deep);
}

@media (max-width: 960px) {
  .auth {
    align-items: flex-start;
    padding-block: 22px 48px;
  }

  .auth__shell {
    grid-template-columns: minmax(0, 1fr);
  }

  .auth__story {
    min-height: 0;
    gap: 0;
    padding: 24px 24px 20px;
  }

  .auth__story h1 {
    margin-top: 10px;
    font-size: 28px;
  }

  .auth__story-text {
    margin-top: 8px;
    font-size: 13px;
  }

  .auth__features,
  .auth__posters {
    display: none;
  }

  .auth__panel {
    padding: 24px;
  }
}

@media (max-width: 520px) {
  .auth__shell {
    width: calc(100% - 24px);
    border-radius: 10px;
  }

  .auth__story {
    padding: 20px 18px 16px;
  }

  .auth__story h1 {
    font-size: 25px;
  }

  .auth__panel {
    padding: 20px 16px 22px;
  }

  .auth__options {
    align-items: flex-start;
    flex-direction: column;
    gap: 6px;
  }
}
</style>
