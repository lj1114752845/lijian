import type { ScriptDialect } from '../types/runtime'

/** 剥前置空白与 SQL 注释，便于识别 SELECT / WITH */
function stripLeadingSqlNoise(s: string): string {
  let cur = s
  for (;;) {
    const next = cur
      .replace(/^\s+/, '')
      .replace(/^--[^\n]*(?:\n|$)/, '')
      .replace(/^\/\*[\s\S]*?\*\//, '')
    if (next === cur) return next
    cur = next
  }
}

/**
 * 脚本方言识别（按前缀，新增方言只需新增前缀）：
 * - `JS:` 前缀 → JavaScript（剥前缀执行）
 * - `SerSQL:` 前缀 → SQL 文本路由服务器执行（ServerSqlExecutor）
 * - `SELECT` / `WITH` 开头（可前置空白与注释）→ SQL 模板（内部 sql.js 执行）
 * - 其余 → 默认 JS
 */
export function detectDialect(script: string | null | undefined): ScriptDialect | null {
  const s = script?.trim()
  if (!s) return null
  if (/^SerSQL\s*:/i.test(s)) return 'serSql'
  if (/^JS\s*:/i.test(s)) return 'js'
  if (/^(SELECT|WITH)\b/i.test(stripLeadingSqlNoise(s))) return 'sql'
  return 'js'
}

/** 剥离 JS 脚本的 "JS:" 前缀 */
export function stripJsPrefix(script: string): string {
  return script.replace(/^JS\s*:/i, '').trimStart()
}

/** 剥离 SerSQL 脚本的 "SerSQL:" 前缀（服务器执行器收到纯 SQL） */
export function stripSerSqlPrefix(script: string): string {
  return script.replace(/^SerSQL\s*:/i, '').trimStart()
}
