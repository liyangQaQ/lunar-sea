<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'

import { getDiaryEntries, importDiaryEntries } from '@/api/diary'
import { getApiErrorMessage } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import type { DiaryEntry } from '@/types/diary'
import { parseDiaryFiles } from '@/utils/diaryImport'

const PAGE_SIZE = 60
const IMPORT_BATCH_SIZE = 200

const router = useRouter()
const auth = useAuthStore()

const entries = ref<DiaryEntry[]>([])
const total = ref(0)
const page = ref(0)
const totalPages = ref(0)
const loading = ref(true)
const loadingMore = ref(false)
const loadError = ref('')
const loadMoreError = ref('')
const selectedId = ref<number | null>(null)

const importInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const importMessage = ref('')
const importError = ref('')
const importWarnings = ref<string[]>([])
const readerRef = ref<HTMLElement | null>(null)

let loadVersion = 0

const importEnabled = computed(() => Boolean(auth.user?.preferences?.diaryImportEnabled))
const canImport = computed(() => auth.isAdmin && importEnabled.value)

watch(
  () => auth.isAdmin,
  (isAdmin) => {
    if (!isAdmin) {
      entries.value = []
      total.value = 0
      page.value = 0
      totalPages.value = 0
      selectedId.value = null
      if (!auth.isAuthenticated) {
        void router.replace({ name: 'login', query: { redirect: '/diary' } })
      } else {
        void router.replace({ name: 'account' })
      }
    }
  },
)
const selectedEntry = computed(
  () => entries.value.find((entry) => entry.id === selectedId.value) ?? entries.value[0] ?? null,
)
const visibleWarnings = computed(() => importWarnings.value.slice(0, 6))
const extraWarningCount = computed(() => Math.max(0, importWarnings.value.length - 6))

const weekdayFormatter = new Intl.DateTimeFormat('zh-CN', { weekday: 'long' })
const importedAtFormatter = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
})

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function dateParts(value: string): { year: number; month: number; day: number } {
  const [year, month, day] = value.split('-').map(Number)
  return { year: year || 0, month: month || 0, day: day || 0 }
}

function shortDate(value: string): string {
  const { month, day } = dateParts(value)
  return `${pad(month)}.${pad(day)}`
}

function yearOf(value: string): string {
  return String(dateParts(value).year)
}

function fallbackTitle(value: string): string {
  const { month, day } = dateParts(value)
  return `${month}月${day}日`
}

function fullDate(value: string): { label: string; weekday: string } {
  const { year, month, day } = dateParts(value)
  const date = new Date(year, month - 1, day)
  return {
    label: `${year}年${month}月${day}日`,
    weekday: weekdayFormatter.format(date),
  }
}

function importedAt(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : importedAtFormatter.format(date)
}

function excerpt(content: string): string {
  const text = content.replace(/\s+/g, ' ').trim()
  return text.length > 74 ? `${text.slice(0, 74)}…` : text
}

function characterCount(content: string): number {
  return content.replace(/\s/g, '').length
}

async function loadEntries(reset = false): Promise<void> {
  const version = ++loadVersion
  if (reset) {
    loading.value = true
    loadingMore.value = false
    loadError.value = ''
    loadMoreError.value = ''
  } else {
    loadingMore.value = true
    loadMoreError.value = ''
  }
  try {
    const nextPage = reset ? 1 : page.value + 1
    const result = await getDiaryEntries({ page: nextPage, size: PAGE_SIZE })
    if (version !== loadVersion) {
      return
    }
    if (reset) {
      entries.value = result.items
      page.value = 1
      selectedId.value = result.items[0]?.id ?? null
    } else {
      entries.value = [...entries.value, ...result.items]
      page.value = nextPage
    }
    total.value = result.total
    totalPages.value = result.totalPages
    if (!entries.value.some((entry) => entry.id === selectedId.value)) {
      selectedId.value = entries.value[0]?.id ?? null
    }
  } catch (error) {
    if (version !== loadVersion) {
      return
    }
    if (reset) {
      loadError.value = getApiErrorMessage(error, '读取日记失败')
    } else {
      loadMoreError.value = getApiErrorMessage(error, '加载更多日记失败')
    }
  } finally {
    if (version === loadVersion) {
      loading.value = false
      loadingMore.value = false
    }
  }
}

async function loadMore(): Promise<void> {
  if (loadingMore.value || page.value >= totalPages.value) {
    return
  }
  await loadEntries(false)
}

function selectEntry(id: number): void {
  selectedId.value = id
  if (window.matchMedia('(max-width: 900px)').matches) {
    void nextTick(() => {
      readerRef.value?.scrollIntoView({
        behavior: auth.user?.preferences.reduceMotion ? 'auto' : 'smooth',
        block: 'start',
      })
    })
  }
}

function openImportPicker(): void {
  if (!canImport.value || importing.value) {
    return
  }
  importInput.value?.click()
}

async function handleImport(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (!files.length || importing.value) {
    return
  }
  if (!canImport.value) {
    importError.value = '请先在偏好设置中开启「允许导入日记」'
    return
  }

  importing.value = true
  importError.value = ''
  importMessage.value = ''
  importWarnings.value = []
  try {
    const parsed = await parseDiaryFiles(files)
    importWarnings.value = parsed.warnings
    if (!parsed.entries.length) {
      importError.value = parsed.warnings[0] ?? '没有找到可导入的日记'
      return
    }

    let imported = 0
    let skipped = 0
    for (let index = 0; index < parsed.entries.length; index += IMPORT_BATCH_SIZE) {
      const result = await importDiaryEntries(
        parsed.entries.slice(index, index + IMPORT_BATCH_SIZE),
      )
      imported += result.imported
      skipped += result.skipped
    }
    if (imported === 0 && skipped > 0) {
      importMessage.value = `没有新增日记，跳过 ${skipped} 篇重复内容`
    } else if (skipped > 0) {
      importMessage.value = `已导入 ${imported} 篇日记，跳过 ${skipped} 篇重复内容`
    } else {
      importMessage.value = `已导入 ${imported} 篇日记`
    }
    await loadEntries(true)
  } catch (error) {
    importError.value = getApiErrorMessage(error, '导入日记失败')
  } finally {
    importing.value = false
  }
}

onMounted(() => {
  void loadEntries(true)
})
</script>

<template>
  <section class="diary">
    <div class="container diary__inner">
      <header class="diary__head">
        <div>
          <p class="eyebrow">Private / 私人日记</p>
          <h1>日记</h1>
          <p class="diary__lede">只属于你的私人记录，仅当前管理员账号可见。</p>
        </div>
        <div class="diary__actions">
          <span class="diary__privacy">
            <AppIcon name="lock" :size="12" />
            仅自己可见
          </span>
          <button
            class="btn btn--primary diary__import"
            type="button"
            :disabled="!canImport || importing"
            :title="importEnabled ? '导入 Markdown、TXT 或 JSON 日记文件' : '请先在偏好设置中开启「允许导入日记」'"
            :aria-busy="importing"
            @click="openImportPicker"
          >
            <AppIcon name="upload" :size="15" />
            {{ importing ? '正在导入…' : importEnabled ? '导入日记' : '导入已关闭' }}
          </button>
          <input
            ref="importInput"
            class="visually-hidden"
            type="file"
            accept=".txt,.md,.markdown,.json,text/plain,text/markdown,application/json"
            multiple
            :disabled="!canImport || importing"
            @change="handleImport"
          />
        </div>
      </header>

      <div v-if="!importEnabled" class="diary__import-hint">
        <AppIcon name="lock" :size="15" />
        <p>
          日记导入目前处于关闭状态，已有日记仍可正常查看。
          <RouterLink :to="{ name: 'account', query: { tab: 'preferences' } }">
            前往偏好设置开启
          </RouterLink>
        </p>
      </div>

      <p v-if="importError" class="diary__notice diary__notice--error" role="alert">
        {{ importError }}
      </p>
      <p v-if="importMessage" class="diary__notice diary__notice--success" role="status">
        {{ importMessage }}
      </p>
      <div v-if="visibleWarnings.length" class="diary__warnings" role="status">
        <strong>部分文件未导入</strong>
        <ul>
          <li v-for="warning in visibleWarnings" :key="warning">{{ warning }}</li>
        </ul>
        <p v-if="extraWarningCount">另有 {{ extraWarningCount }} 条提示未显示。</p>
      </div>

      <div v-if="loading" class="diary-state" role="status">
        <span class="diary-state__glyph" aria-hidden="true">
          <AppIcon name="lock" :size="22" />
        </span>
        <h2>正在翻开日记…</h2>
      </div>

      <div v-else-if="loadError" class="diary-state" role="alert">
        <span class="diary-state__glyph diary-state__glyph--error" aria-hidden="true">
          <AppIcon name="lock" :size="22" />
        </span>
        <h2>暂时无法读取日记</h2>
        <p>{{ loadError }}</p>
        <button class="btn btn--ghost" type="button" @click="loadEntries(true)">重新加载</button>
      </div>

      <div v-else-if="!entries.length" class="diary-state">
        <span class="diary-state__glyph" aria-hidden="true">
          <AppIcon name="lock" :size="22" />
        </span>
        <h2>这里还没有日记</h2>
        <p v-if="canImport">
          支持一次导入多个 Markdown、TXT 或 JSON 文件，重复内容会自动跳过。
        </p>
        <p v-else>
          请先在偏好设置中开启「允许导入日记」，开启后就可以把日记导入到这里。
        </p>
        <button
          v-if="canImport"
          class="btn btn--primary"
          type="button"
          :disabled="importing"
          @click="openImportPicker"
        >
          <AppIcon name="upload" :size="15" />
          {{ importing ? '正在导入…' : '导入第一篇日记' }}
        </button>
      </div>

      <div v-else class="diary__layout">
        <aside class="diary-list" aria-label="日记列表">
          <div class="diary-list__head">
            <span>篇目</span>
            <strong>{{ total }}</strong>
          </div>
          <div class="diary-list__scroll">
            <button
              v-for="entry in entries"
              :key="entry.id"
              class="diary-list__item"
              :class="{ 'is-active': selectedEntry?.id === entry.id }"
              type="button"
              :aria-current="selectedEntry?.id === entry.id ? 'true' : undefined"
              @click="selectEntry(entry.id)"
            >
              <span class="diary-list__date">
                {{ shortDate(entry.entryDate) }}
                <small>{{ yearOf(entry.entryDate) }}</small>
              </span>
              <span class="diary-list__copy">
                <strong>{{ entry.title || fallbackTitle(entry.entryDate) }}</strong>
                <small>{{ excerpt(entry.content) }}</small>
              </span>
            </button>
            <button
              v-if="page < totalPages"
              class="diary-list__more"
              type="button"
              :disabled="loadingMore"
              @click="loadMore"
            >
              {{ loadingMore ? '正在加载…' : '加载更多日记' }}
            </button>
            <p v-if="loadMoreError" class="diary-list__more-error" role="alert">
              {{ loadMoreError }}
            </p>
          </div>
        </aside>

        <article v-if="selectedEntry" ref="readerRef" class="diary-reader">
          <header class="diary-reader__head">
            <div>
              <p class="diary-reader__date">
                {{ fullDate(selectedEntry.entryDate).label }}
                <span>{{ fullDate(selectedEntry.entryDate).weekday }}</span>
              </p>
              <h2>{{ selectedEntry.title || fallbackTitle(selectedEntry.entryDate) }}</h2>
            </div>
          </header>
          <div class="diary-reader__rule" aria-hidden="true"></div>
          <div class="diary-reader__content">{{ selectedEntry.content }}</div>
          <footer class="diary-reader__foot">
            <span>{{ characterCount(selectedEntry.content) }} 字</span>
            <span class="diary-reader__meta">
              <span v-if="selectedEntry.sourceName">{{ selectedEntry.sourceName }}</span>
              <span>导入于 {{ importedAt(selectedEntry.createdAt) }}</span>
            </span>
          </footer>
        </article>
      </div>
    </div>
  </section>
</template>

<style scoped>
.diary {
  min-height: calc(100vh - var(--header-height));
  background: var(--ink-950);
}

.diary__inner {
  padding-top: clamp(32px, 5vw, 56px);
  padding-bottom: var(--section-gap);
}

.diary__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
}

.diary__head h1 {
  margin-top: 8px;
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: clamp(36px, 4.2vw, 52px);
  font-weight: 650;
  letter-spacing: -0.03em;
  line-height: 1.05;
}

.diary__lede {
  margin-top: 12px;
  color: var(--paper-muted);
  font-size: 14px;
  line-height: 1.7;
}

.diary__actions {
  display: flex;
  flex: 0 0 auto;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  padding-bottom: 4px;
}

.diary__privacy {
  display: inline-flex;
  height: 28px;
  align-items: center;
  gap: 5px;
  padding: 0 9px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-muted);
  background: var(--surface);
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
}

.diary__import {
  height: 38px;
  min-height: 38px;
}

.diary__import:disabled,
.diary-state .btn:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.diary__import-hint {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  margin-top: 22px;
  padding: 11px 14px;
  border: 1px solid var(--accent-tint);
  border-radius: var(--radius-md);
  color: var(--accent-deep);
  background: var(--accent-soft);
  font-size: 13px;
  line-height: 1.65;
}

.diary__import-hint :deep(svg) {
  flex: 0 0 auto;
  margin-top: 2px;
}

.diary__import-hint a {
  margin-left: 4px;
  color: var(--accent);
  font-weight: 650;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.diary__notice {
  margin-top: 14px;
  padding: 10px 13px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  font-size: 13px;
  line-height: 1.6;
}

.diary__notice--error {
  border-color: var(--danger-tint);
  color: var(--danger);
  background: var(--danger-soft);
}

.diary__notice--success {
  border-color: var(--success-tint);
  color: var(--success);
  background: var(--success-soft);
}

.diary__warnings {
  margin-top: 12px;
  padding: 11px 14px;
  border: 1px solid #f0dcb8;
  border-radius: var(--radius-sm);
  color: var(--warning);
  background: var(--warning-soft);
  font-size: 12px;
  line-height: 1.6;
}

.diary__warnings strong {
  font-weight: 650;
}

.diary__warnings ul {
  margin: 4px 0 0;
  padding-left: 18px;
}

.diary__warnings p {
  margin-top: 4px;
  opacity: 0.75;
}

.diary-state {
  display: flex;
  min-height: 360px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 26px;
  padding: 36px 24px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
  text-align: center;
}

.diary-state__glyph {
  display: grid;
  width: 56px;
  height: 56px;
  place-items: center;
  margin-bottom: 4px;
  border-radius: 50%;
  color: var(--accent);
  background: var(--accent-soft);
}

.diary-state__glyph--error {
  color: var(--danger);
  background: var(--danger-soft);
}

.diary-state h2 {
  color: var(--paper-bright);
  font-family: var(--font-reading-serif);
  font-size: 23px;
  font-weight: 600;
}

.diary-state p {
  max-width: 460px;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.8;
}

.diary-state .btn {
  margin-top: 8px;
}

.diary__layout {
  display: grid;
  grid-template-columns: minmax(250px, 310px) minmax(0, 1fr);
  align-items: start;
  gap: 20px;
  margin-top: 26px;
}

.diary-list {
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
  box-shadow: var(--shadow-sm);
}

.diary-list__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 13px 16px;
  border-bottom: 1px solid var(--line);
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.diary-list__head strong {
  color: var(--accent);
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0;
}

.diary-list__scroll {
  max-height: 680px;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.diary-list__item {
  position: relative;
  display: grid;
  width: 100%;
  grid-template-columns: 42px minmax(0, 1fr);
  align-items: start;
  gap: 10px;
  padding: 14px 16px;
  border: 0;
  border-bottom: 1px solid var(--line);
  color: inherit;
  background: transparent;
  text-align: left;
  transition:
    background-color var(--duration-fast) var(--ease-soft),
    color var(--duration-fast) var(--ease-soft);
}

.diary-list__item:hover {
  background: var(--surface-hover);
}

.diary-list__item.is-active {
  background: var(--accent-soft);
}

.diary-list__item.is-active::before {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: 3px;
  background: var(--accent);
  content: '';
}

.diary-list__date {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding-top: 1px;
  color: var(--paper-muted);
  font-family: var(--font-mono);
  font-size: 11px;
  line-height: 1.2;
}

.diary-list__date small {
  color: var(--paper-faint);
  font-size: 9px;
}

.diary-list__item.is-active .diary-list__date {
  color: var(--accent);
}

.diary-list__copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 5px;
}

.diary-list__copy strong {
  overflow: hidden;
  color: var(--paper-bright);
  font-family: var(--font-reading-serif);
  font-size: 14px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diary-list__copy small {
  display: -webkit-box;
  overflow: hidden;
  color: var(--paper-muted);
  font-size: 11px;
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.diary-list__more {
  width: 100%;
  padding: 13px 16px;
  border: 0;
  color: var(--accent);
  background: transparent;
  font-size: 12px;
  font-weight: 600;
  transition: background-color var(--duration-fast) var(--ease-soft);
}

.diary-list__more:hover:not(:disabled) {
  background: var(--surface-hover);
}

.diary-list__more:disabled {
  cursor: wait;
  opacity: 0.65;
}

.diary-list__more-error {
  padding: 0 16px 12px;
  color: var(--danger);
  font-size: 11px;
  line-height: 1.5;
}

.diary-reader {
  min-width: 0;
  padding: clamp(22px, 3.2vw, 42px);
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
  box-shadow: var(--shadow-sm);
  scroll-margin-top: calc(var(--header-height) + 18px);
}

.diary-reader__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
}

.diary-reader__date {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  color: var(--accent);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.diary-reader__date span {
  color: var(--paper-faint);
  font-weight: 400;
}

.diary-reader__head h2 {
  margin-top: 10px;
  color: var(--paper-bright);
  font-family: var(--font-reading-serif);
  font-size: clamp(26px, 2.7vw, 36px);
  font-weight: 600;
  letter-spacing: 0.01em;
  line-height: 1.3;
  overflow-wrap: anywhere;
}

.diary-reader__rule {
  width: 42px;
  height: 3px;
  margin-top: 20px;
  border-radius: 2px;
  background: var(--accent);
}

.diary-reader__content {
  max-width: 72ch;
  margin-top: 24px;
  color: var(--paper-soft);
  font-family: var(--font-reading-serif);
  font-size: 16px;
  line-height: 2;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.diary-reader__foot {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 8px;
  margin-top: 34px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.01em;
}

.diary-reader__meta {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 4px 12px;
}

@media (max-width: 900px) {
  .diary__layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .diary-list__scroll {
    max-height: 340px;
  }
}

@media (max-width: 640px) {
  .diary__head {
    align-items: flex-start;
    flex-direction: column;
    gap: 16px;
  }

  .diary__actions {
    justify-content: flex-start;
    padding-bottom: 0;
  }

  .diary__layout {
    gap: 14px;
    margin-top: 20px;
  }

  .diary-reader {
    padding: 20px 18px;
  }

  .diary-reader__content {
    margin-top: 20px;
    font-size: 15px;
    line-height: 1.95;
  }
}

@media (prefers-reduced-motion: reduce) {
  .diary-list__item,
  .diary-list__more {
    transition: none;
  }
}
</style>
