import { computed, ref } from 'vue'
import { fetchPublicBranding } from '../api/public'

/** 未配置院方信息时的程序默认品牌 */
export const DEFAULT_BRAND_NAME = '立健护理系统平台'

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
  return (
    s.startsWith('https://') ||
    s.startsWith('http://') ||
    s.startsWith('/')
  )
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

/**
 * 公开品牌：登录页 / 顶栏 / 体温单页眉共用同一系统配置（HOSPITAL）。
 * 展示名未配时回退程序默认文案；体温单页眉只用已配置院名（不回退产品名）。
 */
export function usePublicBranding() {
  const displayName = computed(() => hospitalName.value || DEFAULT_BRAND_NAME)
  /** 系统配置已配的院名；空表示未配（体温单勿用产品默认名冒充） */
  const configuredHospitalName = computed(() => hospitalName.value)
  const logoSrc = computed(() => hospitalLogo.value || null)

  return {
    displayName,
    configuredHospitalName,
    logoSrc,
    captchaEnabled,
    brandingReady,
    ensureLoaded: loadBranding,
  }
}
