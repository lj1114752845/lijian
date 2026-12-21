/**
 * 记录时间戳统一口径：本地时区 `YYYY-MM-DDTHH:mm:ss`（无毫秒、无 Z 标记）。
 * 与脚本内置 `$now`（builtins.now）同形；禁止用 toISOString().slice(0,19)（UTC，
 * 东八区会与本地字段差 8 小时，落库/排序/体温单定位错位）。
 */
function pad2(n: number): string {
  return n < 10 ? `0${n}` : String(n)
}

/** 指定时刻 → 本地 ISO 形态（无时区标记） */
export function formatLocalIso(d: Date): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}T${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

/** 当前时刻 → 本地 ISO 形态（无时区标记） */
export function localNowIso(): string {
  return formatLocalIso(new Date())
}