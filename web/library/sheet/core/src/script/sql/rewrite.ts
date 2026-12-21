import { logger } from '../../utils/logger'
import { tokenize } from './tokenizer'
import type { Token } from './tokenizer'

/**
 * 模板 SQL 方言改写：把自定义语法改写为标准 SQL，交给 sql.js 执行。
 * - `@Item.0010.Value` → ITEM_FIELD('0010','value')
 * - `@VTALS.体温`      → CROSS_FIELD('VTALS','体温')
 * - `$Param.deptCode`  → PARAM('deptCode')
 * - `$Score`           → SHEET_SCORE()
 * - `$now()` / `$calcBMI(...)` → F_NOW() / F_CALC_BMI(...)
 * 其余 token（CASE WHEN / IN / UNION ALL / 字符串 / 运算符）原样保留。
 */

const BUILTIN_SQL_NAMES: Record<string, string> = {
  now: 'F_NOW',
  formatDate: 'F_FORMAT_DATE',
  addDays: 'F_ADD_DAYS',
  sum: 'F_SUM',
  avg: 'F_AVG',
  max: 'F_MAX',
  min: 'F_MIN',
  join: 'F_JOIN',
  round: 'F_ROUND',
  iif: 'F_IIF',
  coalesce: 'F_COALESCE',
  concat: 'F_CONCAT',
  contains: 'F_CONTAINS',
  substr: 'F_SUBSTR',
  calcBMI: 'F_CALC_BMI',
  bmiCategory: 'F_BMI_CATEGORY',
  riskLevel: 'F_RISK_LEVEL',
}

/** 单引号字符串转义（'' 转义） */
function quote(value: string): string {
  return `'${value.replace(/'/g, "''")}'`
}

function rewriteRef(t: Token): string {
  const parts = String(t.value).split('.')
  const head = parts[0] ?? ''
  if (head.toUpperCase() === 'ITEM') {
    const code = parts[1] ?? ''
    const attr = (parts[2] ?? 'Value').toLowerCase()
    const mapped =
      attr === 'text'
        ? 'text'
        : attr === 'additionaltext'
          ? 'additionalText'
          : attr === 'score'
            ? 'score'
            : 'value'
    return `ITEM_FIELD(${quote(code)}, ${quote(mapped)})`
  }
  return `CROSS_FIELD(${quote(head)}, ${quote(parts.slice(1).join('.'))})`
}

function rewriteParam(t: Token): string {
  const raw = String(t.value)
  const dot = raw.indexOf('.')
  const name = dot >= 0 ? raw.slice(0, dot) : raw
  const member = dot >= 0 ? raw.slice(dot + 1) : null
  if (name.toUpperCase() === 'PARAM') {
    if (!member) {
      logger.warn(`[sql-rewrite] $Param missing member: $${raw}`)
      return 'NULL'
    }
    return `PARAM(${quote(member)})`
  }
  if (name.toUpperCase() === 'DATA') {
    if (!member) {
      logger.warn(`[sql-rewrite] $Data missing member: $${raw}`)
      return 'NULL'
    }
    const parts = member.split('.')
    const source = parts[0] ?? ''
    const prop = parts[1] ?? ''
    const attr = parts[2] ?? ''
    // 三层：$Data.源.属性；四层：$Data.表项.列码.value|text|score
    if (!source || !prop || parts.length > 3) {
      logger.warn(
        `[sql-rewrite] $Data expects $Data.源.属性 or $Data.表.列.value|text|score: $${raw}`,
      )
      return 'NULL'
    }
    if (parts.length === 3) {
      const a = attr.toLowerCase()
      if (a !== 'value' && a !== 'text' && a !== 'score') {
        logger.warn(`[sql-rewrite] $Data 第四层须为 value|text|score: $${raw}`)
        return 'NULL'
      }
      return `DATA(${quote(source)}, ${quote(prop)}, ${quote(a)})`
    }
    return `DATA(${quote(source)}, ${quote(prop)})`
  }
  if (name.toUpperCase() === 'SCORE') {
    if (member) {
      logger.warn(`[sql-rewrite] $Score has no member; ignored: $${raw}`)
    }
    return 'SHEET_SCORE()'
  }
  const fn = BUILTIN_SQL_NAMES[name]
  if (fn) return fn
  logger.warn(`[sql-rewrite] unknown $-reference: $${raw}`)
  return 'NULL'
}

export function rewriteTemplateSql(sqlText: string): string {
  const tokens = tokenize(sqlText)
  let result = ''
  let prev: Token | null = null
  for (const t of tokens) {
    if (t.type === 'eof') break
    let text: string
    switch (t.type) {
      case 'ref':
        text = rewriteRef(t)
        break
      case 'param':
        text = rewriteParam(t)
        break
      case 'string':
        text = quote(String(t.value))
        break
      case 'word':
        text = String(t.value)
        break
      case 'number':
        text = String(t.value)
        break
      case 'op':
        text = String(t.value)
        break
    }
    // 智能空格：')' / ',' 前不加；$fn / @ref 调用的 '(' 紧贴（CAST 等关键字保留空格亦可）
    const noSpaceBefore =
      text === ')' ||
      text === ',' ||
      (text === '(' && (prev?.type === 'param' || prev?.type === 'ref'))
    const noSpaceAfterPrev = prev?.type === 'op' && prev.value === '('
    if (result !== '' && !noSpaceBefore && !noSpaceAfterPrev) result += ' '
    result += text
    prev = t
  }
  return result
}
