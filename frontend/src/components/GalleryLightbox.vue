<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'

import type { GalleryImage, GalleryOrientation } from '@/types/gallery'
import { safeHref } from '@/utils/sanitize'
import AppIcon from './AppIcon.vue'

const props = defineProps<{
  open: boolean
  images: GalleryImage[]
  startIndex: number
}>()

const emit = defineEmits<{
  close: []
}>()

const ORIENTATION_LABELS: Record<GalleryOrientation, string> = {
  landscape: '横幅',
  portrait: '竖幅',
  square: '方图',
}

const currentIndex = ref(0)
const dialog = ref<HTMLElement | null>(null)
const closeButton = ref<HTMLButtonElement | null>(null)

let previousFocus: HTMLElement | null = null

const image = computed<GalleryImage | null>(() => props.images[currentIndex.value] ?? null)
const hasMany = computed(() => props.images.length > 1)
const displayFormat = computed(() => {
  const url = image.value?.imageUrl ?? ''
  if (/\.webp(?:\?|$)/i.test(url)) return 'WebP'
  if (/\.(?:jpe?g)(?:\?|$)/i.test(url)) return 'JPEG'
  if (/\.png(?:\?|$)/i.test(url)) return 'PNG'
  return '图片'
})
const downloadName = computed(() => {
  const url = image.value?.imageUrl ?? ''
  const slug = image.value?.slug ?? 'gallery'
  if (/\.webp(?:\?|$)/i.test(url)) return `${slug}.webp`
  if (/\.(?:jpe?g)(?:\?|$)/i.test(url)) return `${slug}.jpg`
  if (/\.png(?:\?|$)/i.test(url)) return `${slug}.png`
  return slug
})

interface Rgb {
  r: number
  g: number
  b: number
}

function parseHex(hex: string): Rgb | null {
  const value = hex.replace('#', '')
  if (!/^[0-9a-fA-F]{6}$/.test(value)) return null
  return {
    r: parseInt(value.slice(0, 2), 16),
    g: parseInt(value.slice(2, 4), 16),
    b: parseInt(value.slice(4, 6), 16),
  }
}

function luminance(rgb: Rgb): number {
  return 0.2126 * rgb.r + 0.7152 * rgb.g + 0.0722 * rgb.b
}

function chroma(rgb: Rgb): number {
  return Math.max(rgb.r, rgb.g, rgb.b) - Math.min(rgb.r, rgb.g, rgb.b)
}

const stageColorVars = computed<Record<string, string>>(() => {
  const palette = image.value?.palette ?? []
  const parsed = palette
    .map((hex) => ({ hex, rgb: parseHex(hex) }))
    .filter((item): item is { hex: string; rgb: Rgb } => Boolean(item.rgb))
  if (!parsed.length) {
    return { '--stage-bg': '#111827', '--stage-tint': '#334155' }
  }
  // Stage glow: darkest swatch behind, the most vivid swatch as the tint.
  const darkest = [...parsed].sort((a, b) => luminance(a.rgb) - luminance(b.rgb))[0]
  const vivid = [...parsed].sort((a, b) => chroma(b.rgb) - chroma(a.rgb))[0]
  return {
    '--stage-bg': darkest.hex,
    '--stage-tint': vivid.hex,
  }
})

function formatBytes(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`
  return `${Math.max(1, Math.round(bytes / 1024))} KB`
}

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function preloadNeighbors(): void {
  const length = props.images.length
  if (length < 2) return
  for (const offset of [1, -1]) {
    const neighbor = props.images[(currentIndex.value + offset + length) % length]
    if (neighbor) {
      const preload = new Image()
      preload.src = neighbor.imageUrl
    }
  }
}

function go(delta: number): void {
  const length = props.images.length
  if (length < 2) return
  currentIndex.value = (currentIndex.value + delta + length) % length
  preloadNeighbors()
}

function goTo(index: number): void {
  const length = props.images.length
  if (length < 1) return
  currentIndex.value = ((index % length) + length) % length
  preloadNeighbors()
}

function getFocusable(): HTMLElement[] {
  if (!dialog.value) return []
  return Array.from(
    dialog.value.querySelectorAll<HTMLElement>(
      'a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])',
    ),
  ).filter((element) => element.getClientRects().length > 0)
}

function onKeydown(event: KeyboardEvent): void {
  if (!props.open) return

  if (event.key === 'Escape') {
    event.preventDefault()
    emit('close')
    return
  }
  if (event.key === 'ArrowRight') {
    event.preventDefault()
    go(1)
    return
  }
  if (event.key === 'ArrowLeft') {
    event.preventDefault()
    go(-1)
    return
  }
  if (event.key === 'Home') {
    event.preventDefault()
    goTo(0)
    return
  }
  if (event.key === 'End') {
    event.preventDefault()
    goTo(props.images.length - 1)
    return
  }
  if (event.key === 'Tab') {
    const focusable = getFocusable()
    if (!focusable.length) {
      event.preventDefault()
      return
    }
    const first = focusable[0]
    const last = focusable[focusable.length - 1]
    const active = document.activeElement
    const focusInside = dialog.value?.contains(active)
    if (event.shiftKey && (active === first || !focusInside)) {
      event.preventDefault()
      last.focus()
    } else if (!event.shiftKey && (active === last || !focusInside)) {
      event.preventDefault()
      first.focus()
    }
  }
}

function lockScroll(lock: boolean): void {
  document.documentElement.classList.toggle('gallery-lightbox-open', lock)
}

watch(
  () => props.open,
  async (open) => {
    if (open) {
      previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
      currentIndex.value = Math.min(
        Math.max(0, props.startIndex),
        Math.max(0, props.images.length - 1),
      )
      lockScroll(true)
      window.addEventListener('keydown', onKeydown)
      await nextTick()
      closeButton.value?.focus({ preventScroll: true })
      preloadNeighbors()
    } else {
      window.removeEventListener('keydown', onKeydown)
      lockScroll(false)
      const target = previousFocus
      previousFocus = null
      if (target && document.contains(target)) {
        target.focus({ preventScroll: true })
      }
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  lockScroll(false)
})
</script>

<template>
  <Teleport to="body">
    <Transition name="lightbox">
      <div
        v-if="open && image"
        class="lightbox"
        role="presentation"
        @click.self="emit('close')"
      >
        <div
          ref="dialog"
          class="lightbox__panel"
          role="dialog"
          aria-modal="true"
          aria-labelledby="gallery-lightbox-title"
        >
          <section class="lightbox__stage" :style="stageColorVars">
            <button
              v-if="hasMany"
              class="lightbox__nav lightbox__nav--prev"
              type="button"
              aria-label="上一幅"
              @click="go(-1)"
            >
              <AppIcon name="chevron-left" :size="23" />
            </button>

            <Transition name="lb-image" mode="out-in">
              <img
                :key="image.slug"
                class="lightbox__image"
                :src="image.imageUrl"
                :width="image.width"
                :height="image.height"
                :alt="`${image.title}，${image.category.label}色系`"
                draggable="false"
              />
            </Transition>

            <button
              v-if="hasMany"
              class="lightbox__nav lightbox__nav--next"
              type="button"
              aria-label="下一幅"
              @click="go(1)"
            >
              <AppIcon name="chevron-right" :size="23" />
            </button>

            <p class="lightbox__counter" aria-live="polite">
              <span>{{ pad(currentIndex + 1) }}</span>
              <i aria-hidden="true"></i>
              <span>{{ pad(images.length) }}</span>
            </p>
            <p class="lightbox__stage-title" aria-hidden="true">{{ image.subtitle }}</p>
          </section>

          <aside class="lightbox__info">
            <div class="lightbox__top">
              <span class="lightbox__kicker">GALLERY FILE <i>/</i> 藏品档案</span>
              <button
                ref="closeButton"
                class="lightbox__close"
                type="button"
                aria-label="关闭图片查看"
                @click="emit('close')"
              >
                <AppIcon name="close" :size="20" />
              </button>
            </div>

            <div class="lightbox__heading">
              <span
                class="lightbox__chip"
                :style="{ '--tone': image.category.tone, '--tint': image.category.tint }"
              >
                <i aria-hidden="true"></i>
                {{ image.category.label }} · {{ image.category.englishLabel }}
              </span>
              <h2 id="gallery-lightbox-title" class="lightbox__title">{{ image.title }}</h2>
              <p class="lightbox__subtitle">{{ image.subtitle }}</p>
            </div>

            <p class="lightbox__desc">{{ image.description }}</p>

            <dl class="lightbox__facts">
              <div>
                <dt>作者</dt>
                <dd>{{ image.author }}</dd>
              </div>
              <div>
                <dt>收藏夹</dt>
                <dd>{{ image.location }}</dd>
              </div>
              <div>
                <dt>入藏年份</dt>
                <dd>{{ image.year }}</dd>
              </div>
              <div>
                <dt>原始画幅</dt>
                <dd>
                  {{ image.width }} × {{ image.height }}
                  <small>· {{ ORIENTATION_LABELS[image.orientation] }}</small>
                </dd>
              </div>
              <div>
                <dt>原始文件</dt>
                <dd>{{ image.fileFormat }} <small>· {{ formatBytes(image.fileSize) }}</small></dd>
              </div>
              <div>
                <dt>组图</dt>
                <dd v-if="image.sourcePages > 1">第 {{ image.sourcePage }} / {{ image.sourcePages }} 幅</dd>
                <dd v-else>单幅</dd>
              </div>
            </dl>

            <div class="lightbox__palette">
              <span class="lightbox__label">色彩取样 <small>PALETTE</small></span>
              <ul class="lightbox__swatches" aria-label="画面配色">
                <li v-for="color in image.palette" :key="color">
                  <span :style="{ backgroundColor: color }" :title="color"></span>
                  <small>{{ color.toUpperCase() }}</small>
                </li>
              </ul>
            </div>

            <ul class="lightbox__tags" aria-label="关键词">
              <li v-for="tag in image.tags" :key="tag"># {{ tag }}</li>
            </ul>

            <div class="lightbox__spacer"></div>

            <div class="lightbox__actions">
              <div v-if="hasMany" class="lightbox__pagers">
                <button class="lb-btn lb-btn--ghost" type="button" @click="go(-1)">
                  <AppIcon name="chevron-left" :size="16" />
                  上一幅
                </button>
                <button class="lb-btn lb-btn--primary" type="button" @click="go(1)">
                  下一幅
                  <AppIcon name="chevron-right" :size="16" />
                </button>
              </div>
              <a
                class="lightbox__download"
                :href="safeHref(image.imageUrl) || undefined"
                :download="downloadName"
              >
                <AppIcon name="download" :size="16" />
                保存展示图
                <span>{{ displayFormat }} · 长边 1800</span>
              </a>
            </div>
          </aside>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.lightbox {
  position: fixed;
  z-index: 400;
  inset: 0;
  display: grid;
  padding: 24px;
  place-items: center;
  background: rgba(5, 8, 14, 0.82);
  backdrop-filter: blur(16px) saturate(120%);
}

.lightbox__panel {
  display: grid;
  width: min(1240px, calc(100vw - 48px));
  height: min(840px, calc(100dvh - 48px));
  grid-template-columns: minmax(0, 1fr) 386px;
  overflow: hidden;
  border-radius: 16px;
  background: var(--surface);
  box-shadow:
    0 40px 96px rgba(0, 0, 0, 0.55),
    0 0 0 1px rgba(255, 255, 255, 0.08);
}

.lightbox__stage {
  position: relative;
  display: flex;
  min-width: 0;
  min-height: 0;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  padding: 30px 74px 46px;
  isolation: isolate;
  background: #090d15;
}

.lightbox__stage::before {
  position: absolute;
  z-index: 0;
  inset: -32%;
  background:
    radial-gradient(circle at 28% 22%, var(--stage-tint) 0, transparent 47%),
    radial-gradient(circle at 76% 78%, var(--stage-bg) 0, transparent 54%);
  content: '';
  filter: blur(64px);
  opacity: 0.4;
  pointer-events: none;
}

.lightbox__image {
  position: relative;
  z-index: 1;
  display: block;
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: 100%;
  border-radius: 4px;
  object-fit: contain;
  box-shadow:
    0 22px 52px rgba(0, 0, 0, 0.5),
    0 0 0 1px rgba(255, 255, 255, 0.08);
  user-select: none;
}

.lightbox__nav {
  position: absolute;
  z-index: 3;
  top: 50%;
  display: grid;
  width: 44px;
  height: 44px;
  place-items: center;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 50%;
  color: #f5efe4;
  background: rgba(255, 255, 255, 0.09);
  transform: translateY(-50%);
  backdrop-filter: blur(12px);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft),
    transform var(--duration-mid) var(--ease-out);
}

.lightbox__nav:hover {
  border-color: #f5efe4;
  color: #141a23;
  background: #f5efe4;
}

.lightbox__nav:active {
  transform: translateY(-50%) scale(0.94);
}

.lightbox__nav:focus-visible {
  outline-color: #ffffff;
}

.lightbox__nav--prev {
  left: 18px;
}

.lightbox__nav--next {
  right: 18px;
}

.lightbox__counter {
  position: absolute;
  z-index: 3;
  bottom: 18px;
  left: 26px;
  display: flex;
  align-items: center;
  gap: 9px;
  color: rgba(246, 241, 231, 0.72);
  font-family: var(--font-mono);
  font-size: 10.5px;
  letter-spacing: 0.08em;
  line-height: 1;
}

.lightbox__counter i {
  display: block;
  width: 22px;
  height: 1px;
  background: rgba(246, 241, 231, 0.35);
}

.lightbox__stage-title {
  position: absolute;
  z-index: 3;
  right: 26px;
  bottom: 16px;
  max-width: 48%;
  overflow: hidden;
  color: rgba(246, 241, 231, 0.48);
  font-family: Georgia, 'Times New Roman', serif;
  font-size: 14px;
  font-style: italic;
  line-height: 1.4;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lightbox__info {
  display: flex;
  min-height: 0;
  flex-direction: column;
  padding: 25px 28px 23px;
  overflow-y: auto;
  background: var(--surface);
  overscroll-behavior: contain;
  scrollbar-width: thin;
}

.lightbox__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.lightbox__kicker {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.09em;
  line-height: 1.4;
}

.lightbox__kicker i {
  margin-inline: 4px;
  font-style: normal;
  opacity: 0.6;
}

.lightbox__close {
  display: grid;
  width: 36px;
  height: 36px;
  flex: 0 0 auto;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 50%;
  color: var(--paper-muted);
  background: var(--surface);
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft);
}

.lightbox__close:hover {
  border-color: var(--line-strong);
  color: var(--paper-bright);
  background: var(--surface-hover);
}

.lightbox__heading {
  margin-top: 20px;
}

.lightbox__chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 999px;
  color: var(--tone);
  background: var(--tint);
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.045em;
  line-height: 1.3;
}

.lightbox__chip i {
  display: block;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.lightbox__title {
  margin-top: 14px;
  color: var(--paper-bright);
  font-family: var(--font-display);
  font-size: clamp(26px, 2.3vw, 34px);
  font-weight: 650;
  letter-spacing: -0.02em;
  line-height: 1.25;
  text-wrap: balance;
}

.lightbox__subtitle {
  margin-top: 7px;
  color: var(--paper-muted);
  font-family: Georgia, 'Times New Roman', serif;
  font-size: 15px;
  font-style: italic;
  line-height: 1.4;
}

.lightbox__desc {
  margin-top: 18px;
  color: var(--paper-soft);
  font-size: 13.5px;
  line-height: 1.86;
  text-wrap: pretty;
}

.lightbox__facts {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 18px;
  margin-top: 20px;
  border-top: 1px solid var(--line);
}

.lightbox__facts > div {
  min-width: 0;
  padding: 11px 0 12px;
  border-bottom: 1px solid var(--line);
}

.lightbox__facts dt {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9.5px;
  letter-spacing: 0.08em;
  line-height: 1.3;
}

.lightbox__facts dd {
  margin: 4px 0 0;
  color: var(--paper-soft);
  font-size: 12.5px;
  font-weight: 500;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.lightbox__facts dd small {
  color: var(--paper-faint);
  font-size: 11px;
  font-weight: 400;
  white-space: nowrap;
}

.lightbox__palette {
  margin-top: 17px;
}

.lightbox__label {
  display: flex;
  align-items: baseline;
  gap: 7px;
  color: var(--paper-soft);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.lightbox__label small {
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-weight: 500;
  letter-spacing: 0.07em;
}

.lightbox__swatches {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 7px;
  margin-top: 9px;
}

.lightbox__swatches li {
  min-width: 0;
}

.lightbox__swatches li > span {
  display: block;
  height: 22px;
  border: 1px solid rgba(15, 17, 21, 0.1);
  border-radius: 4px;
}

.lightbox__swatches small {
  display: block;
  margin-top: 4px;
  overflow: hidden;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 7.5px;
  letter-spacing: -0.02em;
  line-height: 1.3;
  text-align: center;
  text-overflow: clip;
  white-space: nowrap;
}

.lightbox__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 12px;
  margin-top: 15px;
}

.lightbox__tags li {
  color: var(--paper-muted);
  font-size: 11.5px;
  line-height: 1.5;
}

.lightbox__spacer {
  min-height: 20px;
  flex: 1 1 auto;
}

.lightbox__actions {
  margin-top: 16px;
}

.lightbox__pagers {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.lb-btn {
  display: inline-flex;
  height: 40px;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border: 1px solid transparent;
  border-radius: 8px;
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  transition:
    color var(--duration-fast) var(--ease-soft),
    background-color var(--duration-fast) var(--ease-soft),
    border-color var(--duration-fast) var(--ease-soft);
}

.lb-btn--ghost {
  border-color: var(--line-strong);
  color: var(--paper);
  background: var(--surface);
}

.lb-btn--ghost:hover {
  border-color: var(--paper-faint);
  background: var(--surface-hover);
}

.lb-btn--primary {
  border-color: var(--accent);
  color: #ffffff;
  background: var(--accent);
}

.lb-btn--primary:hover {
  border-color: var(--accent-deep);
  background: var(--accent-deep);
}

.lightbox__download {
  display: flex;
  min-height: 31px;
  align-items: center;
  gap: 7px;
  margin-top: 10px;
  color: var(--paper-muted);
  font-size: 12px;
  font-weight: 500;
  line-height: 1.5;
  transition: color var(--duration-fast) var(--ease-soft);
}

.lightbox__download:hover {
  color: var(--accent);
}

.lightbox__download span {
  margin-left: auto;
  color: var(--paper-faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.01em;
  white-space: nowrap;
}

/* ---------- transitions ---------- */

.lightbox-enter-active,
.lightbox-leave-active {
  transition: opacity 220ms var(--ease-soft);
}

.lightbox-enter-active .lightbox__panel,
.lightbox-leave-active .lightbox__panel {
  transition:
    opacity 220ms var(--ease-soft),
    transform 280ms var(--ease-out);
}

.lightbox-enter-from,
.lightbox-leave-to {
  opacity: 0;
}

.lightbox-enter-from .lightbox__panel,
.lightbox-leave-to .lightbox__panel {
  opacity: 0;
  transform: translateY(12px) scale(0.978);
}

.lb-image-enter-active,
.lb-image-leave-active {
  transition:
    opacity 160ms var(--ease-soft),
    transform 220ms var(--ease-out);
}

.lb-image-enter-from {
  opacity: 0;
  transform: scale(0.985);
}

.lb-image-leave-to {
  opacity: 0;
  transform: scale(1.01);
}

@media (max-width: 960px) {
  .lightbox {
    padding: 12px;
  }

  .lightbox__panel {
    width: min(720px, calc(100vw - 24px));
    height: min(860px, calc(100dvh - 24px));
    grid-template-columns: 1fr;
    grid-template-rows: minmax(0, 1.08fr) minmax(0, 1fr);
    border-radius: 14px;
  }

  .lightbox__stage {
    padding: 18px 56px 34px;
  }

  .lightbox__nav {
    width: 38px;
    height: 38px;
  }

  .lightbox__nav--prev {
    left: 10px;
  }

  .lightbox__nav--next {
    right: 10px;
  }

  .lightbox__counter {
    bottom: 12px;
    left: 18px;
    font-size: 9.5px;
  }

  .lightbox__stage-title {
    display: none;
  }

  .lightbox__info {
    padding: 18px 22px 20px;
  }

  .lightbox__heading {
    margin-top: 14px;
  }

  .lightbox__title {
    font-size: 27px;
  }

  .lightbox__desc {
    margin-top: 13px;
    line-height: 1.76;
  }

  .lightbox__facts {
    margin-top: 15px;
  }
}

@media (max-width: 540px) {
  .lightbox {
    padding: 6px;
  }

  .lightbox__panel {
    width: calc(100vw - 12px);
    height: calc(100dvh - 12px);
    grid-template-rows: minmax(0, 0.98fr) minmax(0, 1.12fr);
    border-radius: 13px;
  }

  .lightbox__stage {
    padding: 12px 44px 28px;
  }

  .lightbox__nav {
    width: 34px;
    height: 34px;
  }

  .lightbox__nav--prev {
    left: 7px;
  }

  .lightbox__nav--next {
    right: 7px;
  }

  .lightbox__info {
    padding: 13px 16px 16px;
  }

  .lightbox__kicker {
    font-size: 8.5px;
    letter-spacing: 0.04em;
  }

  .lightbox__kicker i {
    display: none;
  }

  .lightbox__close {
    width: 32px;
    height: 32px;
  }

  .lightbox__heading {
    margin-top: 11px;
  }

  .lightbox__title {
    margin-top: 11px;
    font-size: 23px;
  }

  .lightbox__subtitle {
    margin-top: 4px;
    font-size: 13px;
  }

  .lightbox__desc {
    margin-top: 11px;
    font-size: 12.5px;
    line-height: 1.72;
  }

  .lightbox__facts {
    column-gap: 12px;
    margin-top: 12px;
  }

  .lightbox__facts > div {
    padding: 8px 0 9px;
  }

  .lightbox__facts dd {
    font-size: 11.5px;
  }

  .lightbox__palette {
    margin-top: 13px;
  }

  .lightbox__swatches li > span {
    height: 18px;
  }

  .lightbox__swatches small {
    font-size: 6.5px;
  }

  .lightbox__tags {
    margin-top: 11px;
  }

  .lightbox__spacer {
    min-height: 14px;
  }

  .lb-btn {
    height: 37px;
    font-size: 12px;
  }

  .lightbox__download {
    flex-wrap: wrap;
    gap: 4px 7px;
  }

  .lightbox__download span {
    margin-left: auto;
    font-size: 8px;
  }
}
</style>
