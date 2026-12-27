<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'

import { getGenres } from '@/api/content'
import { getApiErrorMessage } from '@/api/http'
import {
  addVideoResource,
  uploadNovelResource,
  type AdminNovelResult,
  type AdminVideoPayload,
  type AdminVideoResult,
} from '@/api/mediaAdmin'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import type { Genre, WorkStatus } from '@/types/content'

type VideoType = 'movie' | 'tv' | 'anime'

const auth = useAuthStore()

const VIDEO_OPTIONS: { value: VideoType; label: string; en: string }[] = [
  { value: 'movie', label: '电影', en: 'MOVIE' },
  { value: 'tv', label: '电视剧', en: 'TV SERIES' },
  { value: 'anime', label: '番剧', en: 'ANIME' },
]

const STATUS_OPTIONS: { value: WorkStatus; label: string }[] = [
  { value: 'completed', label: '已完结 / 已上映' },
  { value: 'ongoing', label: '更新中 / 放送中' },
  { value: 'upcoming', label: '即将上线' },
]

const genres = ref<Genre[]>([])
const genresError = ref('')

const videoForm = reactive({
  type: 'movie' as VideoType,
  title: '',
  originalTitle: '',
  sourcePath: '',
  slug: '',
  releaseYear: '',
  rating: '',
  region: '',
  creator: '',
  status: 'completed' as WorkStatus,
  language: '',
  cast: '',
  production: '',
  tagline: '',
  summary: '',
  genres: [] as string[],
})
const videoBusy = ref(false)
const videoError = ref('')
const videoResult = ref<AdminVideoResult | null>(null)

const castLabel = computed(() => (videoForm.type === 'anime' ? '声优（可选）' : '主演（可选）'))
const productionLabel = computed(() =>
  videoForm.type === 'anime' ? '制作公司（可选）' : videoForm.type === 'tv' ? '播出平台（可选）' : '',
)
const sourcePlaceholder = computed(() => {
  if (videoForm.type === 'movie') return '例如 D:\\电影\\[片名]...\\movie.mkv'
  if (videoForm.type === 'tv') return '例如 D:\\电视剧\\某剧名 (2020) 4K 高码'
  return '例如 E:\\番剧\\某番剧 2季全 4K'
})
const sourceHint = computed(() => {
  if (videoForm.type === 'movie') {
    return '填写单个视频文件路径（MKV / MP4 / MOV / WebM 等）。会自动读取同目录的外挂字幕并生成竖版封面。'
  }
  if (videoForm.type === 'tv') {
    return '填写包含剧集文件的文件夹路径。完整视频按 SxxEyy / Exx / 第 N 集 识别集数，.qkdownloading 未完成文件会被忽略。'
  }
  return '填写包含番剧剧集的文件夹路径。完整视频按 SxxEyy 识别季与集，.qkdownloading 未完成文件会被忽略。'
})
const selectedTypeLabel = computed(
  () => VIDEO_OPTIONS.find((option) => option.value === videoForm.type)?.label ?? '影视',
)

watch(
  () => videoForm.type,
  (type) => {
    videoForm.status = type === 'movie' ? 'completed' : 'ongoing'
    videoForm.genres = []
  },
)

const novelInput = ref<HTMLInputElement | null>(null)
const novelFile = ref<File | null>(null)
const novelBusy = ref(false)
const novelError = ref('')
const novelResult = ref<AdminNovelResult | null>(null)

onMounted(async () => {
  try {
    genres.value = await getGenres()
  } catch (error) {
    genresError.value = getApiErrorMessage(error, '题材列表加载失败')
  }
})

function toggleGenre(slug: string): void {
  const index = videoForm.genres.indexOf(slug)
  if (index >= 0) {
    videoForm.genres.splice(index, 1)
  } else {
    videoForm.genres.push(slug)
  }
}

function optionalNumber(raw: string, label: string): number | undefined {
  const value = raw.trim()
  if (!value) return undefined
  const parsed = Number(value)
  if (!Number.isFinite(parsed)) {
    throw new Error(`${label}需要填写数字`)
  }
  return parsed
}

async function submitVideo(): Promise<void> {
  if (videoBusy.value) return
  videoError.value = ''
  videoResult.value = null
  const title = videoForm.title.trim()
  const sourcePath = videoForm.sourcePath.trim()
  if (!title) {
    videoError.value = '请填写标题'
    return
  }
  if (!sourcePath) {
    videoError.value = '请填写本机视频文件或文件夹路径'
    return
  }
  let releaseYear: number | undefined
  let rating: number | undefined
  try {
    releaseYear = optionalNumber(videoForm.releaseYear, '年份')
    rating = optionalNumber(videoForm.rating, '评分')
  } catch (error) {
    videoError.value = error instanceof Error ? error.message : '数字格式不正确'
    return
  }
  if (releaseYear !== undefined && (!Number.isInteger(releaseYear) || releaseYear < 1800 || releaseYear > 2200)) {
    videoError.value = '年份需在 1800–2200 之间'
    return
  }
  if (rating !== undefined && (rating < 0 || rating > 10)) {
    videoError.value = '评分需在 0 到 10 之间'
    return
  }
  const metadata: Record<string, string> = {}
  if (videoForm.language.trim()) metadata.language = videoForm.language.trim()
  if (videoForm.cast.trim()) {
    metadata[videoForm.type === 'anime' ? 'voiceCast' : 'cast'] = videoForm.cast.trim()
  }
  if (videoForm.production.trim()) {
    if (videoForm.type === 'anime') metadata.studio = videoForm.production.trim()
    else if (videoForm.type === 'tv') metadata.network = videoForm.production.trim()
  }
  const payload: AdminVideoPayload = {
    type: videoForm.type,
    title,
    originalTitle: videoForm.originalTitle.trim() || undefined,
    tagline: videoForm.tagline.trim() || undefined,
    summary: videoForm.summary.trim() || undefined,
    slug: videoForm.slug.trim() || undefined,
    releaseYear,
    region: videoForm.region.trim() || undefined,
    creator: videoForm.creator.trim() || undefined,
    status: videoForm.status,
    rating,
    genres: [...videoForm.genres],
    metadata: Object.keys(metadata).length ? metadata : undefined,
    sourcePath,
  }
  videoBusy.value = true
  try {
    const result = await addVideoResource(payload)
    videoResult.value = result
    videoForm.title = ''
    videoForm.originalTitle = ''
    videoForm.sourcePath = ''
    videoForm.slug = ''
    videoForm.summary = ''
    videoForm.tagline = ''
    videoForm.cast = ''
    videoForm.production = ''
    videoForm.releaseYear = ''
    videoForm.rating = ''
    videoForm.genres = []
  } catch (error) {
    videoError.value = getApiErrorMessage(error, '资源导入失败，请检查路径和媒体工具配置')
  } finally {
    videoBusy.value = false
  }
}

function chooseNovel(): void {
  if (novelBusy.value) return
  novelInput.value?.click()
}

function formatBytes(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`
  return `${Math.max(1, Math.round(bytes / 1024))} KB`
}

function onNovelPicked(event: Event): void {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0] ?? null
  input.value = ''
  novelError.value = ''
  novelResult.value = null
  if (!file) return
  if (!/\.(epub|txt|azw3|pdf)$/i.test(file.name)) {
    novelError.value = '仅支持 EPUB、TXT、AZW3、PDF 格式'
    return
  }
  if (file.size > 120 * 1024 * 1024) {
    novelError.value = '小说文件不能超过 120MB'
    return
  }
  novelFile.value = file
}

async function submitNovel(): Promise<void> {
  if (!novelFile.value || novelBusy.value) return
  novelBusy.value = true
  novelError.value = ''
  novelResult.value = null
  try {
    const result = await uploadNovelResource(novelFile.value)
    novelResult.value = result
    novelFile.value = null
  } catch (error) {
    novelError.value = getApiErrorMessage(error, '小说导入失败，请检查文件是否完整')
  } finally {
    novelBusy.value = false
  }
}
</script>

<template>
  <section class="admin-resources">
    <div class="container">
      <header class="admin-resources__head">
        <div>
          <p class="eyebrow admin-resources__eyebrow">Admin / 资源管理</p>
          <h1><span class="admin-resources__headline-line">把本地的好内容，</span><span>接进月海。</span></h1>
          <p class="admin-resources__lede">
            管理员可以把本机的视频文件或剧集文件夹转封装为可播放资源，也可以上传小说文件交给阅海导入器。
            资源保存在本机媒体目录，原始视频与小说文件不会被修改。
          </p>
        </div>
        <div class="admin-resources__side">
          <span class="admin-chip">
            <AppIcon name="shield" :size="12" />
            管理员
          </span>
          <RouterLink class="admin-back" :to="{ name: 'account' }">
            <AppIcon name="arrow-left" :size="14" />
            返回账号主页
          </RouterLink>
        </div>
      </header>

      <div v-if="auth.isAdmin" class="admin-grid">
        <!-- ============================== VIDEO RESOURCE ============================== -->
        <section class="admin-card admin-card--video" aria-labelledby="admin-video-title">
          <header class="admin-card__head">
            <span class="admin-card__index">01 / VIDEO</span>
            <h2 id="admin-video-title">添加影视资源</h2>
            <p>选择电影、电视剧或番剧，填写本机路径与作品信息。完整视频会被转封装为 MP4，自动生成封面、缩略图与可用的外挂字幕。</p>
          </header>

          <form class="admin-form" novalidate @submit.prevent="submitVideo">
            <div class="admin-form__group">
              <span class="admin-form__label">资源类型</span>
              <div class="admin-type-switch" role="group" aria-label="资源类型">
                <button
                  v-for="option in VIDEO_OPTIONS"
                  :key="option.value"
                  class="admin-type-switch__btn"
                  :class="{ 'is-active': videoForm.type === option.value }"
                  type="button"
                  :aria-pressed="videoForm.type === option.value"
                  :disabled="videoBusy"
                  @click="videoForm.type = option.value"
                >
                  <span>{{ option.label }}</span>
                  <small>{{ option.en }}</small>
                </button>
              </div>
            </div>

            <div class="admin-form__grid">
              <label class="admin-field admin-field--wide">
                <span class="admin-form__label">标题 <em>必填</em></span>
                <input v-model="videoForm.title" type="text" maxlength="200" placeholder="例如 料理鼠王" :disabled="videoBusy" />
              </label>

              <label class="admin-field admin-field--wide">
                <span class="admin-form__label">本机视频{{ videoForm.type === 'movie' ? '文件' : '文件夹' }}路径 <em>必填</em></span>
                <input
                  v-model="videoForm.sourcePath"
                  type="text"
                  class="admin-field__mono"
                  :placeholder="sourcePlaceholder"
                  :disabled="videoBusy"
                  autocomplete="off"
                  spellcheck="false"
                />
                <small class="admin-field__hint">{{ sourceHint }}</small>
              </label>

              <label class="admin-field">
                <span class="admin-form__label">原名 / 外文名</span>
                <input v-model="videoForm.originalTitle" type="text" maxlength="300" placeholder="可选" :disabled="videoBusy" />
              </label>
              <label class="admin-field">
                <span class="admin-form__label">自定义 slug</span>
                <input v-model="videoForm.slug" type="text" maxlength="159" placeholder="可选，留空自动生成" :disabled="videoBusy" />
              </label>

              <label class="admin-field">
                <span class="admin-form__label">年份</span>
                <input v-model="videoForm.releaseYear" type="number" min="1800" max="2200" placeholder="例如 2007" :disabled="videoBusy" />
              </label>
              <label class="admin-field">
                <span class="admin-form__label">评分（0–10）</span>
                <input v-model="videoForm.rating" type="number" min="0" max="10" step="0.1" placeholder="可选" :disabled="videoBusy" />
              </label>

              <label class="admin-field">
                <span class="admin-form__label">{{ videoForm.type === 'anime' ? '监督（可选）' : '导演（可选）' }}</span>
                <input v-model="videoForm.creator" type="text" maxlength="120" :disabled="videoBusy" />
              </label>
              <label class="admin-field">
                <span class="admin-form__label">地区 / 国家</span>
                <input v-model="videoForm.region" type="text" maxlength="64" placeholder="例如 中国大陆" :disabled="videoBusy" />
              </label>

              <label class="admin-field">
                <span class="admin-form__label">状态</span>
                <select v-model="videoForm.status" :disabled="videoBusy">
                  <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">
                    {{ option.label }}
                  </option>
                </select>
              </label>
              <label class="admin-field">
                <span class="admin-form__label">语言（可选）</span>
                <input v-model="videoForm.language" type="text" maxlength="40" placeholder="例如 汉语普通话 / 英语" :disabled="videoBusy" />
              </label>

              <label class="admin-field">
                <span class="admin-form__label">{{ castLabel }}</span>
                <input v-model="videoForm.cast" type="text" maxlength="160" :disabled="videoBusy" />
              </label>
              <label v-if="productionLabel" class="admin-field">
                <span class="admin-form__label">{{ productionLabel }}</span>
                <input v-model="videoForm.production" type="text" maxlength="120" :disabled="videoBusy" />
              </label>

              <label class="admin-field admin-field--wide">
                <span class="admin-form__label">一句话推荐语（可选）</span>
                <input v-model="videoForm.tagline" type="text" maxlength="300" :disabled="videoBusy" />
              </label>

              <div class="admin-field admin-field--wide">
                <span class="admin-form__label">题材（可多选，已选 {{ videoForm.genres.length }} 个）</span>
                <div v-if="genres.length" class="admin-genres" role="group" aria-label="题材">
                  <button
                    v-for="genre in genres"
                    :key="genre.slug"
                    class="admin-genre"
                    :class="{ 'is-active': videoForm.genres.includes(genre.slug) }"
                    type="button"
                    :aria-pressed="videoForm.genres.includes(genre.slug)"
                    :disabled="videoBusy"
                    @click="toggleGenre(genre.slug)"
                  >
                    {{ genre.name }}
                  </button>
                </div>
                <small v-else class="admin-field__hint">{{ genresError || '题材加载中…' }}</small>
              </div>

              <label class="admin-field admin-field--wide">
                <span class="admin-form__label">简介（可选，留空自动生成）</span>
                <textarea v-model="videoForm.summary" rows="4" :disabled="videoBusy" placeholder="一段简短的剧情或内容简介…"></textarea>
              </label>
            </div>

            <p v-if="videoBusy" class="admin-busy" role="status">
              <span class="admin-spinner" aria-hidden="true"></span>
              正在探测并转封装视频，大文件可能需要几分钟，请不要关闭页面…
            </p>

            <div class="admin-form__actions">
              <button class="admin-primary" type="submit" :disabled="videoBusy">
                <AppIcon name="upload" :size="16" />
                {{ videoBusy ? '正在导入…' : `导入${selectedTypeLabel}并上架` }}
              </button>
              <span class="admin-form__note">视频流直接复制，不重新压缩画质；音轨转为 AAC，字幕转为 UTF-8。</span>
            </div>

            <div v-if="videoError" class="admin-feedback admin-feedback--error" role="alert">
              <AppIcon name="close" :size="15" />
              <span>{{ videoError }}</span>
            </div>

            <div v-if="videoResult" class="admin-feedback admin-feedback--ok admin-result" role="status">
              <div class="admin-result__head">
                <span class="admin-result__check"><AppIcon name="check" :size="16" /></span>
                <div>
                  <strong>已上架《{{ videoResult.title }}》</strong>
                  <p>
                    {{ videoResult.type === 'movie' ? '电影' : videoResult.type === 'tv' ? '电视剧' : '番剧' }}
                    · 已收录 {{ videoResult.episodeCount }} 集 · {{ videoResult.videoCount }} 个可播放源 · {{ videoResult.subtitleCount }} 条字幕轨
                  </p>
                </div>
              </div>
              <ul v-if="videoResult.warnings.length" class="admin-result__warnings">
                <li v-for="warning in videoResult.warnings" :key="warning">{{ warning }}</li>
              </ul>
              <div class="admin-result__links">
                <RouterLink class="admin-link admin-link--primary" :to="{ name: 'watch', params: { slug: videoResult.slug } }">
                  去播放
                  <AppIcon name="arrow-right" :size="14" />
                </RouterLink>
                <RouterLink class="admin-link" :to="{ name: 'work-detail', params: { slug: videoResult.slug } }">
                  查看详情
                </RouterLink>
                <code>{{ videoResult.slug }}</code>
              </div>
            </div>
          </form>
        </section>

        <!-- ============================== NOVEL RESOURCE ============================== -->
        <section class="admin-card admin-card--novel" aria-labelledby="admin-novel-title">
          <header class="admin-card__head">
            <span class="admin-card__index">02 / NOVEL</span>
            <h2 id="admin-novel-title">添加小说资源</h2>
            <p>上传一本小说文件，自动解析书名、作者、章节、封面与插图，导入到阅海书房。</p>
          </header>

          <form class="admin-form" novalidate @submit.prevent="submitNovel">
            <input
              ref="novelInput"
              class="visually-hidden"
              type="file"
              accept=".epub,.txt,.azw3,.pdf"
              aria-label="选择小说文件"
              @change="onNovelPicked"
            />
            <button class="novel-picker" type="button" :disabled="novelBusy" @click="chooseNovel">
              <span class="novel-picker__icon" aria-hidden="true">
                <AppIcon name="upload" :size="21" />
              </span>
              <span class="novel-picker__body">
                <strong>{{ novelFile ? novelFile.name : '选择 EPUB / TXT / AZW3 / PDF 文件' }}</strong>
                <small>{{ novelFile ? formatBytes(novelFile.size) + ' · 点击可重新选择' : '单个文件最大 120MB · 原始文件会保存在媒体目录' }}</small>
              </span>
              <span class="novel-picker__action">{{ novelFile ? '更换' : '选择文件' }}</span>
            </button>

            <div class="novel-steps">
              <div><span>01</span><p><strong>解析文本</strong>章节标题与正文会被整理成安全的阅读 HTML。</p></div>
              <div><span>02</span><p><strong>生成封面</strong>EPUB 内嵌封面优先；没有封面时由导入器排版生成。</p></div>
              <div><span>03</span><p><strong>写入阅海</strong>同时提取 EPUB 插图，完成后即可在书架中阅读。</p></div>
            </div>

            <p v-if="novelBusy" class="admin-busy" role="status">
              <span class="admin-spinner" aria-hidden="true"></span>
              正在解析并导入小说，较大的 EPUB / PDF 可能需要一会儿…
            </p>

            <div class="admin-form__actions">
              <button class="admin-primary" type="submit" :disabled="novelBusy || !novelFile">
                <AppIcon name="upload" :size="16" />
                {{ novelBusy ? '正在导入…' : '导入到阅海' }}
              </button>
            </div>

            <div v-if="novelError" class="admin-feedback admin-feedback--error" role="alert">
              <AppIcon name="close" :size="15" />
              <span>{{ novelError }}</span>
            </div>

            <div v-if="novelResult" class="admin-feedback admin-feedback--ok admin-result" role="status">
              <div class="admin-result__head">
                <span class="admin-result__check"><AppIcon name="check" :size="16" /></span>
                <div>
                  <strong>已导入《{{ novelResult.title }}》</strong>
                  <p>{{ novelResult.author }} · {{ novelResult.chapterCount }} 章 · {{ novelResult.characterCount.toLocaleString('zh-CN') }} 字 · {{ novelResult.sourceFormat.toUpperCase() }}</p>
                </div>
              </div>
              <div class="admin-result__links">
                <RouterLink class="admin-link admin-link--primary" :to="{ name: 'book-detail', params: { slug: novelResult.slug } }">
                  去阅读
                  <AppIcon name="arrow-right" :size="14" />
                </RouterLink>
                <code>{{ novelResult.slug }}</code>
              </div>
            </div>
          </form>
        </section>
      </div>

      <div v-else class="admin-denied">
        <AppIcon name="lock" :size="24" />
        <h2>只有管理员可以管理资源</h2>
        <p>请使用管理员账号登录后重试。</p>
        <RouterLink class="admin-link admin-link--primary" :to="{ name: 'login', query: { redirect: '/admin/resources' } }">
          去登录
        </RouterLink>
      </div>
    </div>
  </section>
</template>

<style scoped>
.admin-resources {
  padding-block: clamp(28px, 4vw, 52px) var(--section-gap);
}

.admin-resources__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px 40px;
  margin-bottom: 24px;
}

.admin-resources__eyebrow {
  color: var(--accent);
}

.admin-resources__head h1 {
  margin-top: 10px;
  font-family: var(--font-display);
  font-size: clamp(30px, 4vw, 46px);
  font-weight: 700;
  letter-spacing: -0.025em;
  line-height: 1.18;
}

.admin-resources__head h1 span {
  color: var(--accent);
}

.admin-resources__head h1 .admin-resources__headline-line {
  display: inline-block;
  color: inherit;
}

.admin-resources__lede {
  max-width: 760px;
  margin-top: 14px;
  color: var(--paper-muted);
  font-size: 13.5px;
  line-height: 1.85;
}

.admin-resources__side {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-end;
  gap: 10px;
}

.admin-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 6px 10px;
  border-radius: 999px;
  color: #ffffff;
  background: #3730a3;
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.03em;
  line-height: 1;
}

.admin-back {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--paper-muted);
  font-size: 12px;
  transition: color var(--duration-fast) var(--ease-soft);
}

.admin-back:hover {
  color: var(--accent);
}

.admin-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(300px, 0.75fr);
  align-items: start;
  gap: 20px;
}

.admin-card {
  padding: clamp(18px, 2.2vw, 28px);
  border: 1px solid var(--line);
  border-radius: 14px;
  background:
    radial-gradient(600px 220px at 100% 0%, rgba(230, 238, 255, 0.55), transparent 70%),
    var(--surface);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.03);
}

.admin-card__index {
  color: var(--accent);
  font-family: var(--font-mono);
  font-size: 9.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.admin-card__head h2 {
  margin-top: 8px;
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: clamp(22px, 2.4vw, 28px);
  font-weight: 650;
  letter-spacing: -0.015em;
  line-height: 1.3;
}

.admin-card__head p {
  max-width: 680px;
  margin-top: 8px;
  color: var(--paper-muted);
  font-size: 12.5px;
  line-height: 1.75;
}

.admin-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
  margin-top: 20px;
}

.admin-form__group {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.admin-form__label {
  color: var(--paper-soft);
  font-family: var(--font-display);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
  line-height: 1.4;
}

.admin-form__label em {
  margin-left: 4px;
  color: #b42318;
  font-family: var(--font-mono);
  font-size: 8.5px;
  font-style: normal;
  font-weight: 500;
}

.admin-type-switch {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.admin-type-switch__btn {
  display: flex;
  min-height: 54px;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 2px;
  border: 1px solid var(--line-strong);
  border-radius: 9px;
  color: var(--paper-muted);
  background: var(--surface);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.03);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.admin-type-switch__btn span {
  font-family: var(--font-display);
  font-size: 13.5px;
  font-weight: 600;
}

.admin-type-switch__btn small {
  font-family: var(--font-mono);
  font-size: 8px;
  letter-spacing: 0.06em;
  opacity: 0.72;
}

.admin-type-switch__btn:hover:not(:disabled) {
  border-color: #b8c5db;
  color: var(--paper-bright);
}

.admin-type-switch__btn.is-active {
  border-color: var(--accent);
  color: var(--accent);
  background: var(--accent-soft);
  box-shadow: 0 0 0 1px var(--accent) inset;
}

.admin-form__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 13px 14px;
}

.admin-field {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 6px;
}

.admin-field--wide {
  grid-column: 1 / -1;
}

.admin-field input,
.admin-field select,
.admin-field textarea {
  width: 100%;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  color: var(--paper-bright);
  background: var(--surface);
  font-family: var(--font-display);
  font-size: 13px;
  line-height: 1.5;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    box-shadow var(--duration-fast) var(--ease-soft);
}

.admin-field input,
.admin-field select {
  height: 39px;
  padding: 0 11px;
}

.admin-field textarea {
  min-height: 94px;
  padding: 10px 11px;
  resize: vertical;
}

.admin-field input::placeholder,
.admin-field textarea::placeholder {
  color: #98a1b2;
}

.admin-field input:focus,
.admin-field select:focus,
.admin-field textarea:focus {
  outline: none;
  border-color: var(--accent);
  box-shadow: 0 0 0 3px rgba(44, 105, 232, 0.13);
}

.admin-field__mono {
  font-family: var(--font-mono) !important;
  font-size: 11.5px !important;
}

.admin-field__hint {
  color: var(--paper-faint);
  font-size: 11px;
  line-height: 1.65;
}

.admin-genres {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.admin-genre {
  height: 29px;
  padding: 0 10px;
  border: 1px solid var(--line-strong);
  border-radius: 999px;
  color: var(--paper-muted);
  background: var(--surface);
  font-family: var(--font-display);
  font-size: 11px;
  line-height: 1;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft);
}

.admin-genre:hover:not(:disabled) {
  border-color: #b8c5db;
  color: var(--paper-bright);
}

.admin-genre.is-active {
  border-color: var(--accent);
  color: var(--accent);
  background: var(--accent-soft);
  font-weight: 600;
}

.admin-busy {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  padding: 10px 12px;
  border: 1px solid #bfdbfe;
  border-radius: 8px;
  color: #1d4ed8;
  background: #eff6ff;
  font-size: 12px;
  line-height: 1.6;
}

.admin-spinner {
  width: 14px;
  height: 14px;
  flex: 0 0 auto;
  border: 2px solid rgba(29, 78, 216, 0.25);
  border-top-color: #1d4ed8;
  border-radius: 50%;
  animation: admin-spin 0.8s linear infinite;
}

@keyframes admin-spin {
  to {
    transform: rotate(360deg);
  }
}

.admin-form__actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 14px;
}

.admin-primary {
  display: inline-flex;
  height: 42px;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 0 20px;
  border-radius: 9px;
  color: #ffffff;
  background: var(--accent);
  font-family: var(--font-display);
  font-size: 13px;
  font-weight: 600;
  line-height: 1;
  box-shadow: 0 6px 16px rgba(44, 105, 232, 0.22);
  transition:
    background-color var(--duration-fast) var(--ease-soft),
    transform var(--duration-mid) var(--ease-out),
    opacity var(--duration-fast) var(--ease-soft);
}

.admin-primary:hover:not(:disabled) {
  background: #1f56c8;
  transform: translateY(-1px);
}

.admin-primary:disabled {
  cursor: not-allowed;
  opacity: 0.56;
}

.admin-form__note {
  color: var(--paper-faint);
  font-size: 11px;
  line-height: 1.6;
}

.admin-feedback {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 10px 12px;
  border: 1px solid transparent;
  border-radius: 9px;
  font-size: 12.5px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}

.admin-feedback--error {
  border-color: #fecaca;
  color: #b42318;
  background: #fef2f2;
}

.admin-feedback--ok {
  border-color: #bbf7d0;
  color: #166534;
  background: #f0fdf4;
}

.admin-result {
  flex-direction: column;
  gap: 10px;
}

.admin-result__head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.admin-result__check {
  display: grid;
  width: 27px;
  height: 27px;
  flex: 0 0 auto;
  place-items: center;
  border-radius: 50%;
  color: #ffffff;
  background: #16a34a;
}

.admin-result__head strong {
  display: block;
  color: #14532d;
  font-family: var(--font-display);
  font-size: 14px;
  font-weight: 650;
  line-height: 1.45;
}

.admin-result__head p {
  margin-top: 3px;
  color: #166534;
  font-size: 11.5px;
  line-height: 1.6;
}

.admin-result__warnings {
  margin: 0;
  padding-left: 18px;
  color: #854d0e;
  font-size: 11.5px;
  line-height: 1.7;
}

.admin-result__links {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.admin-result__links code {
  margin-left: auto;
  color: #15803d;
  font-family: var(--font-mono);
  font-size: 10px;
  overflow-wrap: anywhere;
}

.admin-link {
  display: inline-flex;
  height: 32px;
  align-items: center;
  gap: 5px;
  padding: 0 11px;
  border: 1px solid var(--line-strong);
  border-radius: 7px;
  color: var(--paper-bright);
  background: var(--surface);
  font-size: 11.5px;
  font-weight: 600;
  line-height: 1;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.admin-link:hover {
  border-color: #b8c5db;
  background: #f8fafc;
}

.admin-link--primary {
  border-color: var(--accent);
  color: #ffffff;
  background: var(--accent);
}

.admin-link--primary:hover {
  border-color: #1f56c8;
  background: #1f56c8;
}

/* ---------- novel ---------- */

.novel-picker {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border: 1px dashed #b8c7e6;
  border-radius: 11px;
  color: var(--paper-bright);
  background: #f7f9ff;
  text-align: left;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.novel-picker:hover:not(:disabled) {
  border-color: var(--accent);
  background: #eef4ff;
}

.novel-picker__icon {
  display: grid;
  width: 44px;
  height: 44px;
  flex: 0 0 auto;
  place-items: center;
  border-radius: 10px;
  color: var(--accent);
  background: #e5edff;
}

.novel-picker__body {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 4px;
}

.novel-picker__body strong {
  font-size: 12px;
  font-weight: 600;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.novel-picker__body small {
  color: var(--paper-faint);
  font-size: 10.5px;
  line-height: 1.5;
}

.novel-picker__action {
  flex: 0 0 auto;
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
}

.novel-steps {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 13px 14px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fafbfd;
}

.novel-steps > div {
  display: flex;
  align-items: flex-start;
  gap: 9px;
}

.novel-steps span {
  flex: 0 0 auto;
  color: var(--accent);
  font-family: var(--font-mono);
  font-size: 9px;
  font-weight: 600;
  line-height: 1.9;
}

.novel-steps p {
  margin: 0;
  color: var(--paper-muted);
  font-size: 11.5px;
  line-height: 1.7;
}

.novel-steps strong {
  margin-right: 5px;
  color: var(--paper-soft);
  font-weight: 600;
}

.admin-denied {
  display: flex;
  min-height: 360px;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 10px;
  padding: 36px 20px;
  border: 1px solid var(--line);
  border-radius: 14px;
  color: var(--paper-muted);
  background: var(--surface);
  text-align: center;
}

.admin-denied h2 {
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: 22px;
}

.admin-denied p {
  margin: 0 0 6px;
  font-size: 12.5px;
}

@media (max-width: 1020px) {
  .admin-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 760px) {
  .admin-resources__head {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
  }

  .admin-resources__side {
    align-items: flex-start;
    flex-direction: row;
    flex-wrap: wrap;
  }

  .admin-form__grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 480px) {
  .admin-card {
    padding: 16px 13px;
  }

  .admin-type-switch {
    gap: 6px;
  }

  .admin-type-switch__btn {
    min-height: 50px;
  }

  .admin-primary {
    width: 100%;
  }
}

@media (prefers-reduced-motion: reduce) {
  .admin-spinner {
    animation: none;
  }

  .admin-primary,
  .admin-type-switch__btn,
  .admin-genre,
  .novel-picker {
    transition: none;
  }
}
</style>
