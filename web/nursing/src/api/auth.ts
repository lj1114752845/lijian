import { request } from './http'
import type { CurrentUserVo, LoginResponse } from './types'
import { encryptLoginPassword, fetchPasswordPublicKey } from '../utils/loginPasswordCrypto'

export interface CaptchaChallenge {
  captchaId: string
  imageBase64: string
}

export function fetchCaptcha(): Promise<CaptchaChallenge> {
  return request<CaptchaChallenge>('/auth/captcha', { method: 'GET' }, { auth: false })
}

/** 登录：先拉公钥加密口令，再 POST；Network 里 password 为密文。 */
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

export interface UpdateProfilePayload {
  phone?: string | null
  jobTitle?: string | null
  email?: string | null
}

export function updateProfile(payload: UpdateProfilePayload): Promise<CurrentUserVo> {
  return request<CurrentUserVo>('/auth/me', {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })
}

/** 本人改密：旧/新口令均 RSA 加密后提交。 */
export async function changePassword(oldPassword: string, newPassword: string): Promise<null> {
  const key = await fetchPasswordPublicKey()
  const [oldCipher, newCipher] = await Promise.all([
    encryptLoginPassword(oldPassword, key.publicKey),
    encryptLoginPassword(newPassword, key.publicKey),
  ])
  return request<null>('/auth/me/password', {
    method: 'PATCH',
    body: JSON.stringify({ oldPassword: oldCipher, newPassword: newCipher }),
  })
}

/** defaultDeptId 传 null 表示全院（仅 dataScope.all 账号）。 */
export function updateDefaultDept(defaultDeptId: number | null): Promise<CurrentUserVo> {
  return request<CurrentUserVo>('/auth/me/default-dept', {
    method: 'PATCH',
    body: JSON.stringify({ defaultDeptId }),
  })
}

/** 绑定头像 URL（先 uploadResource USER_AVATAR）；null/空串清除。 */
export function setAvatar(avatar: string | null): Promise<CurrentUserVo> {
  return request<CurrentUserVo>('/auth/me/avatar', {
    method: 'PATCH',
    body: JSON.stringify({ avatar }),
  })
}

export function clearAvatar(): Promise<CurrentUserVo> {
  return request<CurrentUserVo>('/auth/me/avatar', { method: 'DELETE' })
}
