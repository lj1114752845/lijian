import type { Flag, ItemExtPropertiesData, SheetItemData } from '../../types/config'
import type { ScriptKind } from '../../types/runtime'
import { normalizeItemExtFlags, toFlag, isFlagOn } from '../../utils/extBool'
import { SheetItemOption } from './SheetItemOption'

/**
 * 字段运行时数据状态（value / text / additionalText + 分项分值）。
 * 由用户输入、preload / dataExpr、默认选项、选项加权分写入。
 * 进入记录序列化（Sheet.toData 的 details）。
 */
export class SheetItemValues {
  /** 存储值/编码（统计用） */
  value: string | null = null
  /** 显示文本（选项名或自由文本；不含「其他」手输） */
  text: string | null = null
  /** 「其他」类补充说明 */
  additionalText: string | null = null
  /** 分项分值：选中项加权累积，或 dataExpr 显式写入 */
  score = 0
  /**
   * 本次会话是否改过：1 已变化 / 0 未变化。不进导出 JSON、不提交服务器。
   * 初始化回填与导入保持 0；就绪后 value、text、补充说明或分值真正变化才置 1。
   */
  changed: 0 | 1 = 0

  reset(): void {
    this.value = null
    this.text = null
    this.additionalText = null
    this.score = 0
    this.changed = 0
  }

  /** 是否为空：value、text 均为 null 或 ''（必填校验用）。仅有脚本分值仍算未填。 */
  get isEmpty(): boolean {
    return isBlank(this.value) && isBlank(this.text)
  }

  /** 是否写入 details：有值/文案/补充说明，或分值非 0 */
  get shouldPersist(): boolean {
    return !this.isEmpty || !isBlank(this.additionalText) || this.score !== 0
  }

  /**
   * 按当前选中值从选项列表累积分项分（单选取选中项，多选逗号分隔取各项之和）。
   * 无 dataExpr 字段的默认分值算法；value 为空时结果为 0。
   */
  calcSelectedScore(options: SheetItemOption[]): number {
    const selected = new Set(
      (this.value ?? '')
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean),
    )
    let total = 0
    for (const option of options) {
      if (selected.has(option.value)) total += option.weightedScore
    }
    return total
  }
}

/**
 * 字段运行时 UI 状态（显隐 / 必填 / 只读 / 样式）。
 * 由静态 extProperties 初始化，再由 uiExpr 的 visible、required、readonly、style 覆盖。
 * 不进入记录序列化（toData / toJSON）。
 */
export class SheetItemUi {
  /** 0 隐藏 / 1 显示 */
  visible: Flag = 1
  /** 0 非必填 / 1 必填 */
  required: Flag = 0
  /** 0 可编 / 1 只读 */
  isReadonly: Flag = 0
  style: Record<string, unknown> | null = null

  reset(init?: { visible?: unknown; required?: unknown; isReadonly?: unknown }): void {
    this.visible = toFlag(init?.visible, 1)
    this.required = toFlag(init?.required, 0)
    this.isReadonly = toFlag(init?.isReadonly, 0)
    this.style = null
  }
}

function isBlank(v: string | null): boolean {
  return v === null || v === ''
}

/**
 * 元数据层实体：SheetItem（模板字段定义，对应 SheetItem 表）。
 */
export class SheetItem {
  readonly code: string
  readonly caption: string
  readonly controlType: SheetItemData['controlType']
  readonly sortOrder: number
  readonly groupName: string | null
  readonly mappingCode: string | null
  readonly optionSourceScript: string | null
  readonly preloadScript: string | null
  readonly triggerFields: string | null
  readonly uiExpr: string | null
  readonly dataExpr: string | null
  readonly extProperties: ItemExtPropertiesData | null
  readonly staticOptions: SheetItemOption[]

  readonly data = new SheetItemValues()
  readonly ui = new SheetItemUi()
  options: SheetItemOption[] = []
  errors: string[] = []
  /**
   * 表格行 CE 绑定用临时 conceptId（仅内存，不进 toJSON / details 键）。
   * 普通单表保持 null；表格行 Engine 由 assignTempCodesForRow 写入。
   */
  tempCode: string | null = null

  constructor(data: SheetItemData) {
    this.code = data.code
    this.caption = data.caption
    this.controlType = data.controlType
    this.sortOrder = data.sortOrder ?? 0
    this.groupName = data.groupName ?? null
    this.mappingCode = data.mappingCode?.trim() || null
    this.optionSourceScript = data.optionSourceScript ?? null
    this.preloadScript = data.preloadScript ?? null
    this.triggerFields = data.triggerFields ?? null
    this.uiExpr = data.uiExpr ?? null
    this.dataExpr = data.dataExpr ?? null
    this.extProperties = normalizeItemExtFlags(data.extProperties)
    this.staticOptions = (data.options ?? []).map((o) => new SheetItemOption(o))
  }

  resetRuntime(): void {
    this.data.reset()
    this.ui.reset({
      visible: this.isHidden ? 0 : 1,
      required: this.ext.Required,
      isReadonly: this.ext.ReadOnly,
    })
    this.options = []
    this.errors = []
    this.tempCode = null
  }

  getScript(kind: ScriptKind): string | null {
    // TableSheet 容器项禁止脚本（即使库里误存了脚本）
    if (this.controlType === 'TableSheet') return null
    switch (kind) {
      case 'optionSource':
        return this.optionSourceScript
      case 'preload':
        return this.preloadScript
      case 'uiExpr':
        return this.uiExpr
      case 'dataExpr':
        return this.dataExpr
    }
  }

  /** TableSheet：子文书模板编码 */
  get childSheetCode(): string | null {
    const raw = this.ext.childSheetCode
    if (raw == null) return null
    const s = String(raw).trim()
    return s.length ? s : null
  }

  getTriggerFields(): string[] {
    return (this.triggerFields ?? '')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)
  }

  getStaticOptions(): SheetItemOption[] {
    return [...this.staticOptions].sort((a, b) => a.sortOrder - b.sortOrder)
  }

  getDefaultOption(): SheetItemOption | null {
    return (
      this.options.find((o) => isFlagOn(o.isDefault)) ??
      this.getStaticOptions().find((o) => o.isDefault === 1) ??
      null
    )
  }

  get ext(): ItemExtPropertiesData {
    return this.extProperties ?? {}
  }

  get isHidden(): Flag {
    // Hidden 类型始终视为隐藏（不依赖 ext.Hide）
    if (this.controlType === 'Hidden') return 1
    return toFlag(this.ext.Hide)
  }

  get hideClear(): Flag {
    return toFlag(this.ext.HideClear)
  }

  get placeholder(): string {
    return this.ext.Placeholder ?? ''
  }

  /** 后缀单位；空则 CE 轨用版式 postText */
  get unit(): string {
    return this.ext.Unit ?? ''
  }

  get customRegex(): string | null {
    return this.ext.CustomRegex ?? null
  }

  get customRegexMessage(): string | null {
    return this.ext.CustomRegexMessage ?? null
  }

  toJSON(): SheetItemData {
    return {
      code: this.code,
      caption: this.caption,
      controlType: this.controlType,
      sortOrder: this.sortOrder,
      groupName: this.groupName,
      mappingCode: this.mappingCode,
      optionSourceScript: this.optionSourceScript,
      preloadScript: this.preloadScript,
      triggerFields: this.triggerFields,
      uiExpr: this.uiExpr,
      dataExpr: this.dataExpr,
      extProperties: this.extProperties,
      options: this.staticOptions.map((o) => o.toJSON()),
    }
  }
}
