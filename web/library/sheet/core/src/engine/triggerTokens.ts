/** triggerFields 保留字与 $DATA / $PARAM 路径规范化 */

import { logger } from '../utils/logger'

export const PARAM_TRIGGER = '$PARAM'
export const SCORE_TRIGGER = '$SCORE'
export const SHEET_TRIGGER = '$SHEET'
export const DATA_TRIGGER = '$DATA'

export function isParamTriggerToken(token: string): boolean {
  return /^\$PARAM\b/i.test(token.trim())
}

export function isScoreTriggerToken(token: string): boolean {
  return token.trim().toUpperCase() === SCORE_TRIGGER
}

export function isSheetTriggerToken(token: string): boolean {
  return token.trim().toUpperCase() === SHEET_TRIGGER
}

/** $DATA / $DATA.源.属性 / $DATA.表.列.value|text|score（中间档 $DATA.源 非法） */
export function isDataTriggerToken(token: string): boolean {
  return /^\$DATA\b/i.test(token.trim())
}

/**
 * 索引用规范 token：
 * - 保留字前缀大小写不敏感 → $PARAM / $SCORE / $SHEET / $DATA
 * - 后缀（param key / 源码 / 列码 / 字段码）大小写敏感，与配置代码一致
 * - 第四层属性 value|text|score 规范为小写
 * - $DATA.源（仅两段）非法，返回 null（建索引时跳过）
 */
export function normalizeTriggerToken(token: string): string | null {
  const t = token.trim()
  if (!t) return t
  const upper = t.toUpperCase()
  if (upper === SCORE_TRIGGER) return SCORE_TRIGGER
  if (upper === SHEET_TRIGGER) return SHEET_TRIGGER
  if (upper === PARAM_TRIGGER) return PARAM_TRIGGER
  if (upper === DATA_TRIGGER) return DATA_TRIGGER

  const paramMatch = t.match(/^\$PARAM\b(.*)$/i)
  if (paramMatch) {
    return PARAM_TRIGGER + paramMatch[1]
  }

  const dataMatch = t.match(/^\$DATA\b(.*)$/i)
  if (dataMatch) {
    const rest = dataMatch[1]
    if (!rest) return DATA_TRIGGER
    if (!rest.startsWith('.')) {
      logger.warn(`[trigger] invalid $DATA token "${t}", ignored`)
      return null
    }
    const parts = rest.slice(1).split('.')
    if (parts.length === 1) {
      logger.warn(
        `[trigger] "$DATA.${parts[0]}" is not supported (use $DATA / $DATA.源.属性 / $DATA.表.列.attr); ignored`,
      )
      return null
    }
    if (parts.length === 2) {
      // 源.属性 或 表.列（三层简写触发）
      return `${DATA_TRIGGER}.${parts[0]}.${parts[1]}`
    }
    if (parts.length === 3) {
      const attr = parts[2].toLowerCase()
      if (attr !== 'value' && attr !== 'text' && attr !== 'score') {
        logger.warn(`[trigger] $DATA 第四层须为 value|text|score: "${t}", ignored`)
        return null
      }
      return `${DATA_TRIGGER}.${parts[0]}.${parts[1]}.${attr}`
    }
    logger.warn(`[trigger] $DATA path too deep "${t}", ignored`)
    return null
  }

  // 普通字段码：原样（大小写敏感）
  return t
}

export function isReservedTriggerCollision(fieldCode: string): string | null {
  const u = fieldCode.trim().toUpperCase()
  if (u === 'PARAM' || u === '$PARAM') return PARAM_TRIGGER
  if (u === 'SCORE' || u === '$SCORE') return SCORE_TRIGGER
  if (u === 'SHEET' || u === '$SHEET') return SHEET_TRIGGER
  if (u === 'DATA' || u === '$DATA') return DATA_TRIGGER
  return null
}

/** $Param 全量替换时的触发 token（含 $PARAM 与变更过的 $PARAM.key） */
export function paramChangeTokens(
  prev: Record<string, unknown>,
  next: Record<string, unknown>,
): string[] {
  const tokens: string[] = []
  const prevKeys = new Set(Object.keys(prev))
  const nextKeys = new Set(Object.keys(next))
  let changed = false
  for (const k of nextKeys) {
    if (!prevKeys.has(k) || !Object.is(prev[k], next[k])) {
      tokens.push(`${PARAM_TRIGGER}.${k}`)
      changed = true
    }
  }
  for (const k of prevKeys) {
    if (!nextKeys.has(k)) {
      tokens.push(`${PARAM_TRIGGER}.${k}`)
      changed = true
    }
  }
  if (!changed) return []
  tokens.push(PARAM_TRIGGER)
  const seen = new Set<string>()
  const uniq: string[] = []
  for (const t of tokens) {
    if (seen.has(t)) continue
    seen.add(t)
    uniq.push(t)
  }
  return uniq
}
