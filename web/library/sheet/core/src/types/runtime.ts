import type { FieldValue } from './record'

/**
 * 脚本运行时上下文（文档 5.8、5.10：ctx / 字段访问器 / 跨文书引用）
 */

/** 注入脚本的 ctx.context（ctx.context.sheetCode 等） */
export interface ScriptContextInfo {
  sheetCode: string
  recordId: string | null
  patientId: string | null
  visitId: string | null
  recordTime: string | null
  status: number
  /** 文书总分（Σ 分项分；与 $Score / triggerFields $SCORE 同源） */
  score: number
}

/** 注入脚本的 ctx 对象 */
export interface ScriptCtx {
  context: ScriptContextInfo
  /** 执行时刻的全字段快照 */
  fields: Record<string, FieldValue>
  param: Record<string, unknown>
}

/** 脚本内 {code} 访问器返回形态（{0040}.value / {c}.text / {c}.score） */
export interface FieldAccessor {
  code: string
  value: string | null
  text: string | null
  additionalText: string | null
  score: number
}

/** 脚本种类（决定执行路径与返回值处理；dataExpr 为 Item 唯一数据脚本） */
export type ScriptKind = 'optionSource' | 'preload' | 'uiExpr' | 'dataExpr'

/** 脚本方言（serSql = SerSQL: 前缀，路由服务器执行） */
export type ScriptDialect = 'js' | 'sql' | 'serSql'
