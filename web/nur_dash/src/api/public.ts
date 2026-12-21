import { request } from './http'

export interface PublicBranding {
  hospitalName: string
  hospitalLogo: string
  captchaEnabled?: boolean
}

export function fetchPublicBranding(): Promise<PublicBranding> {
  return request('/public/branding', {}, { auth: false })
}
