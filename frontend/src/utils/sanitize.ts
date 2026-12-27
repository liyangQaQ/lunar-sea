import DOMPurify from 'dompurify'

const AVATAR_DATA_URL_PATTERN = /^data:image\/(png|jpeg|jpg|webp);base64,[A-Za-z0-9+/=]+$/
const MAX_AVATAR_DATA_LENGTH = 1_500_000
const MAX_REMOTE_URL_LENGTH = 2048

const CHAPTER_ALLOWED_TAGS = [
  'p',
  'br',
  'hr',
  'div',
  'span',
  'section',
  'article',
  'header',
  'footer',
  'aside',
  'h1',
  'h2',
  'h3',
  'h4',
  'h5',
  'h6',
  'blockquote',
  'pre',
  'code',
  'em',
  'strong',
  'b',
  'i',
  'u',
  's',
  'del',
  'sub',
  'sup',
  'small',
  'mark',
  'ruby',
  'rt',
  'rp',
  'rb',
  'ul',
  'ol',
  'li',
  'dl',
  'dt',
  'dd',
  'figure',
  'figcaption',
  'img',
  'table',
  'thead',
  'tbody',
  'tfoot',
  'tr',
  'th',
  'td',
  'caption',
]

const CHAPTER_ALLOWED_ATTR = [
  'class',
  'id',
  'src',
  'alt',
  'title',
  'width',
  'height',
  'loading',
  'decoding',
  'colspan',
  'rowspan',
  'lang',
  'dir',
]

export function sanitizeChapterHtml(html: string | null | undefined): string {
  if (!html) {
    return ''
  }
  return DOMPurify.sanitize(html, {
    ALLOWED_TAGS: CHAPTER_ALLOWED_TAGS,
    ALLOWED_ATTR: CHAPTER_ALLOWED_ATTR,
    ALLOW_DATA_ATTR: false,
    ALLOW_ARIA_ATTR: false,
    ALLOWED_URI_REGEXP: /^(?:\/(?!\/)|https?:\/\/)/i,
  })
}

export function safeHref(url: string | null | undefined): string {
  if (!url) {
    return ''
  }
  const value = url.trim()
  if (!value || /[\u0000-\u001f\u007f]/.test(value)) {
    return ''
  }
  if (value.startsWith('/') && !value.startsWith('//') && !value.startsWith('/\\')) {
    return value
  }
  try {
    const parsed = new URL(value)
    if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
      return value
    }
  } catch {
    return ''
  }
  return ''
}

export function safeAvatarUrl(url: string | null | undefined): string | null {
  if (!url) {
    return null
  }
  const value = url.trim()
  if (!value || /[\u0000-\u001f\u007f]/.test(value)) {
    return null
  }
  if (value.length <= MAX_AVATAR_DATA_LENGTH && AVATAR_DATA_URL_PATTERN.test(value)) {
    return value
  }
  if (value.startsWith('/') && !value.startsWith('//') && !value.startsWith('/\\')) {
    return value
  }
  if (value.startsWith('https://') && value.length <= MAX_REMOTE_URL_LENGTH) {
    try {
      const parsed = new URL(value)
      if (parsed.protocol === 'https:' && parsed.hostname && !parsed.username && !parsed.password) {
        return value
      }
    } catch {
      return null
    }
  }
  return null
}

export function safeRedirectPath(raw: unknown, fallback = '/account'): string {
  const value = Array.isArray(raw) ? raw[0] : raw
  if (typeof value !== 'string') {
    return fallback
  }
  if (
    !value.startsWith('/') ||
    value.startsWith('//') ||
    value.startsWith('/\\') ||
    /[\u0000-\u001f\u007f]/.test(value)
  ) {
    return fallback
  }
  const path = value.split('?')[0]
  return path === '/login' || path === '/register' ? fallback : value
}
