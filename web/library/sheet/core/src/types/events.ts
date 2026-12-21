import type { Flag } from './config'
import type { SheetItemOption } from '../entities/meta/SheetItemOption'
import type { RecordData } from './record'

/**
 * 引擎对外通知。
 * - 字段校验错误：onValidationChange(fieldCode, …) → item.errors
 * - 按钮脚本 validate/message：onMessage（全局提示，不写入字段 errors）
 */
export interface SheetListener {
  onFieldChange?(
    fieldCode: string,
    value: string | null,
    text: string | null,
    additionalText: string | null,
  ): void
  onVisibilityChange?(fieldCode: string, visible: Flag): void
  onValidationChange?(fieldCode: string, isValid: boolean, errors: string[]): void
  onMessage?(type: 'success' | 'error', message: string): void
  onScoreChange?(score: number): void
  onOptionsChange?(fieldCode: string, options: SheetItemOption[]): void
  onStyleChange?(fieldCode: string, style: Record<string, unknown> | null): void
  onReadonlyChange?(fieldCode: string, readonly: Flag): void
  onRequiredChange?(fieldCode: string, required: Flag): void
  onRecordChange?(record: RecordData | null): void
  onLoading?(loading: boolean): void
  /**
   * `$Data` 属性变更（DataSource 灌袋 / TableSheet 列投影等）。
   * source=源码（如表项 code），prop=属性（如列码），value=新值（列投影多为数组）。
   */
  onDataChange?(sourceCode: string, prop: string, value: unknown): void
}
