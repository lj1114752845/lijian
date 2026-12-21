import { computed, ref } from 'vue'
import { fetchPublicBranding } from '../api/public'

export const DEFAULT_BRAND_NAME = '护理大屏'

const hospitalName = ref('')
const hospitalLogo = ref('')
/** 拉取失败时的安全默认：须验证码。未就绪前登录页勿展示验证码框。 */
const captchaEnabled = ref(true)
/** 至少完成过一次公开 branding 拉取（成功或失败） */
const brandingReady = ref(false)
let loaded = false
let loading: Promise<void> | null = null
/** 递增序号：丢弃被 force 抢先的过期响应 */
let loadSeq = 0

function isLogoUrl(raw: string): boolean {
  const s = raw.trim()
  if (!s) return false
  return s.startsWith('https://') || s.startsWith('http://') || s.startsWith('/')
}

/** @param force 登录页用：配置改完后无需整页刷新即可拿到最新开关 */
async function loadBranding(force = false): Promise<void> {
  if (!force && loaded) return
  if (loading) {
    if (!force) return loading
    await loading
  }
  if (!force && loaded) return

  const seq = ++loadSeq
  const task = (async () => {
    try {
      const b = await fetchPublicBranding()
      if (seq !== loadSeq) return
      hospitalName.value = (b.hospitalName ?? '').trim()
      const logo = (b.hospitalLogo ?? '').trim()
      hospitalLogo.value = isLogoUrl(logo) ? logo : ''
      captchaEnabled.value = b.captchaEnabled !== false
    } catch {
      if (seq !== loadSeq) return
      hospitalName.value = ''
      hospitalLogo.value = ''
      captchaEnabled.value = true
    } finally {
      if (seq === loadSeq) {
        loaded = true
        brandingReady.value = true
        loading = null
      }
    }
  })()
  loading = task
  return task
}

export function usePublicBranding() {
  const displayName = computed(() => hospitalName.value || DEFAULT_BRAND_NAME)
  const logoSrc = computed(() => hospitalLogo.value || null)
  return {
    displayName,
    logoSrc,
    captchaEnabled,
    brandingReady,
    ensureLoaded: loadBranding,
  }
}
