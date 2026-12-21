import {
  clearSession,
  getSession,
  hasSession,
  notifySessionExpired,
  saveSession,
} from './sessionStore'
import type { ApiResult, CurrentUserVo, LoginResponse } from './types'

const BASE_URL = '/api'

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

interface RequestOptions {
  auth?: boolean
  expireOnFail?: boolean
}

let refreshPromise: Promise<boolean> | null = null
let hydratePromise: Promise<boolean> | null = null

async function refreshTokens(): Promise<boolean> {
  try {
    const res = await fetch(`${BASE_URL}/auth/refresh`, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        'X-Client-Channel': 'DASH',
      },
      body: '{}',
    })
    if (!res.ok) return false
    const body = (await res.json()) as ApiResult<LoginResponse>
    if (body.code !== 1 || !body.data?.user) return false
    saveSession({
      ...body.data,
      accessToken: '',
      refreshToken: '',
    })
    return true
  } catch {
    return false
  }
}

function buildInit(init: RequestInit, auth: boolean): RequestInit {
  const headers = new Headers(init.headers)
  if (init.body && !headers.has('Content-Type') && !(init.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json')
  }
  headers.set('X-Client-Channel', 'DASH')
  if (auth) {
    const token = getSession()?.accessToken
    if (token) headers.set('Authorization', `Bearer ${token}`)
  }
  return { ...init, headers, credentials: 'include' }
}

async function parseBody<T>(res: Response): Promise<ApiResult<T>> {
  try {
    return (await res.json()) as ApiResult<T>
  } catch {
    throw new ApiError(res.status, res.status >= 500 ? '服务异常' : '服务响应异常', res.status)
  }
}

export async function request<T>(
  path: string,
  init: RequestInit = {},
  options: RequestOptions = {},
): Promise<T> {
  const auth = options.auth ?? true
  const expireOnFail = options.expireOnFail ?? true
  let res = await fetch(`${BASE_URL}${path}`, buildInit(init, auth))

  if (auth && res.status === 401) {
    refreshPromise ??= refreshTokens().finally(() => {
      refreshPromise = null
    })
    const refreshed = await refreshPromise
    if (!refreshed) {
      if (expireOnFail) notifySessionExpired()
      throw new ApiError(401, '登录已过期，请重新登录', 401)
    }
    res = await fetch(`${BASE_URL}${path}`, buildInit(init, auth))
    if (res.status === 401) {
      if (expireOnFail) notifySessionExpired()
      throw new ApiError(401, '登录已过期，请重新登录', 401)
    }
  }

  const body = await parseBody<T>(res)
  if (body.code !== 1) {
    throw new ApiError(body.code, body.message || '请求失败', res.status)
  }
  if (!res.ok) {
    throw new ApiError(res.status, body.message || `请求失败（${res.status}）`, res.status)
  }
  return body.data as T
}

export function ensureHydrated(): Promise<boolean> {
  if (hasSession()) return Promise.resolve(true)
  hydratePromise ??= (async () => {
    try {
      const user = await request<CurrentUserVo>('/auth/me', {}, { expireOnFail: false })
      saveSession({
        accessToken: '',
        refreshToken: '',
        tokenType: 'Bearer',
        expiresIn: 0,
        user,
      })
      return true
    } catch {
      clearSession()
      return false
    } finally {
      hydratePromise = null
    }
  })()
  return hydratePromise
}
