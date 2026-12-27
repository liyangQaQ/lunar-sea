<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { ContentNotFoundError, getRelated, getWork } from '@/api/content'
import { getPlayback, PlaybackUnavailableError } from '@/api/playback'
import AppIcon from '@/components/AppIcon.vue'
import ContentPoster from '@/components/ContentPoster.vue'
import PlayerIcon from '@/components/PlayerIcon.vue'
import WorkCard from '@/components/WorkCard.vue'
import {
  CATEGORIES,
  CREATOR_LABELS,
  METADATA_ORDER,
  formatMetadataLabel,
  formatMetadataValue,
  isChannelType,
} from '@/config/catalog'
import type { WorkCard as WorkCardType, WorkDetail } from '@/types/content'
import type { PlaybackPayload } from '@/types/playback'
import {
  formatRatingCount,
  formatScore,
  workAltText,
} from '@/utils/format'

const route = useRoute()
const router = useRouter()

const work = ref<WorkDetail | null>(null)
const related = ref<WorkCardType[]>([])
const playback = ref<PlaybackPayload | null>(null)
const loading = ref(true)
const notFound = ref(false)
const error = ref(false)

let requestId = 0

const category = computed(() => (work.value ? CATEGORIES[work.value.type] : null))

const detailStyle = computed(() =>
  category.value
    ? {
        '--tone': category.value.color,
        '--tone-tint': category.value.tint,
      }
    : {},
)

const creatorLabel = computed(() => (work.value ? CREATOR_LABELS[work.value.type] : ''))

const facts = computed(() => {
  if (!work.value) return []
  const order = METADATA_ORDER[work.value.type] ?? []
  const skip = new Set<string>()
  if (work.value.type === 'movie' || work.value.type === 'anime' || work.value.type === 'tv') {
    // The byline already shows the director/监督; avoid repeating it in the fact grid.
    skip.add('director')
  }
  if (work.value.type === 'novel') {
    // Serialization state duplicates the status badge.
    skip.add('serialization')
  }
  const rank = (key: string) => {
    const index = order.indexOf(key)
    return index === -1 ? order.length : index
  }
  return Object.entries(work.value.metadata ?? {})
    .filter(([key]) => !skip.has(key))
    .sort(([left], [right]) => rank(left) - rank(right))
    .map(([key, value]) => ({
      key,
      label: formatMetadataLabel(key),
      value: formatMetadataValue(key, value),
    }))
})

const playbackBadge = computed(() => {
  const data = playback.value
  if (!data || !data.episodes.length) return ''
  const first = data.episodes[0]
  const video = first.videos.find((item) => item.defaultSource) ?? first.videos[0]
  const width = video?.width ?? 0
  const height = video?.height ?? 0
  const quality = !height
    ? ''
    : height >= 2160 || width >= 3840
      ? '4K'
      : height >= 1080 || width >= 1900
        ? '1080P'
        : height >= 720
          ? '720P'
          : `${height}P`
  const codec = video?.videoCodec
    ? video.videoCodec === 'hevc'
      ? 'HEVC'
      : video.videoCodec === 'h264'
        ? 'H.264'
        : video.videoCodec.toUpperCase()
    : ''
  const mediaLabel = [quality, codec].filter(Boolean).join(' · ')
  const subtitleLabels = Array.from(
    new Set(data.episodes.flatMap((episode) => episode.subtitles.map((track) => track.label))),
  )
  const subtitleLabel = subtitleLabels.length ? subtitleLabels.slice(0, 4).join(' / ') : ''
  return [mediaLabel, subtitleLabel].filter(Boolean).join(' · ')
})

const browseTypeRoute = computed(() =>
  work.value
    ? { name: 'browse', query: { type: work.value.type } }
    : { name: 'search' },
)

function genreRoute(slug: string) {
  return {
    name: 'browse',
    query: { type: work.value?.type, genre: slug },
  }
}

async function load(slug: string): Promise<void> {
  const id = ++requestId
  loading.value = true
  notFound.value = false
  error.value = false
  playback.value = null

  try {
    const [workData, relatedData, playbackData] = await Promise.all([
      getWork(slug),
      getRelated(slug).catch(() => [] as WorkCardType[]),
      getPlayback(slug).catch((playbackError) => {
        if (!(playbackError instanceof PlaybackUnavailableError)) {
          console.warn('Failed to check playback availability', playbackError)
        }
        return null
      }),
    ])
    if (id !== requestId) return

    if (!isChannelType(workData.type)) {
      await router.replace('/books')
      return
    }

    work.value = workData
    related.value = relatedData
    playback.value = playbackData
    document.title = `${workData.title} · 月海 Lunar Sea`
  } catch (loadError) {
    if (id !== requestId) return

    if (loadError instanceof ContentNotFoundError) {
      notFound.value = true
    } else {
      console.error('Failed to load work detail', loadError)
      error.value = true
    }
  } finally {
    if (id === requestId) {
      loading.value = false
    }
  }
}

watch(
  () => route.params.slug,
  (slug) => {
    const value = Array.isArray(slug) ? slug[0] : slug
    if (!value) {
      loading.value = false
      notFound.value = true
      return
    }
    void load(value)
  },
  { immediate: true },
)
</script>

<template>
  <div class="detail" :style="detailStyle">
    <template v-if="loading">
      <div class="detail-loading container" role="status" aria-live="polite">
        <div class="detail-loading__grid" aria-hidden="true">
          <div class="skeleton detail-loading__poster"></div>
          <div class="detail-loading__copy">
            <div class="skeleton detail-loading__line detail-loading__line--short"></div>
            <div class="skeleton detail-loading__line detail-loading__line--title"></div>
            <div class="skeleton detail-loading__line detail-loading__line--latin"></div>
            <div class="skeleton detail-loading__line detail-loading__line--tagline"></div>
            <div class="detail-loading__paragraph">
              <div class="skeleton detail-loading__line"></div>
              <div class="skeleton detail-loading__line"></div>
              <div class="skeleton detail-loading__line detail-loading__line--medium"></div>
            </div>
            <div class="skeleton detail-loading__facts"></div>
          </div>
        </div>
        <span class="visually-hidden">正在加载作品详情…</span>
      </div>
    </template>

    <template v-else-if="notFound">
      <div class="detail-state container" role="alert">
        <span class="eyebrow">Lost story</span>
        <h1>这个故事漂走了。</h1>
        <p>它可能还没有入库，或者链接已经改变。换一片海域，继续找找看。</p>
        <div class="detail-state__actions">
          <RouterLink class="btn btn--primary" to="/">
            回到首页
            <AppIcon name="arrow-right" :size="16" />
          </RouterLink>
          <RouterLink class="btn btn--ghost" to="/books">去阅海书房</RouterLink>
        </div>
      </div>
    </template>

    <template v-else-if="error">
      <div class="detail-state container" role="alert">
        <span class="eyebrow">Lost at sea</span>
        <h1>故事没能靠岸。</h1>
        <p>可能是海上的雾太大了，请再试一次。</p>
        <div class="detail-state__actions">
          <button class="btn btn--primary" type="button" @click="load(String(route.params.slug))">
            重新加载
            <AppIcon name="arrow-right" :size="16" />
          </button>
          <RouterLink class="btn btn--ghost" to="/">回到首页</RouterLink>
        </div>
      </div>
    </template>

    <template v-else-if="work && category">
      <div class="container detail__container">
        <nav class="breadcrumbs" aria-label="面包屑导航">
          <RouterLink to="/">首页</RouterLink>
          <span aria-hidden="true">/</span>
          <RouterLink :to="browseTypeRoute">{{ category.label }}</RouterLink>
          <span aria-hidden="true">/</span>
          <span class="breadcrumbs__current" aria-current="page">{{ work.title }}</span>
        </nav>

        <article class="detail__hero">
          <div class="detail__poster-col">
            <div class="detail__poster-frame">
              <ContentPoster
                :src="work.coverUrl"
                :alt="workAltText(work.title)"
                loading="eager"
              />
              <span class="detail__poster-corner" aria-hidden="true"></span>
            </div>
            <div class="detail__poster-caption">
              <span>Lunar Sea / {{ category.englishLabel }}</span>
              <span>NO. {{ String(work.id).padStart(2, '0') }}</span>
            </div>
          </div>

          <div class="detail__info">
            <div class="detail__topline">
              <div class="detail__badges">
                <span class="detail__badge detail__badge--tone">{{ work.typeLabel }}</span>
                <span class="detail__badge">
                  <span class="detail__badge-dot" aria-hidden="true"></span>
                  {{ work.statusLabel }}
                </span>
                <span v-if="work.featured" class="detail__badge detail__badge--pick">
                  <AppIcon name="spark" :size="12" />
                  编辑精选
                </span>
              </div>

              <div class="detail__rating" :aria-label="`评分 ${formatScore(work.rating)}，满分 10 分`">
                <div class="detail__rating-main">
                  <AppIcon name="star" :size="18" />
                  <span class="detail__rating-num">{{ formatScore(work.rating) }}</span>
                  <span class="detail__rating-den">/ 10</span>
                </div>
                <span class="detail__rating-count">{{ formatRatingCount(work.ratingCount) }}</span>
              </div>
            </div>

            <h1 class="detail__title">{{ work.title }}</h1>
            <p class="detail__original">{{ work.originalTitle }}</p>

            <p class="detail__tagline">「{{ work.tagline }}」</p>

            <div class="detail__byline">
              <span>{{ creatorLabel }} <strong>{{ work.creator }}</strong></span>
              <span class="detail__byline-dot" aria-hidden="true"></span>
              <span>{{ work.region }}</span>
              <span class="detail__byline-dot" aria-hidden="true"></span>
              <span>{{ work.releaseYear }}</span>
            </div>

            <div class="detail__genres" aria-label="题材">
              <RouterLink
                v-for="genre in work.genres"
                :key="genre.slug"
                class="detail__genre"
                :to="genreRoute(genre.slug)"
              >
                {{ genre.name }}
              </RouterLink>
            </div>

            <p class="detail__summary">{{ work.summary }}</p>

            <dl v-if="facts.length" class="detail__facts">
              <div v-for="fact in facts" :key="fact.key" class="detail__fact">
                <dt>{{ fact.label }}</dt>
                <dd>{{ fact.value }}</dd>
              </div>
            </dl>

            <div class="detail__actions">
              <RouterLink
                v-if="playback"
                class="btn btn--primary"
                :to="{ name: 'watch', params: { slug: work.slug } }"
              >
                <PlayerIcon name="play" :size="15" />
                立即播放
                <span v-if="playback.episodes.length && work.type !== 'movie'" class="detail__play-count">
                  {{ work.type === 'anime' ? `全 ${playback.episodes.length} 话` : `已收录 ${playback.episodes.length} 集` }}
                </span>
              </RouterLink>
              <RouterLink v-else class="btn btn--primary" :to="browseTypeRoute">
                发现更多{{ category.label }}
                <AppIcon name="arrow-right" :size="16" />
              </RouterLink>
            </div>

            <p v-if="playback" class="detail__notice detail__notice--playable">
              <PlayerIcon name="play" :size="13" />
              本地片源已就绪{{ playbackBadge ? ` · ${playbackBadge}` : '' }}
            </p>
            <p v-else class="detail__notice">
              <AppIcon name="spark" :size="14" />
              当前为内容目录预览：播放与阅读入口将在后续迭代接入。
            </p>
          </div>
        </article>

        <section v-if="related.length" class="detail__related" aria-labelledby="related-title">
          <header class="detail__related-head">
            <div>
              <span class="eyebrow">More from the tide</span>
              <h2 id="related-title">同一片海域里的故事</h2>
            </div>
            <RouterLink class="link-arrow" :to="browseTypeRoute">
              更多{{ category.label }}
              <AppIcon name="arrow-right" :size="15" />
            </RouterLink>
          </header>

          <div class="detail__related-grid">
            <WorkCard
              v-for="(item, index) in related"
              :key="item.slug"
              v-reveal="index * 70"
              :work="item"
            />
          </div>
        </section>
      </div>
    </template>
  </div>
</template>

<style scoped>
.detail {
  position: relative;
  isolation: isolate;
  overflow: clip;
}

.detail::before {
  position: absolute;
  z-index: -1;
  top: 0;
  right: 0;
  left: 0;
  height: 520px;
  background: linear-gradient(180deg, var(--tone-tint, rgba(44, 105, 232, 0.06)) 0%, transparent 100%);
  content: '';
  pointer-events: none;
}

.detail__container {
  padding-top: 24px;
  padding-bottom: var(--section-gap);
}

/* ============================== BREADCRUMBS ============================== */

.breadcrumbs {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: clamp(20px, 2.4vw, 32px);
  color: var(--paper-faint);
  font-size: 11px;
  letter-spacing: 0;
}

.breadcrumbs a {
  color: var(--paper-muted);
  transition: color var(--duration-fast) var(--ease-soft);
}

.breadcrumbs a:hover {
  color: var(--accent);
}

.breadcrumbs > span[aria-hidden='true'] {
  opacity: 0.45;
}

.breadcrumbs__current {
  overflow: hidden;
  color: var(--paper-soft);
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ============================== HERO ============================== */

.detail__hero {
  display: grid;
  grid-template-columns: minmax(220px, 300px) minmax(0, 1fr);
  align-items: start;
  gap: clamp(28px, 4vw, 52px);
}

.detail__poster-col {
  position: sticky;
  top: calc(var(--header-height) + 20px);
}

.detail__poster-frame {
  position: relative;
  overflow: hidden;
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-poster);
}

.detail__poster-frame::before {
  position: absolute;
  z-index: 2;
  inset: 0;
  border: 1px solid rgba(15, 20, 30, 0.08);
  border-radius: inherit;
  content: '';
  pointer-events: none;
}

.detail__poster-corner {
  display: none;
}

.detail__poster-caption {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 12px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-style: normal;
  letter-spacing: 0.04em;
  line-height: 1.4;
  text-transform: uppercase;
}

/* ============================== INFO ============================== */

.detail__info {
  min-width: 0;
  padding-top: 2px;
}

.detail__topline {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 28px;
}

.detail__badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.detail__badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 26px;
  padding: 0 8px;
  border: 1px solid var(--line);
  border-radius: 4px;
  color: var(--paper-muted);
  background: var(--surface);
  font-size: 11px;
  letter-spacing: 0;
  line-height: 1;
  white-space: nowrap;
}

.detail__badge--tone {
  border-color: transparent;
  color: var(--tone);
  background: var(--tone-tint);
}

.detail__badge--pick {
  border-color: var(--accent-tint);
  color: var(--accent);
  background: var(--accent-soft);
}

.detail__badge-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.detail__rating {
  flex: 0 0 auto;
  text-align: right;
}

.detail__rating-main {
  display: flex;
  align-items: baseline;
  justify-content: flex-end;
  gap: 6px;
}

.detail__rating-main :deep(svg) {
  align-self: center;
  color: var(--gold);
}

.detail__rating-num {
  color: var(--paper-bright);
  font-family: var(--font-mono);
  font-size: clamp(30px, 2.8vw, 38px);
  font-weight: 500;
  line-height: 0.95;
}

.detail__rating-den {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 11px;
}

.detail__rating-count {
  display: block;
  margin-top: 8px;
  color: var(--paper-faint);
  font-size: 11px;
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.detail__title {
  margin-top: clamp(16px, 2vw, 24px);
  font-size: clamp(32px, 4.2vw, 54px);
  font-weight: 650;
  letter-spacing: -0.015em;
  line-height: 1.15;
}

.detail__original {
  margin-top: 8px;
  color: var(--paper-muted);
  font-family: var(--font-body);
  font-size: clamp(15px, 1.6vw, 18px);
  font-style: normal;
  line-height: 1.5;
}

.detail__tagline {
  max-width: 680px;
  margin-top: clamp(16px, 2vw, 22px);
  color: var(--paper);
  font-family: var(--font-body);
  font-size: clamp(15px, 1.5vw, 17px);
  letter-spacing: 0;
  line-height: 1.8;
  text-wrap: pretty;
}

.detail__byline {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  color: var(--paper-muted);
  font-size: 12px;
  letter-spacing: 0;
}

.detail__byline strong {
  color: var(--paper);
  font-weight: 500;
}

.detail__byline-dot {
  width: 2px;
  height: 2px;
  border-radius: 50%;
  background: currentColor;
}

.detail__genres {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 16px;
}

.detail__genre {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--paper-soft);
  background: var(--surface);
  font-size: 11px;
  letter-spacing: 0;
  line-height: 1;
  transition:
    color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft);
}

.detail__genre:hover {
  border-color: var(--tone);
  color: var(--tone);
  background: var(--tone-tint);
}

.detail__summary {
  max-width: 720px;
  margin-top: clamp(18px, 2vw, 24px);
  color: var(--paper-soft);
  font-size: 14px;
  letter-spacing: 0;
  line-height: 1.9;
  text-wrap: pretty;
}

.detail__facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 clamp(18px, 2.6vw, 36px);
  max-width: 720px;
  margin: 24px 0 0;
  padding: 0 clamp(12px, 1.8vw, 16px);
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.detail__fact {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 0;
  border-bottom: 1px solid var(--line);
}

.detail__fact dt {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.02em;
  line-height: 1.4;
}

.detail__fact dd {
  margin: 0;
  color: var(--paper);
  font-size: 13px;
  letter-spacing: 0;
  line-height: 1.55;
}

.detail__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: clamp(22px, 2.6vw, 30px);
}

.detail__notice {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  max-width: 720px;
  margin-top: 20px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
  color: var(--paper-faint);
  font-size: 11px;
  letter-spacing: 0;
  line-height: 1.7;
}

.detail__notice :deep(svg) {
  flex: 0 0 auto;
  margin-top: 2px;
  color: var(--accent);
}

.detail__notice--playable {
  color: var(--paper-muted);
}

.detail__play-count {
  margin-left: 2px;
  padding-left: 10px;
  border-left: 1px solid currentColor;
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 500;
  opacity: 0.8;
}

/* ============================== RELATED ============================== */

.detail__related {
  margin-top: clamp(56px, 7vw, 96px);
}

.detail__related-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  margin-bottom: clamp(20px, 2.6vw, 32px);
}

.detail__related-head h2 {
  margin-top: 8px;
  font-size: clamp(24px, 2.8vw, 32px);
  font-weight: 600;
}

.detail__related-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 20px clamp(14px, 1.6vw, 20px);
}

/* ============================== LOADING ============================== */

.detail-loading {
  padding-top: 48px;
  padding-bottom: var(--section-gap);
}

.detail-loading__grid {
  display: grid;
  grid-template-columns: minmax(220px, 300px) minmax(0, 1fr);
  gap: clamp(28px, 4vw, 52px);
}

.detail-loading__poster {
  aspect-ratio: 2 / 3;
  border-radius: var(--radius-md);
}

.detail-loading__copy {
  padding-top: 8px;
}

.detail-loading__line {
  width: 100%;
  height: 14px;
  margin-top: 14px;
}

.detail-loading__line--short {
  width: 42%;
  margin-top: 0;
}

.detail-loading__line--title {
  width: 64%;
  height: 52px;
  margin-top: 22px;
  border-radius: 4px;
}

.detail-loading__line--latin {
  width: 40%;
  height: 18px;
  margin-top: 12px;
}

.detail-loading__line--tagline {
  width: 74%;
  height: 20px;
  margin-top: 28px;
}

.detail-loading__line--medium {
  width: 72%;
}

.detail-loading__paragraph {
  max-width: 680px;
  margin-top: 26px;
}

.detail-loading__facts {
  max-width: 680px;
  height: 152px;
  margin-top: 38px;
}

/* ============================== STATES ============================== */

.detail-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 70vh;
  padding-block: 80px 100px;
  text-align: center;
}

.detail-state h1 {
  margin-top: 14px;
  font-size: clamp(30px, 4vw, 48px);
}

.detail-state p {
  max-width: 480px;
  margin-top: 14px;
  color: var(--paper-muted);
  font-size: 14px;
  line-height: 1.8;
}

.detail-state__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 24px;
}

/* ============================== RESPONSIVE ============================== */

@media (max-width: 1000px) {
  .detail__hero,
  .detail-loading__grid {
    grid-template-columns: minmax(220px, 290px) minmax(0, 1fr);
    gap: 34px;
  }

  .detail__title {
    font-size: clamp(30px, 5vw, 42px);
  }

  .detail__related-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 800px) {
  .detail__hero,
  .detail-loading__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .detail__poster-col {
    position: static;
    width: min(76%, 320px);
    margin-inline: auto;
  }

  .detail-loading__poster {
    width: min(70%, 280px);
    margin-inline: auto;
  }

  .detail__title {
    font-size: clamp(28px, 7vw, 38px);
  }

  .detail__related-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 560px) {
  .detail__container {
    padding-top: 20px;
  }

  .breadcrumbs {
    margin-bottom: 24px;
  }

  .detail__poster-col {
    width: min(74%, 280px);
  }

  .detail__topline {
    align-items: flex-start;
    flex-direction: column-reverse;
    gap: 16px;
  }

  .detail__rating {
    text-align: left;
  }

  .detail__rating-main {
    justify-content: flex-start;
  }

  .detail__title {
    margin-top: 16px;
    font-size: clamp(26px, 8vw, 34px);
  }

  .detail__facts {
    grid-template-columns: minmax(0, 1fr);
  }

  .detail__related-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
  }

  .detail__related {
    margin-top: 48px;
  }

  .detail__related-grid {
    gap: 16px 12px;
  }

  .detail__actions .btn {
    flex: 1 1 auto;
  }

  .detail-loading__line--title {
    height: 54px;
  }
}

@media (max-width: 380px) {
  .detail__title {
    font-size: clamp(24px, 8vw, 30px);
  }
}
</style>
