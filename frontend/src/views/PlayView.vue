<script setup lang="ts">
import Hls from 'hls.js'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import {
  getPlayback,
  getSubtitleUrl,
  getVideoStreamUrl,
  getWatchProgress,
  PlaybackUnavailableError,
  saveWatchProgress,
} from '@/api/playback'
import AppIcon from '@/components/AppIcon.vue'
import PlayerIcon from '@/components/PlayerIcon.vue'
import { METADATA_ORDER, formatMetadataLabel, formatMetadataValue } from '@/config/catalog'
import { useAuthStore } from '@/stores/auth'
import type {
  PlaybackEpisode,
  PlaybackPayload,
  PlaybackSubtitleTrack,
  PlaybackVideoSource,
} from '@/types/playback'
import { formatRatingCount, formatScore, resolvePosterUrl, workAltText } from '@/utils/format'

type PageStatus = 'loading' | 'ready' | 'unavailable' | 'error'
type PlayerMenu = 'speed' | 'subtitle' | null

interface SubtitleCue {
  id: string
  kind: string
  start: number
  end: number
  text: string
}

interface StoredProgress {
  positionSeconds: number
  durationSeconds: number
  updatedAt: string
}

const PROGRESS_KEY = 'lunar-sea.watch-progress.v1'
const RESUME_MIN_SECONDS = 15
const RESUME_TAIL_SECONDS = 20
const SPEED_OPTIONS = [0.75, 1, 1.25, 1.5, 2]

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const status = ref<PageStatus>('loading')
const playback = ref<PlaybackPayload | null>(null)
const currentEpisodeId = ref<number | null>(null)
const selectedSubtitleLanguage = ref<string | null>(null)

const playerEl = ref<HTMLElement | null>(null)
const videoEl = ref<HTMLVideoElement | null>(null)

const playing = ref(false)
const currentTime = ref(0)
const duration = ref(0)
const bufferedSeconds = ref(0)
const volume = ref(1)
const muted = ref(false)
const playbackRate = ref(1)
const isBuffering = ref(false)
const videoError = ref('')
const controlsVisible = ref(true)
const isFullscreen = ref(false)
const isTheater = ref(false)
const openMenu = ref<PlayerMenu>(null)
const resumeNotice = ref('')
const subtitleBusy = ref(false)
const showEnded = ref(false)
const autoNextCountdown = ref(0)

const subtitleCues = ref<SubtitleCue[]>([])
const activeSubtitleCues = ref<SubtitleCue[]>([])
const subtitleCache = new Map<number, SubtitleCue[]>()

let loadRequestId = 0
let sourceToken = 0
let hlsInstance: Hls | null = null
let subtitleRequest = 0
let pendingResumeSeconds = 0
let pendingAutoplay = false
let loadedEpisodeId: number | null = null
let lastSavedAt = -Infinity
let lastSavedPosition = -1
let hideTimer = 0
let noticeTimer = 0
let autoNextTimer = 0

const isApiAccount = computed(() => auth.isAuthenticated && auth.mode === 'api')
const work = computed(() => playback.value?.work ?? null)
const episodes = computed(() => playback.value?.episodes ?? [])
const currentEpisode = computed<PlaybackEpisode | null>(
  () => episodes.value.find((episode) => episode.id === currentEpisodeId.value) ?? null,
)
const currentIndex = computed(() =>
  episodes.value.findIndex((episode) => episode.id === currentEpisodeId.value),
)
const nextEpisode = computed(() => episodes.value[currentIndex.value + 1] ?? null)
const currentVideo = computed<PlaybackVideoSource | null>(() => {
  const episode = currentEpisode.value
  if (!episode) return null
  return episode.videos.find((video) => video.defaultSource) ?? episode.videos[0] ?? null
})
const availableSubtitles = computed(() => currentEpisode.value?.subtitles ?? [])
const workTypeLabel = computed(() => {
  switch (work.value?.type) {
    case 'movie':
      return '电影'
    case 'tv':
      return '电视剧'
    case 'novel':
      return '小说'
    default:
      return '番剧'
  }
})
const episodeUnit = computed(() => (work.value?.type === 'tv' ? '集' : '话'))
const episodeCountLabel = computed(() =>
  work.value?.type === 'movie' ? '正片' : `全 ${episodes.value.length} ${episodeUnit.value}`,
)
function episodeLabel(episode?: PlaybackEpisode | null): string {
  if (!episode) return ''
  if (work.value?.type === 'movie') return '正片'
  return `第 ${episode.episodeNumber} ${episodeUnit.value}`
}
const subtitleAside = computed(() => {
  if (!availableSubtitles.value.length) return 'SUB · 无外挂字幕'
  return `SUB · ${availableSubtitles.value.slice(0, 3).map((track) => track.label).join(' / ')}`
})
const playbackTip = computed(() => {
  const video = currentVideo.value
  const media = video
    ? [video.label, video.videoCodec?.toUpperCase(), video.audioCodec?.toUpperCase()].filter(Boolean).join(' · ')
    : '本机片源'
  const labels = availableSubtitles.value.map((track) => track.label)
  return labels.length
    ? `片源来自本机媒体库：${media} 已封装为 MP4；字幕（${labels.join(' / ')}）实时转为 WebVTT。`
    : `片源来自本机媒体库：${media} 已封装为 MP4；该片源暂无外挂字幕。`
})
const currentSubtitleTrack = computed<PlaybackSubtitleTrack | null>(() => {
  const language = selectedSubtitleLanguage.value
  if (!language || language === 'off') return null
  return availableSubtitles.value.find((track) => track.language === language) ?? null
})
const topCues = computed(() => activeSubtitleCues.value.filter((cue) => cue.kind === 'top'))
const noteCues = computed(() => activeSubtitleCues.value.filter((cue) => cue.kind === 'note'))
const mainCues = computed(() =>
  activeSubtitleCues.value.filter((cue) => cue.kind === 'dialogue' || cue.kind === 'song'),
)
const playedPercent = computed(() =>
  duration.value > 0 ? Math.min(100, (currentTime.value / duration.value) * 100) : 0,
)
const bufferedPercent = computed(() =>
  duration.value > 0 ? Math.min(100, (bufferedSeconds.value / duration.value) * 100) : 0,
)
const progressStyle = computed(() => ({
  '--played': `${playedPercent.value}%`,
  '--buffered': `${bufferedPercent.value}%`,
}))
const volumePercent = computed(() => Math.round((muted.value ? 0 : volume.value) * 100))
const volumeStyle = computed(() => ({ '--volume': `${volumePercent.value}%` }))
const infoFacts = computed(() => {
  const current = work.value
  if (!current) return []
  const order = METADATA_ORDER[current.type] ?? []
  const rank = (key: string) => {
    const index = order.indexOf(key)
    return index === -1 ? order.length : index
  }
  return Object.entries(current.metadata ?? {})
    .sort(([left], [right]) => rank(left) - rank(right))
    .map(([key, value]) => ({
      key,
      label: formatMetadataLabel(key),
      value: formatMetadataValue(key, value),
    }))
})

function padEpisode(number: number): string {
  return String(number).padStart(2, '0')
}

function formatTime(value: number): string {
  if (!Number.isFinite(value) || value < 0) return '00:00'
  const total = Math.floor(value)
  const hours = Math.floor(total / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  const seconds = total % 60
  if (hours > 0) {
    return `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
  }
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

function requestedEpisodeNumber(): number | null {
  const raw = route.query.ep
  const value = Array.isArray(raw) ? raw[0] : raw
  const number = Number(value)
  return Number.isInteger(number) && number > 0 ? number : null
}

function genreRoute(slug: string) {
  return { name: 'browse', query: { type: work.value?.type, genre: slug } }
}

function readProgressMap(): Record<string, StoredProgress> {
  try {
    const raw = window.localStorage.getItem(PROGRESS_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw) as unknown
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, StoredProgress>) : {}
  } catch {
    return {}
  }
}

function readLocalProgress(episodeId: number): StoredProgress | null {
  const saved = readProgressMap()[String(episodeId)]
  if (
    !saved ||
    typeof saved.positionSeconds !== 'number' ||
    typeof saved.durationSeconds !== 'number' ||
    !Number.isFinite(saved.positionSeconds)
  ) {
    return null
  }
  return saved
}

function writeLocalProgress(episodeId: number, positionSeconds: number, durationSeconds: number): void {
  try {
    const map = readProgressMap()
    map[String(episodeId)] = {
      positionSeconds,
      durationSeconds,
      updatedAt: new Date().toISOString(),
    }
    window.localStorage.setItem(PROGRESS_KEY, JSON.stringify(map))
  } catch {
    // Progress is a convenience; private mode or a full quota must not break playback.
  }
}

async function findResumePosition(episode: PlaybackEpisode): Promise<number> {
  let saved: Pick<StoredProgress, 'positionSeconds' | 'durationSeconds'> | null = null
  if (isApiAccount.value) {
    try {
      const remote = await getWatchProgress(episode.id)
      saved = remote
        ? {
            positionSeconds: remote.positionSeconds,
            durationSeconds: remote.durationSeconds,
          }
        : null
    } catch {
      saved = readLocalProgress(episode.id)
    }
  } else {
    saved = readLocalProgress(episode.id)
  }
  if (!saved) return 0
  const total = saved.durationSeconds > 0 ? saved.durationSeconds : (episode.durationSeconds ?? 0)
  if (saved.positionSeconds < RESUME_MIN_SECONDS) return 0
  if (total > 0 && saved.positionSeconds >= total - RESUME_TAIL_SECONDS) return 0
  return saved.positionSeconds
}

function persistProgress(force = false): void {
  const video = videoEl.value
  const episode = currentEpisode.value
  if (
    !video ||
    !episode ||
    loadedEpisodeId !== episode.id ||
    !Number.isFinite(video.duration) ||
    video.duration <= 0
  ) {
    return
  }
  const total = Math.round(video.duration)
  const position = Math.max(0, Math.min(Math.round(video.currentTime), total))
  if (position < 1) return
  const now = performance.now()
  if (!force) {
    if (now - lastSavedAt < 5000) return
    if (Math.abs(position - lastSavedPosition) < 2) return
  }
  lastSavedAt = now
  lastSavedPosition = position
  writeLocalProgress(episode.id, position, total)
  if (isApiAccount.value) {
    void saveWatchProgress(episode.id, position, total).catch(() => {
      // Saving progress is best effort; the next tick or pause retries it.
    })
  }
}

function ensureSubtitleForEpisode(episode: PlaybackEpisode): void {
  const current = selectedSubtitleLanguage.value
  if (current === null) {
    selectedSubtitleLanguage.value =
      episode.subtitles.find((track) => track.defaultTrack)?.language ??
      episode.subtitles[0]?.language ??
      'off'
    return
  }
  if (current !== 'off' && !episode.subtitles.some((track) => track.language === current)) {
    selectedSubtitleLanguage.value =
      episode.subtitles.find((track) => track.defaultTrack)?.language ??
      episode.subtitles[0]?.language ??
      'off'
  }
}

function chooseSubtitle(language: string): void {
  selectedSubtitleLanguage.value = language
  openMenu.value = null
}

function setPlaybackRate(rate: number): void {
  playbackRate.value = rate
  if (videoEl.value) videoEl.value.playbackRate = rate
  openMenu.value = null
}

function toggleMenu(menu: Exclude<PlayerMenu, null>): void {
  openMenu.value = openMenu.value === menu ? null : menu
  if (openMenu.value) wakeControls()
}

function wakeControls(): void {
  controlsVisible.value = true
  clearHideTimer()
  if (playing.value && !openMenu.value) {
    hideTimer = window.setTimeout(() => {
      controlsVisible.value = false
    }, 2800)
  }
}

function clearHideTimer(): void {
  if (hideTimer) {
    window.clearTimeout(hideTimer)
    hideTimer = 0
  }
}

function onPlayerPointerLeave(): void {
  if (!playing.value || openMenu.value) return
  clearHideTimer()
  hideTimer = window.setTimeout(() => {
    controlsVisible.value = false
  }, 900)
}

function showResumeNotice(seconds: number): void {
  resumeNotice.value = `已定位到上次观看 ${formatTime(seconds)}`
  if (noticeTimer) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    resumeNotice.value = ''
  }, 4200)
}

function clearResumeNotice(): void {
  if (noticeTimer) {
    window.clearTimeout(noticeTimer)
    noticeTimer = 0
  }
  resumeNotice.value = ''
}

function stopAutoNext(): void {
  if (autoNextTimer) {
    window.clearInterval(autoNextTimer)
    autoNextTimer = 0
  }
  autoNextCountdown.value = 0
}

function startAutoNext(): void {
  stopAutoNext()
  if (!nextEpisode.value) return
  autoNextCountdown.value = 5
  autoNextTimer = window.setInterval(() => {
    autoNextCountdown.value -= 1
    if (autoNextCountdown.value <= 0) {
      stopAutoNext()
      goNext()
    }
  }, 1000)
}

function updateActiveCues(): void {
  const time = videoEl.value?.currentTime ?? currentTime.value
  activeSubtitleCues.value = subtitleCues.value.filter((cue) => time >= cue.start && time < cue.end)
}

function parseVtt(raw: string): SubtitleCue[] {
  const cues: SubtitleCue[] = []
  const normalized = raw.replace(/^\uFEFF/, '').replace(/\r\n/g, '\n')
  for (const block of normalized.split(/\n{2,}/)) {
    const lines = block.split('\n')
    const timingIndex = lines.findIndex((line) => line.includes('-->'))
    if (timingIndex < 0) continue
    const [left, right] = lines[timingIndex].split('-->')
    const start = parseVttTime(left.trim().split(/\s+/)[0] ?? '')
    const end = parseVttTime(right.trim().split(/\s+/)[0] ?? '')
    if (start === null || end === null || end <= start) continue
    const identifier = timingIndex > 0 ? lines[0].trim() : ''
    const kind = identifier.includes('-') ? identifier.split('-')[0] : 'dialogue'
    const text = decodeVttText(lines.slice(timingIndex + 1).join('\n').trim())
    if (text) cues.push({ id: identifier || `${kind}-${cues.length + 1}`, kind, start, end, text })
  }
  return cues
}

function parseVttTime(token: string): number | null {
  const match = /^(?:(\d+):)?(\d{2}):(\d{2})\.(\d{3})$/.exec(token)
  if (!match) return null
  return (
    Number(match[1] ?? 0) * 3600 + Number(match[2]) * 60 + Number(match[3]) + Number(match[4]) / 1000
  )
}

function decodeVttText(text: string): string {
  return text
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
}

function destroyHls(): void {
  if (hlsInstance) {
    hlsInstance.destroy()
    hlsInstance = null
  }
}

function isHlsSource(url: string, mimeType?: string | null): boolean {
  const mime = (mimeType ?? '').toLowerCase()
  if (mime.includes('mpegurl') || mime.includes('m3u8')) return true
  const pathPart = url.split('?', 1)[0]?.toLowerCase() ?? ''
  return pathPart.endsWith('.m3u8')
}

function resetPlaybackUi(): void {
  playing.value = false
  currentTime.value = 0
  duration.value = 0
  bufferedSeconds.value = 0
  isBuffering.value = true
  videoError.value = ''
  showEnded.value = false
  activeSubtitleCues.value = []
  resumeNotice.value = ''
  stopAutoNext()
  clearResumeNotice()
}

async function loadEpisodeSource(episode: PlaybackEpisode, autoplay: boolean): Promise<void> {
  const token = ++sourceToken
  loadedEpisodeId = null
  ensureSubtitleForEpisode(episode)
  resetPlaybackUi()
  openMenu.value = null
  pendingResumeSeconds = 0
  pendingAutoplay = autoplay
  lastSavedAt = -Infinity
  lastSavedPosition = -1

  const video = videoEl.value
  if (!video) return
  const source = currentVideo.value
  if (!source) {
    isBuffering.value = false
    videoError.value = '这一集还没有可用的片源。'
    return
  }
  video.pause()
  destroyHls()
  video.removeAttribute('src')
  const resumeAt = await findResumePosition(episode)
  if (token !== sourceToken) return
  pendingResumeSeconds = resumeAt
  const streamUrl = source.streamUrl || getVideoStreamUrl(source.id)
  video.playbackRate = playbackRate.value
  video.volume = volume.value
  video.muted = muted.value

  if (isHlsSource(streamUrl, source.mimeType)) {
    if (Hls.isSupported()) {
      const hls = new Hls({
        enableWorker: true,
        maxBufferLength: 18,
        maxMaxBufferLength: 30,
        maxBufferSize: 30 * 1000 * 1000,
        startPosition: resumeAt > 0 ? resumeAt : -1,
      })
      hlsInstance = hls
      let recoveredNetwork = false
      let recoveredMedia = false
      hls.on(Hls.Events.ERROR, (_event, data) => {
        if (!data.fatal || token !== sourceToken) return
        if (data.type === Hls.ErrorTypes.NETWORK_ERROR && !recoveredNetwork) {
          recoveredNetwork = true
          hls.startLoad()
          return
        }
        if (data.type === Hls.ErrorTypes.MEDIA_ERROR && !recoveredMedia) {
          recoveredMedia = true
          hls.recoverMediaError()
          return
        }
        destroyHls()
        isBuffering.value = false
        playing.value = false
        videoError.value =
          data.response?.code === 404
            ? '视频切片尚未同步到云端，请稍后再试。'
            : 'HLS 视频流加载失败，请检查网络后重试。'
      })
      hls.loadSource(streamUrl)
      hls.attachMedia(video)
    } else if (video.canPlayType('application/vnd.apple.mpegurl')) {
      video.src = streamUrl
      video.load()
    } else {
      isBuffering.value = false
      videoError.value = '当前浏览器不支持 HLS 视频播放，请更换新版 Chrome、Edge 或 Safari。'
      return
    }
  } else {
    video.src = streamUrl
    video.load()
  }
  updateActiveCues()
}

async function activateEpisode(
  episode: PlaybackEpisode,
  autoplay: boolean,
  syncQuery: boolean,
): Promise<void> {
  persistProgress(true)
  loadedEpisodeId = null
  currentEpisodeId.value = episode.id
  openMenu.value = null
  showEnded.value = false
  stopAutoNext()
  if (syncQuery) {
    void router.replace({ query: { ...route.query, ep: String(episode.episodeNumber) } })
  }
  await nextTick()
  if (currentEpisodeId.value !== episode.id) return
  await loadEpisodeSource(episode, autoplay)
}

async function selectEpisode(episode: PlaybackEpisode, autoplay: boolean): Promise<void> {
  if (episode.id === currentEpisodeId.value) return
  await activateEpisode(episode, autoplay, true)
}

function chooseEpisode(episode: PlaybackEpisode): void {
  void selectEpisode(episode, true)
}

function goNext(): void {
  const next = nextEpisode.value
  if (!next) return
  stopAutoNext()
  showEnded.value = false
  void selectEpisode(next, true)
}

function replayCurrent(): void {
  stopAutoNext()
  showEnded.value = false
  const video = videoEl.value
  if (!video) return
  video.currentTime = 0
  void video.play().catch(() => {
    // The big play button remains available when the browser rejects autoplay.
  })
}

function cancelAutoNext(): void {
  stopAutoNext()
  showEnded.value = false
}

function togglePlay(): void {
  const video = videoEl.value
  if (!video || videoError.value) return
  if (video.paused) {
    if (video.ended) video.currentTime = 0
    void video.play().catch(() => {
      // Autoplay can be rejected; the big play button stays available.
    })
  } else {
    video.pause()
  }
}

function onSurfaceClick(): void {
  if (openMenu.value) {
    openMenu.value = null
    return
  }
  togglePlay()
  playerEl.value?.focus({ preventScroll: true })
}

function onPlayerKeydown(event: KeyboardEvent): void {
  const target = event.target as HTMLElement | null
  if (target?.closest('input, textarea, select, button, a, [contenteditable="true"]')) return
  const video = videoEl.value
  if (!video) return
  switch (event.key) {
    case ' ':
    case 'k':
      togglePlay()
      event.preventDefault()
      break
    case 'ArrowLeft':
      seekBy(-5)
      event.preventDefault()
      break
    case 'ArrowRight':
      seekBy(5)
      event.preventDefault()
      break
    case 'ArrowUp':
      adjustVolume(0.05)
      event.preventDefault()
      break
    case 'ArrowDown':
      adjustVolume(-0.05)
      event.preventDefault()
      break
    case 'm':
      toggleMuted()
      break
    case 'f':
      toggleFullscreen()
      event.preventDefault()
      break
    default:
      break
  }
}

function seekBy(delta: number): void {
  const video = videoEl.value
  if (!video || !Number.isFinite(video.duration)) return
  video.currentTime = Math.max(0, Math.min(video.duration, video.currentTime + delta))
  wakeControls()
}

function seekTo(seconds: number): void {
  const video = videoEl.value
  if (!video || !Number.isFinite(video.duration)) return
  video.currentTime = Math.max(0, Math.min(video.duration, seconds))
}

function adjustVolume(delta: number): void {
  const video = videoEl.value
  if (!video) return
  const next = Math.max(0, Math.min(1, video.volume + delta))
  video.volume = next
  video.muted = next === 0
  wakeControls()
}

function toggleMuted(): void {
  const video = videoEl.value
  if (!video) return
  video.muted = !video.muted
  if (!video.muted && video.volume === 0) video.volume = 0.5
  wakeControls()
}

function toggleFullscreen(): void {
  const element = playerEl.value
  if (!element) return
  if (document.fullscreenElement === element) {
    void document.exitFullscreen().catch(() => {})
  } else {
    void element.requestFullscreen().catch(() => {})
  }
}

function onFullscreenChange(): void {
  isFullscreen.value = document.fullscreenElement === playerEl.value
  if (isFullscreen.value) wakeControls()
}

function toggleTheater(): void {
  isTheater.value = !isTheater.value
  wakeControls()
}

function onVolumeInput(event: Event): void {
  const input = event.target as HTMLInputElement
  const next = Math.max(0, Math.min(1, Number(input.value)))
  const video = videoEl.value
  if (!video) return
  video.volume = next
  video.muted = next === 0
  wakeControls()
}

function onSeekInput(event: Event): void {
  const input = event.target as HTMLInputElement
  seekTo(Number(input.value))
}

function onLoadedData(): void {
  isBuffering.value = false
}

function onLoadedMetadata(): void {
  const video = videoEl.value
  if (!video) return
  loadedEpisodeId = currentEpisodeId.value
  duration.value = Number.isFinite(video.duration) ? video.duration : 0
  video.playbackRate = playbackRate.value
  video.volume = volume.value
  video.muted = muted.value
  const resumeAt = pendingResumeSeconds
  pendingResumeSeconds = 0
  if (resumeAt > RESUME_MIN_SECONDS && resumeAt < video.duration - RESUME_TAIL_SECONDS) {
    video.currentTime = resumeAt
    showResumeNotice(resumeAt)
  }
  currentTime.value = video.currentTime
  if (pendingAutoplay) {
    pendingAutoplay = false
    void video.play().catch(() => {
      // If autoplay is rejected, the big play button is still usable.
    })
  }
}

function onPlay(): void {
  playing.value = true
  showEnded.value = false
  wakeControls()
}

function onPlaying(): void {
  isBuffering.value = false
  playing.value = true
}

function onPause(): void {
  playing.value = false
  controlsVisible.value = true
  clearHideTimer()
  persistProgress(true)
}

function onWaiting(): void {
  isBuffering.value = true
}

function onTimeUpdate(): void {
  const video = videoEl.value
  if (!video) return
  currentTime.value = video.currentTime
  updateActiveCues()
  persistProgress(false)
}

function onBufferedUpdate(): void {
  const video = videoEl.value
  if (!video) return
  let end = 0
  for (let index = 0; index < video.buffered.length; index += 1) {
    end = Math.max(end, video.buffered.end(index))
  }
  bufferedSeconds.value = end
}

function onSeeked(): void {
  const video = videoEl.value
  if (video) currentTime.value = video.currentTime
  updateActiveCues()
  persistProgress(true)
}

function onVolumeChange(): void {
  const video = videoEl.value
  if (!video) return
  volume.value = video.volume
  muted.value = video.muted
}

function onEnded(): void {
  isBuffering.value = false
  playing.value = false
  controlsVisible.value = true
  persistProgress(true)
  showEnded.value = true
  startAutoNext()
}

function onVideoError(): void {
  isBuffering.value = false
  playing.value = false
  const code = videoEl.value?.error?.code
  if (code === 2) {
    videoError.value = '视频加载失败，请确认后端和本地媒体文件正常后重试。'
  } else if (code === 3) {
    videoError.value = '视频解码失败，当前浏览器可能不支持这个片源的编码。'
  } else if (code === 4) {
    videoError.value = '当前浏览器无法播放这个视频。若片源为 HEVC / 10-bit，请尝试最新版 Chrome 或 Edge。'
  } else {
    videoError.value = '视频播放遇到问题，请重试。'
  }
}

function retrySourceLoad(): void {
  if (currentEpisode.value) void loadEpisodeSource(currentEpisode.value, false)
}

function retryPage(): void {
  const slug = route.params.slug
  if (typeof slug === 'string') void load(slug)
}

async function load(slug: string): Promise<void> {
  const requestId = ++loadRequestId
  sourceToken += 1
  loadedEpisodeId = null
  clearHideTimer()
  clearResumeNotice()
  stopAutoNext()
  showEnded.value = false
  playback.value = null
  currentEpisodeId.value = null
  selectedSubtitleLanguage.value = null
  subtitleCues.value = []
  activeSubtitleCues.value = []
  subtitleBusy.value = false
  videoError.value = ''
  openMenu.value = null
  playing.value = false
  currentTime.value = 0
  duration.value = 0
  bufferedSeconds.value = 0
  isBuffering.value = false
  autoNextCountdown.value = 0
  status.value = 'loading'
  try {
    const data = await getPlayback(slug)
    if (requestId !== loadRequestId) return
    if (!data.episodes.length) {
      status.value = 'unavailable'
      return
    }
    playback.value = data
    const wanted = requestedEpisodeNumber()
    const initial =
      data.episodes.find((episode) => episode.episodeNumber === wanted) ??
      data.episodes.find((episode) => episode.videos.length > 0) ??
      data.episodes[0]
    currentEpisodeId.value = initial.id
    ensureSubtitleForEpisode(initial)
    status.value = 'ready'
    if (wanted !== initial.episodeNumber) {
      void router.replace({ query: { ...route.query, ep: String(initial.episodeNumber) } })
    }
    await nextTick()
    if (requestId !== loadRequestId) return
    await loadEpisodeSource(initial, false)
  } catch (error) {
    if (requestId !== loadRequestId) return
    status.value = error instanceof PlaybackUnavailableError ? 'unavailable' : 'error'
  }
}

watch(
  () => route.params.slug,
  (slug) => {
    const value = Array.isArray(slug) ? slug[0] : slug
    if (value) void load(value)
  },
  { immediate: true },
)

watch(
  () => route.query.ep,
  () => {
    if (status.value !== 'ready' || !playback.value) return
    const number = requestedEpisodeNumber()
    if (number === null) return
    const episode = playback.value.episodes.find((item) => item.episodeNumber === number)
    if (!episode || episode.id === currentEpisodeId.value) return
    void activateEpisode(episode, false, false)
  },
)

watch(currentSubtitleTrack, async (track) => {
  const request = ++subtitleRequest
  if (!track) {
    subtitleCues.value = []
    activeSubtitleCues.value = []
    subtitleBusy.value = false
    return
  }
  subtitleCues.value = []
  activeSubtitleCues.value = []
  subtitleBusy.value = true
  try {
    let cues = subtitleCache.get(track.id)
    if (!cues) {
      const response = await fetch(getSubtitleUrl(track.id))
      if (!response.ok) throw new Error('subtitle request failed')
      cues = parseVtt(await response.text())
      subtitleCache.set(track.id, cues)
    }
    if (request !== subtitleRequest) return
    subtitleCues.value = cues
    updateActiveCues()
  } catch {
    if (request === subtitleRequest) {
      subtitleCues.value = []
      activeSubtitleCues.value = []
    }
  } finally {
    if (request === subtitleRequest) subtitleBusy.value = false
  }
})

watch([playing, openMenu], ([isPlaying, menu]) => {
  if (!isPlaying || menu) {
    controlsVisible.value = true
    clearHideTimer()
  } else {
    wakeControls()
  }
})

watch(
  [work, currentEpisode],
  ([currentWork, episode]) => {
    if (currentWork && episode) {
      document.title = currentWork.type === 'movie'
        ? `${currentWork.title} · 月海 Lunar Sea`
        : `${currentWork.title} · ${episodeLabel(episode)} · 月海 Lunar Sea`
    }
  },
  { immediate: true },
)

function onDocumentClick(): void {
  if (openMenu.value) openMenu.value = null
}

function onVisibilityChange(): void {
  if (document.hidden) persistProgress(true)
}

function onBeforeUnload(): void {
  persistProgress(true)
}

onMounted(() => {
  document.addEventListener('click', onDocumentClick)
  document.addEventListener('fullscreenchange', onFullscreenChange)
  document.addEventListener('visibilitychange', onVisibilityChange)
  window.addEventListener('beforeunload', onBeforeUnload)
})

onBeforeUnmount(() => {
  persistProgress(true)
  destroyHls()
  clearHideTimer()
  clearResumeNotice()
  stopAutoNext()
  sourceToken += 1
  subtitleRequest += 1
  document.removeEventListener('click', onDocumentClick)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  document.removeEventListener('visibilitychange', onVisibilityChange)
  window.removeEventListener('beforeunload', onBeforeUnload)
})
</script>

<template>
  <div class="watch" :class="{ 'watch--theater': isTheater }">
    <div class="watch__top container">
      <nav class="watch__crumbs" aria-label="面包屑导航">
        <RouterLink to="/">首页</RouterLink>
        <span aria-hidden="true">/</span>
        <RouterLink :to="{ name: 'browse', query: { type: work?.type ?? 'anime' } }">{{ workTypeLabel }}</RouterLink>
        <template v-if="work">
          <span aria-hidden="true">/</span>
          <RouterLink :to="{ name: 'work-detail', params: { slug: work.slug } }">
            {{ work.title }}
          </RouterLink>
        </template>
        <template v-if="currentEpisode">
          <span aria-hidden="true">/</span>
          <span class="watch__crumb-current" aria-current="page">{{ episodeLabel(currentEpisode) }}</span>
        </template>
      </nav>
    </div>

    <div v-if="status === 'loading'" class="container watch-loading" role="status" aria-live="polite">
      <div class="watch-loading__layout" aria-hidden="true">
        <div>
          <div class="skeleton watch-loading__player"></div>
          <div class="skeleton watch-loading__line watch-loading__line--title"></div>
          <div class="skeleton watch-loading__line watch-loading__line--sub"></div>
          <div class="skeleton watch-loading__line"></div>
        </div>
        <div class="skeleton watch-loading__side"></div>
      </div>
      <span class="visually-hidden">正在准备播放…</span>
    </div>

    <div v-else-if="status === 'unavailable' || status === 'error'" class="container watch-state" role="alert">
      <div class="watch-state__card">
        <span class="watch-state__kicker">NO SIGNAL</span>
        <h1>{{ status === 'unavailable' ? '这一段潮水还没带上片源。' : '播放信息没能加载出来。' }}</h1>
        <p>
          {{
            status === 'unavailable'
              ? '这部作品暂时没有可播放的内容。可以回到作品详情看看，或回首页换一部。'
              : '请确认后端服务和本地媒体目录已经启动，然后再试一次。'
          }}
        </p>
        <div class="watch-state__actions">
          <button v-if="status === 'error'" type="button" class="btn btn--primary" @click="retryPage">
            重新加载
            <AppIcon name="arrow-right" :size="16" />
          </button>
          <RouterLink
            v-if="status === 'unavailable'"
            class="btn btn--primary"
            :to="{ name: 'work-detail', params: { slug: String(route.params.slug) } }"
          >
            作品详情
            <AppIcon name="arrow-right" :size="16" />
          </RouterLink>
          <RouterLink class="btn btn--ghost" to="/">回到首页</RouterLink>
        </div>
      </div>
    </div>

    <div v-else-if="playback && work && currentEpisode" class="container watch__layout">
      <main class="watch__main">
        <div
          ref="playerEl"
          class="player"
          tabindex="0"
          @click="onSurfaceClick"
          @pointermove="wakeControls"
          @pointerleave="onPlayerPointerLeave"
          @keydown="onPlayerKeydown"
          @focusin="wakeControls"
        >
          <video
            ref="videoEl"
            class="player__video"
            playsinline
            preload="metadata"
            :poster="currentEpisode.thumbnailUrl ?? undefined"
            @loadedmetadata="onLoadedMetadata"
            @loadeddata="onLoadedData"
            @canplay="onLoadedData"
            @play="onPlay"
            @pause="onPause"
            @playing="onPlaying"
            @waiting="onWaiting"
            @timeupdate="onTimeUpdate"
            @progress="onBufferedUpdate"
            @seeked="onSeeked"
            @ended="onEnded"
            @error="onVideoError"
            @volumechange="onVolumeChange"
          ></video>

          <div class="player__subs" aria-live="off">
            <div v-if="topCues.length" class="player__subs-top">
              <p v-for="cue in topCues" :key="cue.id" class="player__cue player__cue--top">{{ cue.text }}</p>
            </div>
            <div v-if="noteCues.length || mainCues.length" class="player__subs-bottom">
              <p v-for="cue in noteCues" :key="cue.id" class="player__cue player__cue--note">{{ cue.text }}</p>
              <p
                v-for="cue in mainCues"
                :key="cue.id"
                class="player__cue"
                :class="{ 'player__cue--song': cue.kind === 'song' }"
              >
                {{ cue.text }}
              </p>
            </div>
          </div>

          <div class="player__topline" :class="{ 'is-hidden': !controlsVisible && playing && !openMenu }">
            <span class="player__top-index">EP {{ padEpisode(currentEpisode.episodeNumber) }}</span>
            <span class="player__top-title">{{ currentEpisode.title }}</span>
            <span v-if="currentVideo" class="player__top-source">{{ currentVideo.label }}</span>
          </div>

          <div v-if="!playing && !isBuffering && !videoError && !showEnded" class="player__big-play">
            <button type="button" aria-label="播放视频" @click.stop="togglePlay">
              <PlayerIcon name="play" :size="34" />
            </button>
          </div>

          <div v-if="isBuffering && !videoError" class="player__spinner" role="status">
            <span class="player__spinner-ring" aria-hidden="true"></span>
            <span class="visually-hidden">视频加载中…</span>
          </div>

          <p v-if="subtitleBusy" class="player__sub-busy" role="status">字幕加载中…</p>

          <div v-if="videoError" class="player__error" role="alert" @click.stop>
            <span class="player__error-kicker">PLAYBACK ERROR</span>
            <p>{{ videoError }}</p>
            <button type="button" class="player__error-btn" @click="retrySourceLoad">重新加载</button>
          </div>

          <div v-if="showEnded" class="player__ended" @click.stop>
            <template v-if="nextEpisode">
              <span class="player__ended-kicker">UP NEXT</span>
              <p class="player__ended-text">
                即将播放 · {{ episodeLabel(nextEpisode) }}
                <span>「{{ nextEpisode.title }}」</span>
              </p>
              <div class="player__ended-actions">
                <button type="button" class="player__ended-primary" @click="goNext">立即播放</button>
                <button type="button" class="player__ended-ghost" @click="cancelAutoNext">
                  {{ autoNextCountdown > 0 ? `${autoNextCountdown} 秒后自动播放 · 取消` : '取消自动连播' }}
                </button>
              </div>
            </template>
            <template v-else>
              <span class="player__ended-kicker">THE END</span>
              <p class="player__ended-text">
                {{ work.type === 'movie' ? '影片已经播放完毕。' : `${episodeCountLabel}已经播放完毕。` }}
              </p>
              <div class="player__ended-actions">
                <button type="button" class="player__ended-primary" @click="replayCurrent">
                  {{ work.type === 'movie' ? '重播影片' : '重播本集' }}
                </button>
                <RouterLink
                  class="player__ended-ghost"
                  :to="{ name: 'work-detail', params: { slug: work.slug } }"
                >
                  回到作品详情
                </RouterLink>
              </div>
            </template>
          </div>

          <p v-if="resumeNotice" class="player__notice" role="status">{{ resumeNotice }}</p>

          <div
            class="player__controls"
            :class="{ 'is-hidden': !controlsVisible && playing && !openMenu }"
            @click.stop
          >
            <input
              class="player__progress"
              type="range"
              min="0"
              :max="Math.max(1, duration)"
              step="0.5"
              :value="currentTime"
              :style="progressStyle"
              :disabled="!duration"
              aria-label="播放进度"
              :aria-valuetext="`${formatTime(currentTime)} / ${formatTime(duration)}`"
              @input="onSeekInput"
            />
            <div class="player__bar">
              <button
                type="button"
                class="player__icon-btn"
                :aria-label="playing ? '暂停' : '播放'"
                @click="togglePlay"
              >
                <PlayerIcon :name="playing ? 'pause' : 'play'" :size="23" />
              </button>
              <button
                type="button"
                class="player__icon-btn player__icon-btn--next"
                :disabled="!nextEpisode"
                aria-label="下一个视频"
                @click="goNext"
              >
                <PlayerIcon name="next" :size="19" />
              </button>
              <span class="player__time">
                <span>{{ formatTime(currentTime) }}</span>
                <span class="player__time-sep"> / </span>
                <span class="player__time-total">{{ formatTime(duration) }}</span>
              </span>
              <span class="player__spacer"></span>
              <div class="player__volume">
                <button
                  type="button"
                  class="player__icon-btn"
                  :aria-label="muted || volume === 0 ? '取消静音' : '静音'"
                  @click="toggleMuted"
                >
                  <PlayerIcon :name="muted || volume === 0 ? 'muted' : 'volume'" :size="20" />
                </button>
                <input
                  class="player__volume-slider"
                  type="range"
                  min="0"
                  max="1"
                  step="0.01"
                  :value="muted ? 0 : volume"
                  :style="volumeStyle"
                  aria-label="音量"
                  @input="onVolumeInput"
                />
              </div>
              <button
                type="button"
                class="player__pill"
                :aria-label="`播放倍速 ${playbackRate}x`"
                aria-haspopup="menu"
                :aria-expanded="openMenu === 'speed'"
                @click.stop="toggleMenu('speed')"
              >
                {{ playbackRate }}x
              </button>
              <button
                type="button"
                class="player__pill"
                aria-label="选择字幕"
                aria-haspopup="menu"
                :aria-expanded="openMenu === 'subtitle'"
                @click.stop="toggleMenu('subtitle')"
              >
                字幕
              </button>
              <button
                type="button"
                class="player__pill player__pill--theater"
                :class="{ 'is-on': isTheater }"
                :aria-pressed="isTheater"
                @click="toggleTheater"
              >
                宽屏
              </button>
              <button
                type="button"
                class="player__icon-btn"
                :aria-label="isFullscreen ? '退出全屏' : '全屏'"
                @click="toggleFullscreen"
              >
                <PlayerIcon :name="isFullscreen ? 'exit-fullscreen' : 'fullscreen'" :size="19" />
              </button>
            </div>
          </div>

          <div v-if="openMenu" class="player__menu" role="menu" @click.stop>
            <template v-if="openMenu === 'speed'">
              <p class="player__menu-label">播放倍速</p>
              <button
                v-for="rate in SPEED_OPTIONS"
                :key="rate"
                type="button"
                role="menuitemradio"
                :aria-checked="playbackRate === rate"
                class="player__menu-item"
                :class="{ 'is-active': playbackRate === rate }"
                @click="setPlaybackRate(rate)"
              >
                <span>{{ rate }}x</span>
                <PlayerIcon v-if="playbackRate === rate" name="check" :size="15" />
              </button>
            </template>
            <template v-else>
              <p class="player__menu-label">字幕</p>
              <button
                type="button"
                role="menuitemradio"
                :aria-checked="selectedSubtitleLanguage === 'off' || !currentSubtitleTrack"
                class="player__menu-item"
                :class="{ 'is-active': selectedSubtitleLanguage === 'off' || !currentSubtitleTrack }"
                @click="chooseSubtitle('off')"
              >
                <span>关闭</span>
                <PlayerIcon
                  v-if="selectedSubtitleLanguage === 'off' || !currentSubtitleTrack"
                  name="check"
                  :size="15"
                />
              </button>
              <button
                v-for="track in availableSubtitles"
                :key="track.id"
                type="button"
                role="menuitemradio"
                :aria-checked="selectedSubtitleLanguage === track.language"
                class="player__menu-item"
                :class="{ 'is-active': selectedSubtitleLanguage === track.language }"
                @click="chooseSubtitle(track.language)"
              >
                <span>{{ track.label }}</span>
                <PlayerIcon
                  v-if="selectedSubtitleLanguage === track.language"
                  name="check"
                  :size="15"
                />
              </button>
              <p v-if="!availableSubtitles.length" class="player__menu-empty">暂无可选字幕</p>
            </template>
          </div>
        </div>

        <header class="watch__header">
          <div class="watch__heading">
            <span class="watch__eyebrow">Local screening · {{ workTypeLabel }}</span>
            <h1>{{ currentEpisode.title }}</h1>
            <p class="watch__sub">
              <RouterLink :to="{ name: 'work-detail', params: { slug: work.slug } }">
                {{ work.title }}
              </RouterLink>
              <span class="watch__sub-dot" aria-hidden="true">·</span>
              <span>{{ episodeLabel(currentEpisode) }}</span>
              <template v-if="currentEpisode.airDate">
                <span class="watch__sub-dot" aria-hidden="true">·</span>
                <span>{{ currentEpisode.airDate }}</span>
              </template>
            </p>
          </div>
          <div class="watch__actions">
            <RouterLink
              class="watch__link-btn"
              :to="{ name: 'work-detail', params: { slug: work.slug } }"
            >
              <AppIcon name="arrow-left" :size="15" />
              作品详情
            </RouterLink>
            <button type="button" class="watch__link-btn" :disabled="!nextEpisode" @click="goNext">
              {{ work.type === 'tv' ? '下一集' : '下一话' }}
              <AppIcon name="arrow-right" :size="15" />
            </button>
          </div>
        </header>

        <div class="watch__meta">
          <span class="watch__badge">{{ episodeCountLabel }}</span>
          <span class="watch__rating">
            <AppIcon name="star" :size="13" />
            {{ formatScore(work.rating) }}
          </span>
          <span class="watch__meta-soft">{{ formatRatingCount(work.ratingCount) }}</span>
          <span class="watch__dot" aria-hidden="true"></span>
          <span class="watch__meta-soft">
            {{ currentVideo?.label ?? '1080P' }} · {{ currentVideo?.videoCodec?.toUpperCase() ?? 'MP4' }} ·
            {{ currentVideo?.audioCodec?.toUpperCase() ?? 'AAC' }}
          </span>
        </div>

        <div class="watch-tabs">
          <span class="watch-tab is-active" role="tab" aria-selected="true">简介</span>
          <span class="watch-tab__aside">{{ subtitleAside }}</span>
        </div>

        <div class="watch__intro">
          <p class="watch__summary">{{ currentEpisode.synopsis || work.summary }}</p>
          <div v-if="work.genres.length" class="watch__genres" aria-label="题材">
            <RouterLink
              v-for="genre in work.genres"
              :key="genre.slug"
              class="watch__genre"
              :to="genreRoute(genre.slug)"
            >
              {{ genre.name }}
            </RouterLink>
          </div>
          <p class="watch__tip">
            <AppIcon name="spark" :size="14" />
            {{ playbackTip }}
          </p>
        </div>
      </main>

      <aside class="watch__side" aria-label="选集与作品信息">
        <section class="watch-panel" aria-labelledby="episodes-title">
          <header class="watch-panel__head">
            <h2 id="episodes-title" class="watch-panel__title">
              选集
              <span class="watch-panel__tab">正片</span>
            </h2>
            <span class="watch-panel__count">{{ episodeCountLabel }}</span>
          </header>
          <div class="episode-list">
            <button
              v-for="episode in episodes"
              :key="episode.id"
              type="button"
              class="episode-item"
              :class="{ 'is-active': episode.id === currentEpisodeId }"
              :aria-current="episode.id === currentEpisodeId ? 'true' : undefined"
              @click="chooseEpisode(episode)"
            >
              <span class="episode-item__thumb">
                <img
                  v-if="episode.thumbnailUrl"
                  :src="episode.thumbnailUrl"
                  alt=""
                  width="640"
                  height="360"
                  loading="lazy"
                />
                <span class="episode-item__num">{{ padEpisode(episode.episodeNumber) }}</span>
                <span v-if="episode.id === currentEpisodeId" class="episode-item__playing">正在播放</span>
              </span>
              <span class="episode-item__copy">
                <span class="episode-item__title">{{ episode.title }}</span>
                <span class="episode-item__meta">
                  {{ episodeLabel(episode) }}
                  <template v-if="episode.durationSeconds"> · {{ formatTime(episode.durationSeconds) }}</template>
                </span>
              </span>
            </button>
          </div>
        </section>

        <section class="watch-panel watch-info" aria-labelledby="work-info-title">
          <header class="watch-panel__head">
            <h2 id="work-info-title" class="watch-panel__title">作品信息</h2>
          </header>
          <div class="watch-info__body">
            <div class="watch-info__top">
              <img
                class="watch-info__poster"
                :src="resolvePosterUrl(work.coverUrl)"
                :alt="workAltText(work.title)"
                loading="lazy"
              />
              <div>
                <p class="watch-info__kicker">{{ work.originalTitle }}</p>
                <h3 class="watch-info__name">{{ work.title }}</h3>
                <p class="watch-info__creator">{{ work.creator }} · {{ work.region }} · {{ work.releaseYear }}</p>
              </div>
            </div>
            <dl v-if="infoFacts.length" class="watch-info__facts">
              <template v-for="fact in infoFacts" :key="fact.key">
                <dt>{{ fact.label }}</dt>
                <dd>{{ fact.value }}</dd>
              </template>
            </dl>
          </div>
        </section>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.watch {
  --player-accent: #4b9bff;
  position: relative;
  min-height: 70vh;
  padding-bottom: var(--section-gap);
  background:
    linear-gradient(180deg, #eef3fc 0, #f6f7f9 260px, transparent 560px);
}

.watch__top {
  padding-top: 16px;
}

.watch__crumbs {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  color: var(--paper-faint);
  font-size: 11px;
  line-height: 1.6;
}

.watch__crumbs a {
  color: var(--paper-muted);
  transition: color var(--duration-fast) var(--ease-soft);
}

.watch__crumbs a:hover {
  color: var(--accent);
}

.watch__crumbs > span[aria-hidden='true'] {
  opacity: 0.45;
}

.watch__crumb-current {
  color: var(--paper-soft);
}

.watch__layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 28px;
  align-items: start;
  padding-top: 16px;
}

.watch__main {
  min-width: 0;
}

.watch__side {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
}

.watch--theater .watch__layout {
  grid-template-columns: minmax(0, 1fr);
}

.watch--theater .watch__side {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr);
  align-items: start;
}

/* ============================== player ============================== */

.player {
  position: relative;
  isolation: isolate;
  overflow: hidden;
  aspect-ratio: 16 / 9;
  border-radius: 12px;
  outline: none;
  color: #ffffff;
  background: #06080c;
  box-shadow: 0 20px 54px rgba(17, 36, 76, 0.2);
  user-select: none;
}

.player:fullscreen {
  width: 100%;
  height: 100%;
  aspect-ratio: auto;
  border-radius: 0;
}

.player:focus-visible {
  outline: 3px solid rgba(75, 155, 255, 0.72);
  outline-offset: 3px;
}

.player__video {
  display: block;
  width: 100%;
  height: 100%;
  background: #000000;
  object-fit: contain;
}

.player__topline {
  position: absolute;
  z-index: 2;
  top: 0;
  right: 0;
  left: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 20px 38px;
  pointer-events: none;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0.58), transparent);
  font-size: 12px;
  transition: opacity 220ms ease;
}

.player__topline.is-hidden,
.player__controls.is-hidden {
  opacity: 0;
  pointer-events: none;
}

.player__top-index {
  flex: 0 0 auto;
  padding: 2px 6px;
  border: 1px solid rgba(255, 255, 255, 0.36);
  border-radius: 4px;
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.04em;
}

.player__top-title {
  overflow: hidden;
  font-weight: 650;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.player__top-source {
  flex: 0 0 auto;
  margin-left: auto;
  color: rgba(255, 255, 255, 0.7);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.04em;
}

.player__big-play {
  position: absolute;
  z-index: 3;
  inset: 0;
  display: grid;
  place-items: center;
  pointer-events: none;
}

.player__big-play button {
  display: grid;
  width: 76px;
  height: 76px;
  padding: 0 0 0 4px;
  place-items: center;
  border: 1px solid rgba(255, 255, 255, 0.3);
  border-radius: 50%;
  color: #ffffff;
  background: rgba(13, 22, 38, 0.52);
  backdrop-filter: blur(5px);
  cursor: pointer;
  pointer-events: auto;
  transition:
    transform var(--duration-mid) var(--ease-out),
    background-color var(--duration-fast) var(--ease-soft);
}

.player__big-play button:hover {
  background: rgba(44, 105, 232, 0.86);
  transform: scale(1.05);
}

.player__spinner {
  position: absolute;
  z-index: 4;
  inset: 0;
  display: grid;
  place-items: center;
  pointer-events: none;
}

.player__spinner-ring {
  display: block;
  width: 40px;
  height: 40px;
  border: 3px solid rgba(255, 255, 255, 0.2);
  border-top-color: #ffffff;
  border-radius: 50%;
  animation: watch-spin 0.8s linear infinite;
}

.player__sub-busy {
  position: absolute;
  z-index: 4;
  top: 18px;
  right: 20px;
  margin: 0;
  padding: 4px 8px;
  border-radius: 5px;
  background: rgba(8, 13, 24, 0.55);
  color: rgba(255, 255, 255, 0.84);
  font-size: 10px;
  pointer-events: none;
}

.player__notice {
  position: absolute;
  z-index: 4;
  bottom: 78px;
  left: 18px;
  margin: 0;
  padding: 7px 12px 7px 10px;
  border-left: 2px solid var(--player-accent);
  border-radius: 0 6px 6px 0;
  background: rgba(8, 13, 24, 0.74);
  color: #f4f8ff;
  font-size: 11px;
  line-height: 1.5;
  pointer-events: none;
  backdrop-filter: blur(6px);
}

.player__error,
.player__ended {
  position: absolute;
  z-index: 7;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px;
  text-align: center;
  background: rgba(6, 9, 15, 0.86);
  backdrop-filter: blur(4px);
}

.player__error p {
  max-width: 440px;
  margin: 12px 0 18px;
  color: rgba(255, 255, 255, 0.85);
  font-size: 13px;
  line-height: 1.8;
}

.player__error-kicker,
.player__ended-kicker {
  color: #f08aa0;
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.14em;
}

.player__error-btn,
.player__ended-primary,
.player__ended-ghost {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 0 18px;
  border: 1px solid transparent;
  border-radius: 6px;
  font: inherit;
  font-size: 12px;
  font-weight: 650;
  text-decoration: none;
  cursor: pointer;
  transition:
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft);
}

.player__error-btn,
.player__ended-primary {
  color: #ffffff;
  background: var(--accent);
}

.player__error-btn:hover,
.player__ended-primary:hover {
  background: var(--accent-deep);
}

.player__ended-text {
  max-width: 620px;
  margin: 12px 0 20px;
  color: #ffffff;
  font-size: clamp(18px, 2.1vw, 26px);
  font-weight: 700;
  line-height: 1.5;
}

.player__ended-text span {
  color: #bfd8ff;
  font-weight: 550;
}

.player__ended-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.player__ended-ghost {
  border-color: rgba(255, 255, 255, 0.26);
  color: rgba(255, 255, 255, 0.86);
  background: rgba(255, 255, 255, 0.05);
}

.player__ended-ghost:hover {
  border-color: rgba(255, 255, 255, 0.5);
  background: rgba(255, 255, 255, 0.12);
}

/* subtitles: custom overlay so the styling is independent of native captions */

.player__subs {
  position: absolute;
  z-index: 2;
  inset: 0;
  pointer-events: none;
}

.player__subs-top,
.player__subs-bottom {
  position: absolute;
  right: 6%;
  left: 6%;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  text-align: center;
}

.player__subs-top {
  top: 11%;
}

.player__subs-bottom {
  bottom: 76px;
}

.player__cue {
  margin: 0;
  color: #ffffff;
  font-family: 'Noto Sans SC Variable', 'Microsoft YaHei', sans-serif;
  font-size: clamp(16px, 1.95vw, 28px);
  font-weight: 750;
  line-height: 1.32;
  letter-spacing: 0.01em;
  white-space: pre-line;
  text-shadow:
    0 0 2px #000000,
    0 1px 0 #000000,
    1px 0 0 #000000,
    -1px 0 0 #000000,
    0 -1px 0 #000000,
    0 2px 4px rgba(0, 0, 0, 0.75);
}

.player__cue--top {
  color: #fff4c2;
}

.player__cue--song {
  color: #ffe27d;
  font-style: italic;
}

.player__cue--note {
  max-width: 90%;
  padding: 3px 8px;
  border-radius: 5px;
  background: rgba(0, 0, 0, 0.36);
  font-size: clamp(11px, 1.1vw, 15px);
  font-weight: 550;
  line-height: 1.55;
  text-shadow: 0 1px 2px #000000;
}

/* controls */

.player__controls {
  position: absolute;
  z-index: 5;
  right: 0;
  bottom: 0;
  left: 0;
  padding: 34px 16px 10px;
  background: linear-gradient(180deg, transparent, rgba(0, 0, 0, 0.68) 60%, rgba(0, 0, 0, 0.9));
  transition: opacity 220ms ease;
}

.player__progress {
  display: block;
  width: 100%;
  height: 18px;
  margin: 0;
  padding: 0;
  border: 0;
  outline: none;
  background: transparent;
  cursor: pointer;
  appearance: none;
  -webkit-appearance: none;
}

.player__progress::-webkit-slider-runnable-track {
  height: 3px;
  border-radius: 3px;
  background: linear-gradient(
    to right,
    var(--player-accent) 0 var(--played),
    rgba(255, 255, 255, 0.38) var(--played) var(--buffered),
    rgba(255, 255, 255, 0.2) var(--buffered) 100%
  );
  transition: height 120ms ease;
}

.player__progress:hover::-webkit-slider-runnable-track,
.player__progress:focus-visible::-webkit-slider-runnable-track {
  height: 5px;
}

.player__progress::-webkit-slider-thumb {
  width: 11px;
  height: 11px;
  margin-top: -4px;
  border: 2px solid var(--player-accent);
  border-radius: 50%;
  background: #ffffff;
  appearance: none;
  -webkit-appearance: none;
  opacity: 0;
  transition: opacity 120ms ease;
}

.player__progress:hover::-webkit-slider-thumb,
.player__progress:focus-visible::-webkit-slider-thumb {
  opacity: 1;
}

.player__progress::-moz-range-track {
  height: 4px;
  border-radius: 3px;
  background: linear-gradient(
    to right,
    var(--player-accent) 0 var(--played),
    rgba(255, 255, 255, 0.38) var(--played) var(--buffered),
    rgba(255, 255, 255, 0.2) var(--buffered) 100%
  );
}

.player__progress::-moz-range-thumb {
  width: 11px;
  height: 11px;
  border: 2px solid var(--player-accent);
  border-radius: 50%;
  background: #ffffff;
}

.player__progress:disabled {
  cursor: default;
  opacity: 0.6;
}

.player__bar {
  display: flex;
  align-items: center;
  gap: 4px;
  height: 38px;
  min-width: 0;
}

.player__icon-btn,
.player__pill {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  height: 32px;
  border: 0;
  border-radius: 5px;
  color: rgba(255, 255, 255, 0.9);
  background: transparent;
  font: inherit;
  cursor: pointer;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    opacity var(--duration-fast) var(--ease-soft);
}

.player__icon-btn {
  width: 34px;
  padding: 0;
}

.player__icon-btn--next {
  margin-left: -3px;
}

.player__pill {
  padding: 0 8px;
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
}

.player__icon-btn:hover:not(:disabled),
.player__pill:hover,
.player__pill.is-on {
  color: #ffffff;
  background: rgba(255, 255, 255, 0.14);
}

.player__pill.is-on {
  color: #8cc0ff;
}

.player__icon-btn:disabled {
  cursor: default;
  opacity: 0.3;
}

.player__time {
  margin-left: 6px;
  color: rgba(255, 255, 255, 0.9);
  font-family: var(--font-mono);
  font-size: 11px;
  letter-spacing: -0.02em;
  white-space: nowrap;
}

.player__time-sep {
  color: rgba(255, 255, 255, 0.4);
}

.player__time-total {
  color: rgba(255, 255, 255, 0.56);
}

.player__spacer {
  flex: 1 1 auto;
  min-width: 4px;
}

.player__volume {
  display: flex;
  align-items: center;
  gap: 0;
}

.player__volume-slider {
  width: 64px;
  height: 16px;
  margin: 0;
  padding: 0;
  background: transparent;
  cursor: pointer;
  appearance: none;
  -webkit-appearance: none;
}

.player__volume-slider::-webkit-slider-runnable-track {
  height: 3px;
  border-radius: 3px;
  background: linear-gradient(
    to right,
    rgba(255, 255, 255, 0.86) 0 var(--volume),
    rgba(255, 255, 255, 0.24) var(--volume) 100%
  );
}

.player__volume-slider::-webkit-slider-thumb {
  width: 8px;
  height: 8px;
  margin-top: -2.5px;
  border: 0;
  border-radius: 50%;
  background: #ffffff;
  appearance: none;
  -webkit-appearance: none;
}

.player__volume-slider::-moz-range-track {
  height: 3px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.3);
}

.player__volume-slider::-moz-range-thumb {
  width: 8px;
  height: 8px;
  border: 0;
  border-radius: 50%;
  background: #ffffff;
}

.player__menu {
  position: absolute;
  z-index: 8;
  right: 18px;
  bottom: 76px;
  min-width: 156px;
  padding: 6px;
  border: 1px solid rgba(255, 255, 255, 0.11);
  border-radius: 9px;
  background: rgba(17, 22, 31, 0.96);
  box-shadow: 0 12px 34px rgba(0, 0, 0, 0.32);
  color: #ffffff;
  backdrop-filter: blur(10px);
}

.player__menu-label {
  margin: 5px 9px 6px;
  color: rgba(255, 255, 255, 0.46);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.08em;
}

.player__menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  width: 100%;
  min-height: 32px;
  padding: 0 9px;
  border: 0;
  border-radius: 5px;
  color: rgba(255, 255, 255, 0.8);
  background: transparent;
  font: inherit;
  font-size: 12px;
  text-align: left;
  cursor: pointer;
}

.player__menu-item:hover {
  background: rgba(255, 255, 255, 0.08);
  color: #ffffff;
}

.player__menu-item.is-active {
  color: #8cc0ff;
}

.player__menu-empty {
  margin: 8px 9px 10px;
  color: rgba(255, 255, 255, 0.42);
  font-size: 11px;
}

/* ============================== under the player ============================== */

.watch__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-top: 22px;
}

.watch__heading {
  min-width: 0;
}

.watch__eyebrow,
.watch-state__kicker {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--accent);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.08em;
  line-height: 1.3;
  text-transform: uppercase;
}

.watch__eyebrow::before {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--accent);
  content: '';
}

.watch__heading h1 {
  margin: 8px 0 7px;
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: clamp(24px, 2.5vw, 34px);
  font-weight: 800;
  letter-spacing: -0.025em;
  line-height: 1.22;
}

.watch__sub {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin: 0;
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.7;
}

.watch__sub a {
  color: var(--paper);
  font-weight: 600;
}

.watch__sub a:hover {
  color: var(--accent);
}

.watch__sub-dot {
  color: var(--line-strong);
}

.watch__actions {
  display: flex;
  flex: 0 0 auto;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 22px;
}

.watch__link-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  height: 34px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: 7px;
  color: var(--paper);
  background: var(--surface);
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    color var(--duration-fast) var(--ease-soft);
}

.watch__link-btn:hover:not(:disabled) {
  border-color: var(--accent-tint);
  color: var(--accent-deep);
  background: var(--accent-soft);
}

.watch__link-btn:disabled {
  cursor: default;
  opacity: 0.42;
}

.watch__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 11px;
  margin-top: 15px;
  color: var(--paper-muted);
  font-size: 11px;
  line-height: 1.6;
}

.watch__badge {
  display: inline-flex;
  align-items: center;
  height: 23px;
  padding: 0 8px;
  border-radius: 4px;
  color: var(--accent-deep);
  background: var(--accent-soft);
  font-size: 11px;
  font-weight: 650;
  white-space: nowrap;
}

.watch__rating {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--gold);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 650;
}

.watch__meta-soft {
  color: var(--paper-muted);
}

.watch__dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--line-strong);
}

.watch-tabs {
  display: flex;
  align-items: center;
  gap: 24px;
  margin-top: 22px;
  border-bottom: 1px solid var(--line);
}

.watch-tab {
  position: relative;
  padding: 0 0 12px;
  color: var(--paper-muted);
  font-size: 14px;
  font-weight: 650;
  line-height: 1.4;
}

.watch-tab.is-active {
  color: var(--accent);
}

.watch-tab.is-active::after {
  position: absolute;
  bottom: -1px;
  left: 50%;
  width: 26px;
  height: 3px;
  border-radius: 3px 3px 0 0;
  background: var(--accent);
  content: '';
  transform: translateX(-50%);
}

.watch-tab__aside {
  margin-left: auto;
  padding-bottom: 12px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.06em;
}

.watch__intro {
  padding-top: 17px;
}

.watch__summary {
  max-width: 820px;
  margin: 0;
  color: var(--paper-soft);
  font-size: 14px;
  line-height: 1.9;
}

.watch__genres {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 16px;
}

.watch__genre {
  padding: 4px 11px;
  border: 1px solid var(--line);
  border-radius: 999px;
  color: var(--paper-muted);
  background: var(--surface);
  font-size: 11px;
  line-height: 1.5;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    color var(--duration-fast) var(--ease-soft);
}

.watch__genre:hover {
  border-color: var(--accent-tint);
  color: var(--accent-deep);
}

.watch__tip {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  max-width: 890px;
  margin: 20px 0 0;
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: 8px;
  color: var(--paper-faint);
  background: rgba(255, 255, 255, 0.58);
  font-size: 11px;
  line-height: 1.75;
}

.watch__tip :deep(svg) {
  flex: 0 0 auto;
  margin-top: 2px;
  color: var(--accent);
}

/* ============================== sidebar panels ============================== */

.watch-panel {
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface);
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.03);
}

.watch-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 17px 12px;
}

.watch-panel__title {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0;
  color: var(--paper-bright);
  font-size: 15px;
  font-weight: 750;
  letter-spacing: -0.01em;
}

.watch-panel__tab {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 7px;
  border-radius: 4px;
  color: var(--accent-deep);
  background: var(--accent-soft);
  font-size: 10px;
  font-weight: 650;
}

.watch-panel__count {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.03em;
  white-space: nowrap;
}

.episode-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 0 9px 11px;
}

.episode-item {
  display: grid;
  grid-template-columns: 104px minmax(0, 1fr);
  gap: 11px;
  align-items: center;
  width: 100%;
  padding: 6px 8px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: inherit;
  background: transparent;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition:
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.episode-item:hover {
  background: var(--surface-hover);
}

.episode-item.is-active {
  border-color: var(--accent-tint);
  background: var(--accent-soft);
}

.episode-item__thumb {
  position: relative;
  display: block;
  overflow: hidden;
  aspect-ratio: 16 / 9;
  border-radius: 5px;
  background:
    linear-gradient(135deg, #e6edfb 0%, #cfdffb 100%);
}

.episode-item__thumb img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.episode-item__num {
  position: absolute;
  top: 4px;
  left: 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 17px;
  padding: 0 4px;
  border-radius: 3px;
  color: #ffffff;
  background: rgba(9, 16, 28, 0.62);
  font-family: var(--font-mono);
  font-size: 8px;
  font-weight: 600;
  letter-spacing: 0.03em;
  backdrop-filter: blur(3px);
}

.episode-item__playing {
  position: absolute;
  right: 4px;
  bottom: 4px;
  padding: 2px 5px;
  border-radius: 3px;
  color: #ffffff;
  background: var(--accent);
  font-size: 8px;
  font-weight: 650;
  line-height: 1.35;
}

.episode-item__copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 5px;
}

.episode-item__title {
  display: -webkit-box;
  overflow: hidden;
  color: var(--paper);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.episode-item.is-active .episode-item__title {
  color: var(--accent-deep);
}

.episode-item__meta {
  overflow: hidden;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 8.5px;
  letter-spacing: -0.01em;
  line-height: 1.4;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.watch-info__body {
  padding: 0 17px 17px;
}

.watch-info__top {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.watch-info__poster {
  flex: 0 0 auto;
  width: 64px;
  height: 96px;
  border: 1px solid var(--line);
  border-radius: 5px;
  object-fit: cover;
  box-shadow: var(--shadow-sm);
}

.watch-info__kicker {
  display: -webkit-box;
  overflow: hidden;
  margin: 2px 0 6px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 8px;
  letter-spacing: 0.03em;
  line-height: 1.5;
  text-transform: uppercase;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.watch-info__name {
  margin: 0 0 5px;
  color: var(--paper-bright);
  font-size: 14px;
  font-weight: 750;
  line-height: 1.4;
}

.watch-info__creator {
  margin: 0;
  color: var(--paper-muted);
  font-size: 10px;
  line-height: 1.6;
}

.watch-info__facts {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 7px 14px;
  margin: 15px 0 0;
  padding-top: 12px;
  border-top: 1px solid var(--line);
  font-size: 10.5px;
  line-height: 1.65;
}

.watch-info__facts dt {
  color: var(--paper-faint);
  white-space: nowrap;
}

.watch-info__facts dd {
  margin: 0;
  color: var(--paper-soft);
  text-align: right;
  word-break: break-word;
}

/* ============================== loading / states ============================== */

.watch-loading {
  padding-top: 16px;
}

.watch-loading__layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 28px;
}

.watch-loading__player {
  aspect-ratio: 16 / 9;
  border-radius: 12px;
}

.watch-loading__line {
  width: 72%;
  height: 15px;
  margin-top: 20px;
  border-radius: 5px;
}

.watch-loading__line--title {
  width: 58%;
  height: 34px;
  margin-top: 30px;
}

.watch-loading__line--sub {
  width: 38%;
  height: 11px;
  margin-top: 12px;
}

.watch-loading__side {
  height: 530px;
  border-radius: 12px;
}

.watch-state {
  padding-top: 44px;
}

.watch-state__card {
  max-width: 590px;
  margin: 0 auto;
  padding: 46px 34px 42px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
  box-shadow: var(--shadow-sm);
  text-align: center;
}

.watch-state__kicker {
  color: var(--paper-faint);
}

.watch-state__card h1 {
  margin: 13px 0 10px;
  color: var(--paper-bright);
  font-size: clamp(23px, 3vw, 32px);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.watch-state__card p {
  max-width: 430px;
  margin: 0 auto;
  color: var(--paper-muted);
  font-size: 13px;
  line-height: 1.85;
}

.watch-state__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 24px;
}

@keyframes watch-spin {
  to {
    transform: rotate(360deg);
  }
}

/* ============================== responsive ============================== */

@media (max-width: 1120px) {
  .watch__layout,
  .watch-loading__layout {
    grid-template-columns: minmax(0, 1fr) 304px;
    gap: 21px;
  }

  .episode-item {
    grid-template-columns: 90px minmax(0, 1fr);
    gap: 9px;
    padding: 6px;
  }
}

@media (max-width: 960px) {
  .watch__layout,
  .watch-loading__layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .watch__side {
    gap: 16px;
  }

  .watch--theater .watch__side {
    grid-template-columns: minmax(0, 1fr);
  }

  .episode-list {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 4px 8px;
  }

  .watch-loading__side {
    height: 240px;
  }

  .watch__actions {
    padding-top: 24px;
  }
}

@media (max-width: 720px) {
  .watch {
    background:
      linear-gradient(180deg, #edf3fd 0, #f6f7f9 190px, transparent 390px);
  }

  .player {
    border-radius: 8px;
  }

  .player__controls {
    padding: 26px 9px 5px;
  }

  .player__bar {
    height: 36px;
    gap: 1px;
  }

  .player__icon-btn {
    width: 30px;
  }

  .player__pill {
    padding: 0 6px;
    font-size: 10px;
  }

  .player__time {
    margin-left: 3px;
    font-size: 9.5px;
  }

  .player__volume-slider,
  .player__pill--theater,
  .player__top-source {
    display: none;
  }

  .player__subs-bottom {
    bottom: 67px;
  }

  .player__subs-top {
    top: 15%;
  }

  .player__topline {
    padding: 13px 12px 26px;
    font-size: 11px;
  }

  .player__top-index {
    font-size: 8px;
  }

  .player__big-play button {
    width: 58px;
    height: 58px;
  }

  .player__menu {
    right: 8px;
    bottom: 64px;
  }

  .player__notice {
    bottom: 65px;
    left: 10px;
    font-size: 10px;
  }

  .watch__header {
    flex-direction: column;
    gap: 12px;
    margin-top: 18px;
  }

  .watch__heading h1 {
    margin-top: 7px;
    font-size: clamp(22px, 6.2vw, 29px);
  }

  .watch__actions {
    width: 100%;
    padding-top: 0;
  }

  .watch__link-btn {
    flex: 1 1 auto;
  }

  .watch__summary {
    font-size: 13px;
    line-height: 1.85;
  }

  .watch-panel__head {
    padding: 14px 13px 10px;
  }

  .episode-list {
    padding: 0 6px 8px;
    gap: 2px 5px;
  }

  .watch-info__body {
    padding: 0 13px 14px;
  }
}

@media (max-width: 560px) {
  .episode-list {
    grid-template-columns: minmax(0, 1fr);
  }

  .episode-item {
    grid-template-columns: 104px minmax(0, 1fr);
    padding: 6px 7px;
  }

  .player__time-total,
  .player__time-sep {
    display: none;
  }

  .player__pill--theater {
    display: inline-flex;
  }

  .watch-state__card {
    padding: 36px 21px 33px;
  }
}

@media (max-width: 380px) {
  .player__pill:not(.player__pill--theater) {
    padding: 0 4px;
    font-size: 9px;
  }

  .player__bar {
    gap: 0;
  }

  .player__icon-btn {
    width: 28px;
  }

  .watch__eyebrow {
    font-size: 9px;
  }
}
</style>
