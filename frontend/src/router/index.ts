import { createRouter, createWebHistory } from 'vue-router'

import { useAuthStore } from '@/stores/auth'
import { safeRedirectPath } from '@/utils/sanitize'

const APP_NAME = '月海 Lunar Sea'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/views/HomeView.vue'),
      meta: { title: '在故事的潮汐里，打捞另一种人生' },
    },
    {
      path: '/search',
      name: 'search',
      component: () => import('@/views/BrowseView.vue'),
      meta: { title: '搜索' },
    },
    {
      path: '/browse',
      name: 'browse',
      component: () => import('@/views/BrowseView.vue'),
      meta: { title: '频道' },
    },
    {
      path: '/gallery',
      name: 'gallery',
      component: () => import('@/views/GalleryView.vue'),
      meta: { title: '图片库' },
    },
    {
      path: '/works/:slug',
      name: 'work-detail',
      component: () => import('@/views/DetailView.vue'),
      meta: { title: '作品详情' },
    },
    {
      path: '/books',
      name: 'books',
      component: () => import('@/views/ReadingLibraryView.vue'),
      meta: { title: '阅海' },
    },
    {
      path: '/books/:slug',
      name: 'book-detail',
      component: () => import('@/views/BookDetailView.vue'),
      meta: { title: '书籍详情' },
    },
    {
      path: '/read/:slug/:chapter?',
      name: 'reader',
      component: () => import('@/views/ReaderView.vue'),
      meta: { title: '阅读', immersive: true },
    },
    {
      path: '/watch/:slug',
      name: 'watch',
      component: () => import('@/views/PlayView.vue'),
      meta: { title: '正在播放' },
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { title: '登录', guestOnly: true },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('@/views/LoginView.vue'),
      meta: { title: '注册', guestOnly: true },
    },
    {
      path: '/account',
      name: 'account',
      component: () => import('@/views/AccountView.vue'),
      meta: { title: '账号主页', requiresAuth: true },
    },
    {
      path: '/diary',
      name: 'diary',
      component: () => import('@/views/DiaryView.vue'),
      meta: { title: '日记', requiresAuth: true, requiresAdmin: true },
    },
    {
      path: '/admin/resources',
      name: 'admin-resources',
      component: () => import('@/views/AdminResourcesView.vue'),
      meta: { title: '资源管理', requiresAuth: true, requiresAdmin: true },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { title: '页面走丢了' },
    },
  ],
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) {
      return savedPosition
    }
    if (to.hash) {
      return { el: to.hash, top: 80, behavior: 'smooth' }
    }
    if (to.path !== from.path) {
      return { top: 0, behavior: 'auto' }
    }
    return false
  },
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  await auth.init()

  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  if (to.meta.requiresAdmin && !auth.isAdmin) {
    return { name: 'account' }
  }

  if (to.meta.guestOnly && auth.isAuthenticated) {
    return safeRedirectPath(to.query.redirect, '/account')
  }

  return true
})

router.afterEach((to) => {
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = pageTitle ? `${pageTitle} · ${APP_NAME}` : APP_NAME
})

export default router
