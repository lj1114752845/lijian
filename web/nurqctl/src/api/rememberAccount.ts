const KEY = 'nurqctl-remember-account'

export function getRememberedAccount(): string | null {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw?.trim()) return null
    const parsed = JSON.parse(raw) as { empNo?: unknown }
    const empNo = typeof parsed.empNo === 'string' ? parsed.empNo.trim() : ''
    return empNo || null
  } catch {
    return null
  }
}

export function setRememberedAccount(empNo: string | null | undefined) {
  try {
    const account = (empNo ?? '').trim()
    if (!account) {
      localStorage.removeItem(KEY)
      return
    }
    localStorage.setItem(KEY, JSON.stringify({ empNo: account }))
  } catch {
    // ignore
  }
}
