/** 「12床 张三」；缺床/名时用 fallback（如诊疗号）；皆空返回 '' */
export function formatPatientLabel(
  bedNo?: string | null,
  name?: string | null,
  fallback?: string | null,
): string {
  const bed = (bedNo ?? '').trim()
  const nm = (name ?? '').trim()
  const fb = (fallback ?? '').trim()
  return [bed ? `${bed}床` : '', nm || fb].filter(Boolean).join(' ')
}

/** 本地墙钟展示到分钟（与护理端一致） */
export function formatDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  const pad = (n: number) => `${n}`.padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** 秒级墙钟：ISO `T`→空格后取前 19 位；空 → — */
export function formatTime(value: string | null | undefined): string {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 19)
}
