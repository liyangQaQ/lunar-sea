<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch, type ComponentPublicInstance } from 'vue'

import type { GalleryImage } from '@/types/gallery'
import AppIcon from './AppIcon.vue'

const props = defineProps<{
  images: GalleryImage[]
  manage?: boolean
}>()

const emit = defineEmits<{
  select: [index: number]
  delete: [index: number]
}>()

const root = ref<HTMLElement | null>(null)
const itemEls = ref<HTMLElement[]>([])
const spans = ref<number[]>([])
const columns = ref(5)
const gap = ref(18)
const ROW_UNIT = 1

let resizeObserver: ResizeObserver | null = null
let frame = 0

function setItemRef(el: Element | ComponentPublicInstance | null, index: number): void {
  if (el instanceof HTMLElement) {
    itemEls.value[index] = el
  }
}

function columnsFor(width: number): number {
  if (width >= 1080) return 5
  if (width >= 840) return 4
  if (width >= 620) return 3
  if (width >= 340) return 2
  return 1
}

async function measure(): Promise<void> {
  const container = root.value
  if (!container) return

  const width = container.clientWidth
  const nextColumns = columnsFor(width)
  const nextGap = width >= 620 ? 18 : 12
  const columnsChanged = nextColumns !== columns.value || nextGap !== gap.value
  columns.value = nextColumns
  gap.value = nextGap
  if (columnsChanged) {
    await nextTick()
  }

  const nextSpans = props.images.map((_, index) => {
    const el = itemEls.value[index]
    if (!el) return 1
    const height = el.getBoundingClientRect().height
    return Math.max(1, Math.ceil((height + nextGap) / (ROW_UNIT + nextGap)))
  })
  if (
    nextSpans.length === spans.value.length &&
    nextSpans.every((span, index) => span === spans.value[index])
  ) {
    return
  }
  spans.value = nextSpans
}

function scheduleMeasure(): void {
  if (frame) return
  frame = requestAnimationFrame(() => {
    frame = 0
    void measure()
  })
}

watch(
  () => props.images,
  async () => {
    itemEls.value = itemEls.value.slice(0, props.images.length)
    await nextTick()
    await measure()
  },
  { flush: 'post' },
)

watch(
  () => props.images.map((image) => image.slug).join('|'),
  () => {
    void nextTick(() => measure())
  },
  { flush: 'post' },
)

onMounted(() => {
  if (root.value) {
    resizeObserver = new ResizeObserver(scheduleMeasure)
    resizeObserver.observe(root.value)
  }
  void measure()
  if (document.fonts?.ready) {
    void document.fonts.ready.then(() => measure())
  }
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  if (frame) {
    cancelAnimationFrame(frame)
    frame = 0
  }
})
</script>

<template>
  <div
    ref="root"
    class="gallery-masonry"
    role="list"
    :style="{
      '--masonry-columns': columns,
      '--masonry-gap': `${gap}px`,
    }"
  >
    <article
      v-for="(image, index) in images"
      :key="image.slug"
      :ref="(el) => setItemRef(el, index)"
      class="gallery-masonry__item"
      :class="{ 'is-managing': manage }"
      role="listitem"
      :style="{ gridRowEnd: `span ${spans[index] ?? 1}` }"
    >
      <button
        class="gcard"
        type="button"
        :aria-label="`查看《${image.title}》，${image.category.label}色系，${image.fileFormat}，${image.width} × ${image.height} 像素`"
        @click="emit('select', index)"
      >
        <span
          class="gcard__media"
          :style="{
            aspectRatio: `${image.width} / ${image.height}`,
            backgroundColor: image.palette[0] ?? 'var(--ink-800)',
          }"
        >
          <img
            :src="image.thumbnailUrl"
            :width="image.width"
            :height="image.height"
            :alt="image.title"
            loading="lazy"
            decoding="async"
            draggable="false"
          />
          <span class="gcard__hover" aria-hidden="true">
            <AppIcon name="expand" :size="14" />
          </span>
        </span>

        <span class="gcard__body">
          <span class="gcard__title">{{ image.title }}</span>
          <span class="gcard__meta">
            <i class="gcard__dot" :style="{ backgroundColor: image.category.tone }" aria-hidden="true"></i>
            <span class="gcard__cat">{{ image.category.label }}</span>
            <span class="gcard__sep" aria-hidden="true">·</span>
            <span class="gcard__format">{{ image.fileFormat === 'JPEG' ? 'JPG' : image.fileFormat }}</span>
            <span v-if="image.sourcePages > 1" class="gcard__pages">
              · {{ image.sourcePage }}/{{ image.sourcePages }}
            </span>
            <span class="gcard__id">{{ image.sourceId ? `#${image.sourceId}` : 'LOCAL' }}</span>
          </span>
        </span>
      </button>
      <button
        v-if="manage"
        class="gallery-masonry__delete"
        type="button"
        :aria-label="`删除《${image.title}》`"
        :title="`删除《${image.title}》`"
        @click="emit('delete', index)"
      >
        <AppIcon name="trash" :size="15" />
        <span>删除</span>
      </button>
    </article>
  </div>
</template>

<style scoped>
.gallery-masonry {
  display: grid;
  grid-template-columns: repeat(var(--masonry-columns), minmax(0, 1fr));
  grid-auto-rows: 1px;
  align-items: start;
  column-gap: var(--masonry-gap);
  row-gap: var(--masonry-gap);
}

.gallery-masonry__item {
  position: relative;
  min-width: 0;
}

.gallery-masonry__delete {
  position: absolute;
  z-index: 3;
  top: 8px;
  right: 8px;
  display: inline-flex;
  height: 30px;
  align-items: center;
  gap: 4px;
  padding: 0 9px 0 8px;
  border: 1px solid rgba(180, 35, 24, 0.28);
  border-radius: 999px;
  color: #b42318;
  background: rgba(255, 255, 255, 0.94);
  box-shadow: 0 4px 12px rgba(15, 23, 42, 0.2);
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  backdrop-filter: blur(8px);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    transform var(--duration-mid) var(--ease-out);
}

.gallery-masonry__delete:hover,
.gallery-masonry__delete:focus-visible {
  color: #ffffff;
  background: #b42318;
  transform: translateY(-1px);
}

.gallery-masonry__delete:focus-visible {
  outline: 2px solid #b42318;
  outline-offset: 2px;
}

.gallery-masonry__item.is-managing .gcard__hover {
  display: none;
}

.gallery-masonry__item.is-managing .gcard__media {
  box-shadow:
    0 0 0 1px rgba(180, 35, 24, 0.18),
    0 1px 2px rgba(15, 23, 42, 0.05);
}

.gcard {
  display: flex;
  width: 100%;
  flex-direction: column;
  gap: 9px;
  padding: 0;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: inherit;
  text-align: left;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}

.gcard:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 5px;
}

.gcard__media {
  position: relative;
  display: block;
  width: 100%;
  overflow: hidden;
  border-radius: 7px;
  box-shadow:
    0 0 0 1px rgba(15, 23, 42, 0.06),
    0 1px 2px rgba(15, 23, 42, 0.05);
  isolation: isolate;
  transition:
    box-shadow 300ms var(--ease-out),
    transform 300ms var(--ease-out);
}

.gcard:hover .gcard__media {
  box-shadow:
    0 0 0 1px rgba(15, 23, 42, 0.08),
    0 14px 30px rgba(15, 23, 42, 0.16);
  transform: translateY(-3px);
}

.gcard__media img {
  position: absolute;
  inset: 0;
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition:
    transform 700ms var(--ease-out),
    filter 300ms var(--ease-out);
}

.gcard:hover .gcard__media img {
  transform: scale(1.035);
}

.gcard__hover {
  position: absolute;
  right: 9px;
  bottom: 9px;
  display: grid;
  width: 28px;
  height: 28px;
  place-items: center;
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: 999px;
  color: #ffffff;
  background: rgba(8, 13, 22, 0.56);
  opacity: 0;
  transform: translateY(4px) scale(0.94);
  backdrop-filter: blur(10px);
  transition:
    opacity 200ms var(--ease-soft),
    transform 240ms var(--ease-out);
}

.gcard:hover .gcard__hover,
.gcard:focus-visible .gcard__hover {
  opacity: 1;
  transform: none;
}

.gcard__body {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 3px;
  padding: 0 2px;
}

.gcard__title {
  overflow: hidden;
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: 13.5px;
  font-weight: 600;
  letter-spacing: -0.005em;
  line-height: 1.45;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition: color var(--duration-fast) var(--ease-soft);
}

.gcard:hover .gcard__title {
  color: var(--accent);
}

.gcard__meta {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 5px;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.01em;
  line-height: 1.5;
  white-space: nowrap;
}

.gcard__dot {
  display: block;
  width: 6px;
  height: 6px;
  flex: 0 0 auto;
  border-radius: 50%;
}

.gcard__cat {
  color: var(--paper-muted);
  font-family: var(--font-display);
  font-size: 10.5px;
  font-weight: 500;
  letter-spacing: 0.02em;
}

.gcard__sep {
  opacity: 0.55;
}

.gcard__pages {
  color: var(--paper-faint);
}

.gcard__id {
  margin-left: auto;
  overflow: hidden;
  color: var(--paper-faint);
  font-size: 9px;
  letter-spacing: -0.02em;
  text-overflow: ellipsis;
  opacity: 0.8;
}

@media (hover: none) {
  .gcard__hover {
    display: none;
  }
}

@media (max-width: 619px) {
  .gcard {
    gap: 7px;
  }

  .gcard__body {
    padding-inline: 1px;
  }

  .gcard__title {
    font-size: 12.5px;
  }

  .gcard__cat {
    font-size: 10px;
  }

  .gcard__id {
    display: none;
  }

  .gallery-masonry__delete {
    height: 28px;
    padding: 0 7px;
  }

  .gallery-masonry__delete span {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .gcard__media,
  .gcard__media img,
  .gcard__hover {
    transition: none;
  }

  .gcard:hover .gcard__media {
    transform: none;
  }

  .gcard:hover .gcard__media img {
    transform: none;
  }
}
</style>
