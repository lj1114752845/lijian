import type { RecordData } from '../../types/record'
import type { Flag, SheetConfigData, SheetExtPropertiesData } from '../../types/config'
import { normalizeSheetExtFlags, toFlag } from '../../utils/extBool'
import { SheetItem } from './SheetItem'
import { SheetRecord } from './SheetRecord'

/**
 * 元数据层实体：Sheet（文书模板定义，对应 Sheet 表）。
 * 模板配置与填写记录分离：模板用 `enabled` 上下架；填写状态在 `record.status`。
 */
export class Sheet {
  readonly code: string
  readonly name: string
  readonly category: string | null
  /** 模板是否启用（0 停用 / 1 启用）。与 record.status 无关。 */
  readonly enabled: Flag
  readonly sortOrder: number
  readonly extProperties: SheetExtPropertiesData | null
  readonly tags: string | null
  readonly items: SheetItem[]
  /** 本次填写记录（运行时） */
  readonly record = new SheetRecord()

  private readonly itemIndex: Map<string, SheetItem>

  constructor(data: SheetConfigData) {
    this.code = data.code
    this.name = data.name
    this.category = data.category ?? null
    this.enabled = toFlag(data.enabled ?? 1)
    this.sortOrder = data.sortOrder ?? 0
    this.extProperties = normalizeSheetExtFlags(data.extProperties)
    this.tags = data.tags ?? null
    this.items = data.items.map((i) => new SheetItem(i))
    this.itemIndex = new Map(this.items.map((i) => [i.code, i]))
  }

  initRecord(patientId?: string | null, visitId?: string | null): void {
    this.record.reset(patientId, visitId)
    for (const item of this.items) {
      item.resetRuntime()
    }
  }

  importData(data: RecordData): void {
    this.record.importFrom(data.record)
    for (const item of this.items) {
      item.resetRuntime()
      const d = data.details[item.code]
      if (d) {
        item.data.value = d.value ?? null
        item.data.text = d.text ?? null
        item.data.additionalText = d.additionalText ?? null
        item.data.score = d.score ?? 0
      }
    }
  }

  markDraft(): void {
    this.record.markDraft()
  }

  markSubmitted(signerId?: string | null, signerName?: string | null): void {
    this.record.markSubmitted(signerId, signerName)
  }

  /** 总分重算：Σ item.data.score 写入 record.score；返回是否变化 */
  updateAccumulatedScore(): boolean {
    let total = 0
    for (const item of this.items) {
      total += item.data.score
    }
    if (this.record.score === total) return false
    this.record.score = total
    return true
  }

  get isDraft(): boolean {
    return this.record.isDraft
  }

  get isArchived(): boolean {
    return this.record.isArchived
  }

  /**
   * 记录序列化。无值且无文案且分值为 0 的字段不写入 details；
   * 仅有分值或补充说明仍导出。DataSource 不写入。
   * `changedOnly`：只导出本次会话改过的字段（含被清空的项）。不含 changed 标记。
   * 明细含 value / text / additionalText / score。
   */
  toData(options?: { changedOnly?: boolean }): RecordData {
    const changedOnly = options?.changedOnly === true
    const details: RecordData['details'] = {}
    for (const item of this.items) {
      if (item.controlType === 'DataSource') {
        continue
      }
      // TableSheet：父项只持久化子记录 id 列表（value），不进总分语义
      if (changedOnly) {
        if (item.data.changed !== 1) continue
      } else if (!item.data.shouldPersist) {
        continue
      }
      details[item.code] = {
        value: item.data.value,
        text: item.data.text,
        additionalText: item.data.additionalText,
        score: item.controlType === 'TableSheet' ? 0 : item.data.score,
        ...(item.mappingCode ? { mappingCode: item.mappingCode } : {}),
      }
    }
    return { record: this.record.toData(this.code), details }
  }

  toJSON(): SheetConfigData {
    return {
      code: this.code,
      name: this.name,
      category: this.category,
      enabled: this.enabled,
      sortOrder: this.sortOrder,
      extProperties: this.extProperties,
      tags: this.tags,
      items: this.items.map((i) => i.toJSON()),
    }
  }

  getItem(fieldCode: string): SheetItem | null {
    return this.itemIndex.get(fieldCode) ?? null
  }

  getSortedItems(): SheetItem[] {
    return [...this.items].sort((a, b) => a.sortOrder - b.sortOrder)
  }

  get ext(): SheetExtPropertiesData {
    return this.extProperties ?? {}
  }

  /** 纸质 Word 是否允许编辑；缺省否（只读保护） */
  get printEditable(): Flag {
    return toFlag(this.ext.PrintEditable)
  }
}
