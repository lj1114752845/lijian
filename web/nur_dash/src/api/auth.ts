import { request } from './http'
import type { CurrentUserVo, LoginResponse } from './types'
import { encryptLoginPassword, fetchPasswordPublicKey } from './loginPasswordCrypto'

export interface CaptchaChallenge {
  captchaId: string
  imageBase64: string
}

export function fetchCaptcha(): Promise<CaptchaChallenge> {
  return request<CaptchaChallenge>('/auth/captcha', { method: 'GET' }, { auth: false })
}

export async function login(
  empNo: string,
  password: string,
  captchaId: string,
  captchaCode: string,
): Promise<LoginResponse> {
  const key = await fetchPasswordPublicKey()
  const encrypted = await encryptLoginPassword(password, key.publicKey)
  return request<LoginResponse>(
    '/auth/login',
    {
      method: 'POST',
      body: JSON.stringify({ empNo, password: encrypted, captchaId, captchaCode }),
      headers: { 'X-Client-Time': String(Date.now()) },
    },
    { auth: false },
  )
}

export function logout(): Promise<null> {
  return request<null>('/auth/logout', {
    method: 'POST',
    body: '{}',
  })
}

export function fetchCurrentUser(): Promise<CurrentUserVo> {
  return request<CurrentUserVo>('/auth/me')
}

export function updateDefaultDept(defaultDeptId: number): Promise<CurrentUserVo> {
  return request<CurrentUserVo>('/auth/me/default-dept', {
    method: 'PATCH',
    body: JSON.stringify({ defaultDeptId }),
  })
}
