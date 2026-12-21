import type { Flag, SheetItemOptionData } from '../../types/config'
import { toFlag } from '../../utils/extBool'

/**
 * 元数据层实体：SheetItemOption（字段选项，对应 SheetItemOption 表）。
 */
export class SheetItemOption {
  readonly value: string
  readonly text: string
  readonly sortOrder: number
  readonly isDefault: Flag
  readonly weightedScore: number
  readonly allowAdditional: Flag
  /** 树形选项父节点 value；无则为根 */
  readonly parent: string | null

  constructor(data: SheetItemOptionData) {
    this.value = data.value
    this.text = data.text
    this.sortOrder = data.sortOrder ?? 0
    this.isDefault = toFlag(data.isDefault)
    this.weightedScore = data.weightedScore ?? 0
    this.allowAdditional = toFlag(data.allowAdditional)
    const p = data.parent
    this.parent = p == null || String(p).trim() === '' ? null : String(p)
  }

  toJSON(): SheetItemOptionData {
    return {
      value: this.value,
      text: this.text,
      sortOrder: this.sortOrder,
      isDefault: toFlag(this.isDefault),
      weightedScore: this.weightedScore,
      allowAdditional: toFlag(this.allowAdditional),
      ...(this.parent != null ? { parent: this.parent } : {}),
    }
  }
}
