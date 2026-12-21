/** 登录「记住账号」：仅存工号到 localStorage；不存密码。 */
const KEY = 'nursing-remember-credentials'

export function getRememberedAccount(): string | null {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw?.trim()) return null
    const parsed = JSON.parse(raw) as { empNo?: unknown }
    const empNo = typeof parsed.empNo === 'string' ? parsed.empNo.trim() : ''
    if (!empNo) return null
    return empNo
  } catch {
    return null
  }
}

/** 勾选记住则写入工号；取消则清除。 */
export function setRememberedAccount(empNo: string | null | undefined) {
  try {
    const account = (empNo ?? '').trim()
    if (!account) {
      localStorage.removeItem(KEY)
      return
    }
    localStorage.setItem(KEY, JSON.stringify({ empNo: account }))
  } catch {
    // 隐私模式等写失败时忽略
  }
}
