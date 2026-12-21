/**
 * 移动嵌入页：同源 `/api` 由 Flutter `SheetEmbedServer` 代理并注入 Authorization。
 * accessToken 可选；宿主不再把 JWT 传入 bootstrap（防 WebView XSS 窃令牌）。
 */
let accessToken = ''

export function setAccessToken(token: string): void {
  accessToken = (token ?? '').trim()
}

export function getAccessToken(): string {
  return accessToken
}

export class ApiError extends Error {
  readonly code: number
  readonly status: number

  constructor(code: number, message: string, status: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

interface ApiResult<T> {
  code: number
  message?: string
  data?: T
}

const DEFAULT_TIMEOUT_MS = 30_000

export async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers)
  if (init.body && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)

  const timeoutMs = DEFAULT_TIMEOUT_MS
  const ctrl = new AbortController()
  const onAbort = () => ctrl.abort()
  const external = init.signal
  if (external) {
    if (external.aborted) ctrl.abort()
    else external.addEventListener('abort', onAbort, { once: true })
  }
  const timer = setTimeout(() => ctrl.abort(), timeoutMs)
  let res: Response
  try {
    res = await fetch(`/api${path}`, { ...init, headers, signal: ctrl.signal })
  } catch (e) {
    if (ctrl.signal.aborted && !external?.aborted) {
      throw new ApiError(0, '请求超时', 0)
    }
    throw new ApiError(0, e instanceof Error ? e.message : '网络异常', 0)
  } finally {
    clearTimeout(timer)
    external?.removeEventListener('abort', onAbort)
  }

  let body: ApiResult<T>
  try {
    body = (await res.json()) as ApiResult<T>
  } catch {
    throw new ApiError(res.status, res.status >= 500 ? '服务异常' : '服务响应异常', res.status)
  }
  if (res.status === 401 || body.code === 401) {
    throw new ApiError(401, body.message || '登录已过期', 401)
  }
  if (!res.ok) {
    throw new ApiError(body.code || res.status, body.message || `HTTP ${res.status}`, res.status)
  }
  if (body.code !== 1) {
    throw new ApiError(body.code, body.message || '请求失败', res.status)
  }
  return body.data as T
}
