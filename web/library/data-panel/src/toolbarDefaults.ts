import type { DataPanelToolbarControl } from './types'
import {
  applyDateRangeParams,
  defaultRangeValue,
  normalizeDefaultDays,
  rangeDayCount,
} from './toolbarDateRange'

function dateRangeDefaultPacked(c: DataPanelToolbarControl): string {
  const explicit = c.default?.trim()
  if (explicit) return explicit
  return defaultRangeValue(normalizeDefaultDays(c.defaultDays, 7))
}

export function defaultToolbarParams(
  toolbar: DataPanelToolbarControl[] | undefined,
): Record<string, string> {
  const out: Record<string, string> = {}
  if (!toolbar?.length) return out
  for (const c of toolbar) {
    if (c.type === 'dateRange') {
      applyDateRangeParams(out, c.key, dateRangeDefaultPacked(c))
      continue
    }
    if (c.default != null) {
      out[c.key] = c.default
      continue
    }
    if (c.options?.length) {
      out[c.key] = c.options[0]!.value
      continue
    }
    if (c.optionsFrom?.emptyLabel != null) {
      out[c.key] = c.optionsFrom.emptyValue ?? ''
    }
  }
  return out
}

export function mergeToolbarParams(
  toolbar: DataPanelToolbarControl[],
  prev: Record<string, string> | undefined,
): Record<string, string> {
  const defaults = defaultToolbarParams(toolbar)
  if (!prev) return defaults
  const next: Record<string, string> = {}
  for (const c of toolbar) {
    const old = prev[c.key]
    if (c.type === 'dateRange') {
      const defPacked = defaults[c.key]!
      const oldPacked = old?.includes(',') ? old : null
      // 无旧值 → 用配置默认
      // 有显式 default 字符串 → 仅当旧值缺失时用默认（用户改过的区间保留）
      // 仅 defaultDays：若旧区间天数 ≠ 配置天数，视为配置已改，重套默认（修 defaultDays 改了不生效）
      if (!oldPacked) {
        applyDateRangeParams(next, c.key, defPacked)
      } else if (c.default?.trim()) {
        applyDateRangeParams(next, c.key, oldPacked)
      } else {
        const want = normalizeDefaultDays(c.defaultDays, 7)
        const got = rangeDayCount(oldPacked)
        applyDateRangeParams(next, c.key, got === want ? oldPacked : defPacked)
      }
      continue
    }
    if (c.optionsFrom) {
      next[c.key] = old != null ? old : defaults[c.key]!
      continue
    }
    const opts = c.options ?? []
    next[c.key] =
      old != null && opts.some((o) => o.value === old) ? old : defaults[c.key]!
  }
  return next
}
