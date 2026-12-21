import { request } from './http'

/** 匿名可读的品牌信息（登录页 / 顶栏可用）。 */
export interface PublicBranding {
  hospitalName: string
  /** 仅 URL（http(s) 或 / 开头） */
  hospitalLogo: string
  /** 登录验证码；缺省/未返回按 true */
  captchaEnabled?: boolean
}

export function fetchPublicBranding(): Promise<PublicBranding> {
  return request('/public/branding', {}, { auth: false })
}
