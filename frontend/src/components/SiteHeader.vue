<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { CATEGORIES, CHANNEL_ORDER } from '@/config/catalog'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import type { WorkType } from '@/types/content'
import AppIcon from './AppIcon.vue'
import BrandMark from './BrandMark.vue'
import UserAvatar from './UserAvatar.vue'

const route = useRoute()
const appStore = useAppStore()
const auth = useAuthStore()

const scrolled = ref(false)
const menuOpen = ref(false)

const categories = CHANNEL_ORDER.map((type) => CATEGORIES[type])

const loginLink = computed(() =>
  route.name === 'login' || route.name === 'register'
    ? { name: 'login' }
    : { name: 'login', query: { redirect: route.fullPath } },
)

function onScroll(): void {
  scrolled.value = window.scrollY > 20
}

function closeMenu(): void {
  menuOpen.value = false
}

function toggleMenu(): void {
  menuOpen.value = !menuOpen.value
}

function queryValue(value: unknown): string {
  if (Array.isArray(value)) {
    return String(value[0] ?? '')
  }
  return value == null ? '' : String(value)
}

function isCategoryActive(type: WorkType): boolean {
  return route.path === '/browse' && queryValue(route.query.type) === type
}

function isReadingActive(): boolean {
  return (
    route.path === '/books' ||
    route.path.startsWith('/books/') ||
    route.path.startsWith('/read/')
  )
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && menuOpen.value) {
    closeMenu()
  }
}

watch(menuOpen, (open) => {
  document.documentElement.classList.toggle('menu-open', open)
})

watch(
  () => route.fullPath,
  () => closeMenu(),
)

onMounted(() => {
  onScroll()
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
  window.removeEventListener('keydown', onKeydown)
  document.documentElement.classList.remove('menu-open')
})
</script>

<template>
  <header
    class="site-header"
    :class="{ 'is-scrolled': scrolled, 'is-open': menuOpen }"
  >
    <div class="site-header__inner container">
      <div class="brand-cluster">
        <RouterLink class="brand" to="/" aria-label="月海 Lunar Sea 首页" @click="closeMenu">
          <BrandMark :size="38" />
          <span class="brand__copy">
            <span class="brand__name">月海</span>
            <span class="brand__latin">LUNAR SEA</span>
          </span>
        </RouterLink>
        <RouterLink
          v-if="auth.isAdmin"
          class="brand-diary"
          :class="{ 'is-active': route.path === '/diary' }"
          to="/diary"
          aria-label="私人日记，仅自己可见"
          :aria-current="route.path === '/diary' ? 'page' : undefined"
          @click="closeMenu"
        >
          <AppIcon name="lock" :size="12" />
          日记
        </RouterLink>
      </div>

      <nav class="nav" aria-label="主导航">
        <RouterLink
          class="nav__link"
          :class="{ 'is-active': route.path === '/' }"
          to="/"
          :aria-current="route.path === '/' ? 'page' : undefined"
        >
          首页
        </RouterLink>
        <RouterLink
          v-for="category in categories"
          :key="category.type"
          class="nav__link"
          :class="{ 'is-active': isCategoryActive(category.type) }"
          :to="{ path: '/browse', query: { type: category.type } }"
          :aria-current="isCategoryActive(category.type) ? 'page' : undefined"
        >
          {{ category.label }}
        </RouterLink>
        <RouterLink
          class="nav__link nav__link--books"
          :class="{ 'is-active': isReadingActive() }"
          to="/books"
          :aria-current="isReadingActive() ? 'page' : undefined"
        >
          阅海
        </RouterLink>
        <RouterLink
          class="nav__link nav__link--gallery"
          :class="{ 'is-active': route.path === '/gallery' }"
          to="/gallery"
          :aria-current="route.path === '/gallery' ? 'page' : undefined"
        >
          <AppIcon name="image" :size="14" />
          图库
        </RouterLink>
      </nav>

      <div class="header-actions">
        <span
          v-if="appStore.demoMode"
          class="demo-pill"
          title="后端 API 未连接，当前展示内置示例内容"
        >
          <span class="demo-pill__dot" aria-hidden="true"></span>
          <span class="demo-pill__text">演示数据</span>
        </span>

        <RouterLink
          v-if="auth.isAuthenticated && auth.user"
          class="account-entry"
          to="/account"
          aria-label="账号主页"
          title="账号主页"
        >
          <UserAvatar :user="auth.user" :size="30" />
          <span class="account-entry__name">{{ auth.user.displayName }}</span>
        </RouterLink>
        <RouterLink v-else class="header-login" :to="loginLink" aria-label="登录或注册">
          <AppIcon name="user" :size="16" />
          <span class="header-login__label">登录</span>
        </RouterLink>

        <RouterLink class="header-icon" to="/search?focus=search" aria-label="搜索故事" title="搜索故事">
          <AppIcon name="search" :size="18" />
        </RouterLink>

        <RouterLink class="header-cta" :to="{ path: '/browse', query: { sort: 'rating' } }">
          <span class="header-cta__dot" aria-hidden="true"></span>
          今晚看什么
        </RouterLink>

        <button
          class="menu-toggle"
          type="button"
          :aria-expanded="menuOpen"
          aria-controls="mobile-navigation"
          :aria-label="menuOpen ? '关闭导航菜单' : '打开导航菜单'"
          @click="toggleMenu"
        >
          <AppIcon :name="menuOpen ? 'close' : 'menu'" :size="22" />
        </button>
      </div>
    </div>

  </header>

  <Teleport to="body">
    <Transition name="menu">
      <div v-if="menuOpen" id="mobile-navigation" class="mobile-nav">
        <div class="mobile-nav__panel container">
          <p class="mobile-nav__label">菜单 <span>—</span> MENU</p>

          <nav class="mobile-nav__links" aria-label="移动端导航">
            <RouterLink
              class="mobile-nav__link"
              :class="{ 'is-active': route.path === '/' }"
              to="/"
              @click="closeMenu"
            >
              <span class="mobile-nav__index">00</span>
              <span class="mobile-nav__name">首页</span>
              <span class="mobile-nav__en">Home</span>
            </RouterLink>

            <RouterLink
              v-for="(category, index) in categories"
              :key="category.type"
              class="mobile-nav__link"
              :class="{ 'is-active': isCategoryActive(category.type) }"
              :to="{ path: '/browse', query: { type: category.type } }"
              :style="{ '--mobile-tone': category.color }"
              @click="closeMenu"
            >
              <span class="mobile-nav__index">{{ String(index + 1).padStart(2, '0') }}</span>
              <span class="mobile-nav__name">{{ category.label }}</span>
              <span class="mobile-nav__en">{{ category.englishLabel }}</span>
            </RouterLink>

            <RouterLink
              class="mobile-nav__link"
              :class="{ 'is-active': isReadingActive() }"
              to="/books"
              :style="{ '--mobile-tone': '#a85c3e' }"
              @click="closeMenu"
            >
              <span class="mobile-nav__index">{{ String(categories.length + 1).padStart(2, '0') }}</span>
              <span class="mobile-nav__name">阅海</span>
              <span class="mobile-nav__en">Reading</span>
            </RouterLink>

            <RouterLink
              class="mobile-nav__link"
              :class="{ 'is-active': route.path === '/gallery' }"
              to="/gallery"
              :style="{ '--mobile-tone': 'var(--accent)' }"
              @click="closeMenu"
            >
              <span class="mobile-nav__index">{{ String(categories.length + 2).padStart(2, '0') }}</span>
              <span class="mobile-nav__name">图库</span>
              <span class="mobile-nav__en">Gallery</span>
            </RouterLink>

            <RouterLink
              v-if="auth.isAdmin"
              class="mobile-nav__link"
              :class="{ 'is-active': route.path === '/diary' }"
              to="/diary"
              :style="{ '--mobile-tone': 'var(--accent)' }"
              @click="closeMenu"
            >
              <span class="mobile-nav__index">{{ String(categories.length + 3).padStart(2, '0') }}</span>
              <span class="mobile-nav__name">日记</span>
              <span class="mobile-nav__en">Private diary</span>
            </RouterLink>

          </nav>

          <div class="mobile-nav__account">
            <RouterLink
              v-if="auth.isAuthenticated && auth.user"
              class="mobile-nav__user"
              to="/account"
              @click="closeMenu"
            >
              <UserAvatar :user="auth.user" :size="40" />
              <span class="mobile-nav__user-copy">
                <strong>{{ auth.user.displayName }}</strong>
                <small>@{{ auth.user.username }} · 账号主页</small>
              </span>
              <AppIcon name="arrow-right" :size="16" />
            </RouterLink>
            <RouterLink v-else class="mobile-nav__login" :to="loginLink" @click="closeMenu">
              <AppIcon name="user" :size="17" />
              登录 / 注册
            </RouterLink>
          </div>

          <div class="mobile-nav__footer">
            <RouterLink class="btn btn--primary" :to="{ path: '/browse', query: { sort: 'rating' } }" @click="closeMenu">
              今晚看什么
              <AppIcon name="arrow-right" :size="16" />
            </RouterLink>
            <RouterLink class="mobile-nav__search" to="/search?focus=search" @click="closeMenu">
              <AppIcon name="search" :size="17" />
              搜索片名、作者或导演
            </RouterLink>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.site-header {
  position: fixed;
  z-index: 100;
  top: 0;
  right: 0;
  left: 0;
  height: var(--header-height);
  border-bottom: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: blur(14px) saturate(120%);
  transition:
    background-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.site-header.is-scrolled,
.site-header.is-open {
  border-bottom-color: var(--line-strong);
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.05);
}

.site-header.is-open {
  background: var(--surface);
}

.site-header__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  height: 100%;
}

.brand {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 9px;
  border-radius: var(--radius-sm);
  --brand-cutout: var(--surface);
}

.brand-cluster {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 12px;
}

.brand-diary {
  display: inline-flex;
  height: 28px;
  align-items: center;
  gap: 5px;
  padding: 0 9px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-muted);
  background: var(--surface);
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.brand-diary:hover {
  border-color: var(--line-strong);
  color: var(--accent);
  background: var(--surface-hover);
}

.brand-diary.is-active {
  border-color: var(--accent);
  color: var(--accent);
  background: var(--accent-soft);
}

.brand :deep(svg) {
  transition: opacity var(--duration-fast) var(--ease-soft);
}

.brand:hover :deep(svg) {
  opacity: 0.8;
}

.brand__copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1;
}

.brand__name {
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: 20px;
  font-weight: 650;
  letter-spacing: 0.08em;
}

.brand__latin {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 8px;
  font-style: normal;
  letter-spacing: 0.16em;
}

.nav {
  display: flex;
  align-items: center;
  gap: clamp(14px, 1.8vw, 28px);
}

.nav__link {
  position: relative;
  padding: 10px 0;
  color: var(--paper-muted);
  font-size: 13px;
  letter-spacing: 0;
  line-height: 1;
  transition: color var(--duration-fast) var(--ease-soft);
}

.nav__link::after {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 2px;
  background: var(--accent);
  content: '';
  transform: scaleX(0);
  transform-origin: left center;
  transition: transform var(--duration-fast) var(--ease-out);
}

.nav__link:hover {
  color: var(--paper-bright);
}

.nav__link.is-active {
  color: var(--accent);
}

.nav__link:hover::after,
.nav__link.is-active::after {
  transform: scaleX(1);
}

.nav__link--gallery {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.nav__link--gallery::before {
  display: inline-block;
  width: 1px;
  height: 13px;
  margin-right: 5px;
  background: var(--line-strong);
  content: '';
}

.nav__link--gallery :deep(svg) {
  flex: 0 0 auto;
  opacity: 0.76;
}

.nav__link--gallery.is-active :deep(svg) {
  opacity: 1;
}

.header-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
}

.demo-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border: 1px solid #f0dcb8;
  border-radius: var(--radius-sm);
  color: var(--warning);
  background: var(--warning-soft);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0;
  line-height: 1;
  white-space: nowrap;
}

.demo-pill__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.account-entry {
  display: inline-flex;
  max-width: 180px;
  height: 34px;
  align-items: center;
  gap: 7px;
  padding: 2px 9px 2px 2px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 12px;
  font-weight: 600;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.account-entry:hover {
  border-color: var(--line-strong);
  color: var(--paper-bright);
  background: var(--surface-hover);
}

.account-entry__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.header-login {
  display: inline-flex;
  height: 34px;
  align-items: center;
  gap: 5px;
  padding: 0 9px;
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-sm);
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 12px;
  font-weight: 600;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.header-login:hover {
  border-color: var(--accent);
  color: var(--accent);
  background: var(--accent-soft);
}

.header-icon {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-muted);
  background: var(--surface);
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.header-icon:hover {
  border-color: var(--line-strong);
  color: var(--accent);
  background: var(--surface-hover);
}

.header-cta {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 34px;
  min-height: 34px;
  padding: 0 12px;
  border: 1px solid var(--accent);
  border-radius: var(--radius-sm);
  color: #ffffff;
  background: var(--accent);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0;
  line-height: 1;
  white-space: nowrap;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.header-cta:hover {
  border-color: var(--accent-deep);
  background: var(--accent-deep);
}

.header-cta__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.menu-toggle {
  display: none;
  width: 36px;
  height: 36px;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper);
  background: var(--surface);
  transition: border-color var(--duration-fast) var(--ease-soft), background-color var(--duration-fast) var(--ease-soft);
}

.menu-toggle:hover {
  border-color: var(--line-strong);
  background: var(--surface-hover);
}

/* ---------- mobile navigation ---------- */

.mobile-nav {
  position: fixed;
  z-index: 90;
  inset: 0;
  padding-top: var(--header-height);
  overflow-y: auto;
  background: var(--ink-950);
}

.mobile-nav__panel {
  display: flex;
  flex-direction: column;
  min-height: calc(100vh - var(--header-height));
  padding-top: 28px;
  padding-bottom: 36px;
}

.mobile-nav__label {
  margin-bottom: 14px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 11px;
  font-style: normal;
  letter-spacing: 0.06em;
  text-transform: uppercase;
}

.mobile-nav__label span {
  margin-inline: 6px;
  opacity: 0.5;
}

.mobile-nav__links {
  border-top: 1px solid var(--line);
}

.mobile-nav__link {
  display: grid;
  grid-template-columns: 44px 1fr auto;
  align-items: baseline;
  gap: 10px;
  padding: 15px 0 14px;
  border-bottom: 1px solid var(--line);
  transition: color var(--duration-fast) var(--ease-soft), padding-left var(--duration-mid) var(--ease-out);
}

.mobile-nav__link:hover,
.mobile-nav__link.is-active {
  padding-left: 8px;
  color: var(--mobile-tone, var(--accent));
}

.mobile-nav__index {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 11px;
  font-style: normal;
}

.mobile-nav__name {
  font-family: var(--font-display);
  font-size: clamp(24px, 6vw, 34px);
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1.2;
}

.mobile-nav__en {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  font-style: normal;
  letter-spacing: 0.06em;
  text-transform: uppercase;
}

.mobile-nav__link.is-active .mobile-nav__en {
  color: inherit;
}

.mobile-nav__account {
  margin-top: 18px;
}

.mobile-nav__user {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.mobile-nav__user:hover {
  border-color: var(--line-strong);
  background: var(--surface-hover);
}

.mobile-nav__user-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 2px;
}

.mobile-nav__user-copy strong {
  overflow: hidden;
  color: var(--paper-bright);
  font-size: 14px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mobile-nav__user-copy small {
  overflow: hidden;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mobile-nav__user > :deep(svg) {
  flex: 0 0 auto;
  color: var(--paper-faint);
}

.mobile-nav__login {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 12px 0;
  color: var(--paper-soft);
  font-size: 13px;
  font-weight: 600;
  transition: color var(--duration-fast) var(--ease-soft);
}

.mobile-nav__login:hover {
  color: var(--accent);
}

.mobile-nav__footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 20px 28px;
  margin-top: 28px;
}

.mobile-nav__search {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--paper-soft);
  font-size: 13px;
  letter-spacing: 0;
}

.mobile-nav__search:hover {
  color: var(--accent);
}

.menu-enter-active,
.menu-leave-active {
  transition: opacity var(--duration-mid) var(--ease-soft);
}

.menu-enter-active .mobile-nav__panel,
.menu-leave-active .mobile-nav__panel {
  transition:
    opacity var(--duration-mid) var(--ease-out),
    transform var(--duration-mid) var(--ease-out);
}

.menu-enter-from,
.menu-leave-to {
  opacity: 0;
}

.menu-enter-from .mobile-nav__panel,
.menu-leave-to .mobile-nav__panel {
  opacity: 0;
  transform: translateY(-16px);
}

@media (max-width: 1100px) {
  .nav {
    display: none;
  }

  .menu-toggle {
    display: grid;
  }
}

@media (max-width: 720px) {
  .site-header__inner {
    gap: 12px;
  }

  .brand {
    gap: 8px;
  }

  .brand-cluster {
    gap: 8px;
  }

  .brand-diary {
    height: 27px;
    gap: 4px;
    padding: 0 8px;
    font-size: 11px;
  }

  .brand :deep(svg) {
    width: 32px;
    height: 32px;
  }

  .brand__name {
    font-size: 21px;
  }

  .brand__latin {
    font-size: 8px;
  }

  .header-cta,
  .header-icon {
    display: none;
  }

  .account-entry__name {
    display: none;
  }

  .account-entry {
    padding: 2px;
  }

  .demo-pill {
    padding: 5px 8px;
  }

  .mobile-nav__link {
    grid-template-columns: 34px 1fr auto;
  }
}

@media (max-width: 380px) {
  .header-login {
    width: 34px;
    justify-content: center;
    padding: 0;
  }

  .header-login__label {
    display: none;
  }
}
</style>
