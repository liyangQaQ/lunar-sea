import axios from 'axios'

export const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
  timeout: 8000,
  headers: {
    Accept: 'application/json',
  },
})

let authToken: string | null = null

export function setAuthToken(token: string | null): void {
  authToken = token
}

http.interceptors.request.use((config) => {
  if (authToken) {
    config.headers.Authorization = `Bearer ${authToken}`
  }
  return config
})

export function getApiErrorMessage(error: unknown, fallback = '操作失败，请稍后再试'): string {
  if (axios.isAxiosError(error)) {
    const payload = error.response?.data as { message?: unknown } | undefined
    if (payload && typeof payload.message === 'string' && payload.message.trim()) {
      return payload.message
    }
    if (!error.response) {
      return '无法连接后端服务，请确认服务已启动'
    }
    if (error.response.status === 401) {
      return '登录状态已失效，请重新登录'
    }
    if (error.response.status === 404) {
      return '后端暂不支持该接口，请更新并重启后端服务'
    }
  }
  if (error instanceof Error && error.message) {
    return error.message
  }
  return fallback
}

export function isUnauthorized(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 401
}

/**
 * True only when the backend cannot be reached at all (connection refused,
 * offline, timeout). Unlike shouldUseMock, HTTP 5xx responses are excluded so
 * auth flows never silently divert real credentials into browser storage.
 */
export function isNetworkUnavailable(error: unknown): boolean {
  if (!axios.isAxiosError(error)) {
    return false
  }
  if (error.code === 'ERR_CANCELED') {
    return false
  }
  return !error.response
}

/**
 * Only network failures and 5xx responses fall back to the bundled sample.
 * Validation errors (400) and missing resources (404) must stay visible.
 */
export function shouldUseMock(error: unknown): boolean {
  if (!axios.isAxiosError(error)) {
    return false
  }
  if (error.code === 'ERR_CANCELED') {
    return false
  }
  return !error.response || error.response.status >= 500
}

export function isNotFound(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 404
}
