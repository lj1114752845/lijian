/**
 * 字段值（填写明细）：
 * - value：编码/存储值（选项码，多选逗号分隔）
 * - text：显示文本（选项名或自由文本；不含「其他」手输）
 * - additionalText：「其他」类补充说明
 * - score：分项分值
 */
export interface FieldValue {
  value: string | null
  text: string | null
  additionalText?: string | null
  score?: number | null
  /**
   * 保存时快照的业务映射码（模板 item.mappingCode）。
   * 抽数用；回显可忽略。
   */
  mappingCode?: string | null
}

/** SQL / 脚本读取字段快照时的属性名 */
export type FieldAttr = 'value' | 'text' | 'additionalText' | 'score'

/** 按属性名读取字段快照（避免 obj[attr] 动态索引在 FieldValue 上报错） */
export function readFieldAttr(
  cell: FieldValue | null | undefined,
  attr: FieldAttr,
): string | number | null {
  if (!cell) return null
  if (attr === 'text') return cell.text ?? null
  if (attr === 'additionalText') return cell.additionalText ?? null
  if (attr === 'score') return cell.score ?? 0
  return cell.value ?? null
}

/** 文书实例主表（SheetRecord） */
export interface SheetRecordData {
  /**
   * 记录 id。护理库为 32 位 hex 字符串；历史/测试可能为 number。
   * 子文书行可在本地预生成（与落库 id 同一套）。
   */
  id?: string | number | null
  sheetCode: string
  patientId?: string | null
  visitId?: string | null
  recordTime?: string | null
  submitTime?: string | null
  /** 本次文书总得分 */
  score?: number | null
  status: RecordStatus
  signerId?: string | null
  signerName?: string | null
  signTime?: string | null
  extProperties?: Record<string, unknown> | null
  createTime?: string | null
  createBy?: string | null
  createName?: string | null
  updateTime?: string | null
  updateBy?: string | null
  updateName?: string | null
}

/** 记录状态：0/空=未保存，1=暂存，2=已保存（归档） */
export type RecordStatus = 0 | 1 | 2

/** 明细（SheetRecordDetail），按字段码索引 */
export type RecordDetails = Record<string, FieldValue>

/**
 * 记录完整形态（exportJSON / importJSON 的载体）。
 * - 单表 / 子行 Engine：仅 record + details
 * - 含 TableSheet 的父单（Form 组装）：另带 subSheets，按父项 code → 子 RecordData[]
 * - importJSON 忽略 subSheets（子行由宿主按 id 列表另开 Engine）
 */
export interface RecordData {
  record: SheetRecordData
  details: RecordDetails
  /**
   * 父单导出时附带的子文书（完整单份结构，与单行 exportJSON 相同）。
   * key = 父模板 TableSheet 项 code；value 顺序即表格行序。
   */
  subSheets?: Record<string, RecordData[]>
}
