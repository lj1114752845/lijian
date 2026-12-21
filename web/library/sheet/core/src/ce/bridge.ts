import type { SheetEngine } from '../engine/sheetEngine'
import type { SheetItemOption } from '../entities/meta/SheetItemOption'
import type { SheetListener } from '../types/events'
import {
  isNumberControlType,
  sanitizeNumberInputForCe,
} from '../utils/numberInput'
import { isCeBindableControlType } from './sanitizeConfig'
import { CE_READONLY_HIGHLIGHT } from './formDocument'
import {
  cePayloadToFieldTriple,
  fieldTripleToCeUpdate,
  isChoiceControlType,
  normalizeCeAdditionalText,
  optionsToValueSets,
  readFillPlaceholder,
  ceDateFormatForControlType,
} from './mapping'
import { formRequiredPrefix } from './requiredMark'
import type { CeEditorHandle } from './types'

export interface CeSheetBridgeOptions {
  /**
   * 预览呈现：仍同步 disabled/下划线，但不画 highlight、并清空 placeholder、隐藏必填星。
   * 宿主预览请用 CE `readonly`（不要 print）：print 去前后缀后再 setControlProperties/zip
   * 会把 checkbox/radio 压成纯文本（见 CeSheetForm.applyInteractionPresentation）。
   */
  previewPresentation?: boolean
}

/**
 * Engine 单真源 ↔ CE 投影同步。
 * - CE 内容变 → setFieldValue
 * - 引擎字段/选项/只读变 → setControlValues / setControlProperties
 * - 落库请始终 engine.exportJSON()，不要用 CE 整表反读当真相
 */
export class CeSheetBridge {
  private readonly engine: SheetEngine
  private readonly editor: CeEditorHandle
  private readonly previewPresentation: boolean
  private unsubEngine: (() => void) | null = null
  private unsubCeContent: (() => void) | null = null
  private bound = false
  private receivingConceptId: string | null = null
  private pushing = false
  /** 版式原始 underline，只读关掉下划线后用于恢复 */
  private readonly designUnderline = new Map<string, boolean>()

  constructor(engine: SheetEngine, editor: CeEditorHandle, options?: CeSheetBridgeOptions) {
    this.engine = engine
    this.editor = editor
    this.previewPresentation = options?.previewPresentation === true
  }

  get isBound(): boolean {
    return this.bound
  }

  bind(): void {
    this.unbind()
    const listener: SheetListener = {
      onFieldChange: (code) => {
        void this.pushField(code)
      },
      onOptionsChange: (code, options) => {
        this.pushOptions(code, options)
        this.pushField(code)
      },
      onReadonlyChange: (code) => {
        this.pushReadonly(code)
      },
      onRequiredChange: (code) => {
        this.pushRequiredMark(code)
      },
      // 脚本/uiExpr 显隐须同步到 CE（dom-gui 按 visible 渲染，CE 此前漏同步）
      onVisibilityChange: (code) => {
        this.pushVisibility(code)
      },
    }
    this.unsubEngine = this.engine.subscribe(listener)
    this.unsubCeContent = this.editor.onControlContentChange((payload) => {
      void this.onCeContent(payload)
    })
    this.bound = true
  }

  unbind(): void {
    this.unsubEngine?.()
    this.unsubEngine = null
    this.unsubCeContent?.()
    this.unsubCeContent = null
    this.bound = false
    this.receivingConceptId = null
    this.pushing = false
    this.designUnderline.clear()
  }

  pushAll(): void {
    const items = this.engine.getItems()
    const valueUpdates: Array<{ conceptId: string; value: string | null; code?: string | null }> =
      []
    const bindableCodes: string[] = []
    for (const item of items) {
      if (!isCeBindableControlType(item.controlType)) continue
      bindableCodes.push(item.code)
      // 提示/选项/格式先写；值必须在未禁用时写入——
      // CE SELECT/DATE 的 setSelect→clearSelect 未透传 isIgnoreDisabledRule，disabled 后写值会失败
      this.pushFillPlaceholder(item.code)
      this.pushUnitPostText(item.code)
      this.pushDateFormat(item.code)
      this.pushRequiredMark(item.code)
      this.pushVisibility(item.code)
      const snap = this.engine.getFieldState(item.code)
      this.pushOptions(item.code, snap.options)
      valueUpdates.push(
        fieldTripleToCeUpdate(
          item.code,
          { value: snap.data.value, text: snap.data.text },
          isChoiceControlType(item.controlType),
        ),
      )
    }
    this.withPushing(() => {
      // 含版式里自带 disabled（配置态占位）也一并临时解锁
      this.unlockForWrite(bindableCodes)
      if (valueUpdates.length > 0) this.editor.setControlValues(valueUpdates)
    })
    // 最后再按引擎只读态加锁并去掉下划线
    for (const code of bindableCodes) {
      this.pushReadonly(code)
    }
  }

  pushField(fieldCode: string): void {
    // 跳过正在 CE→引擎写入的本字段，避免回声抢光标
    if (this.receivingConceptId != null && this.receivingConceptId === fieldCode) {
      return
    }
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    const snap = this.engine.getFieldState(fieldCode)
    const update = fieldTripleToCeUpdate(
      fieldCode,
      { value: snap.data.value, text: snap.data.text },
      isChoiceControlType(item.controlType),
    )
    this.withPushing(() => {
      // 脚本/联动改值：无论引擎或版式是否已禁用，先解锁再写
      this.unlockForWrite([fieldCode])
      this.editor.setControlValues([update])
    })
    // 写完按当前引擎态恢复 disabled / 下划线
    this.pushReadonly(fieldCode)
  }

  /** CE 写值前临时 disabled=false（规避 SELECT/DATE 禁用态写失败） */
  private unlockForWrite(conceptIds: string[]): void {
    if (conceptIds.length === 0) return
    this.editor.setControlProperties(
      conceptIds.map((conceptId) => ({
        conceptId,
        properties: { disabled: false },
      })),
    )
  }

  private pushOptions(fieldCode: string, options: SheetItemOption[]): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    if (!isChoiceControlType(item.controlType)) return
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: fieldCode,
          properties: {
            valueSets: optionsToValueSets(options),
          },
        },
      ])
    })
  }

  private pushFillPlaceholder(fieldCode: string): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    // 预览：清空提示文案
    if (this.previewPresentation) {
      this.withPushing(() => {
        this.editor.setControlProperties([
          { conceptId: fieldCode, properties: { placeholder: '' } },
        ])
      })
      return
    }
    // SheetItem.Placeholder 优先；为空则用 CE extension.fillPlaceholder；再默认「请输入」
    const fromItem = item.placeholder.trim()
    const ctrl = this.editor.getControlByConceptId(fieldCode)
    const fromCe = readFillPlaceholder(ctrl?.extension)
    const placeholder = fromItem || fromCe || '请输入'
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: fieldCode,
          properties: { placeholder },
        },
      ])
    })
  }

  /** Unit 有值则覆盖 CE postText；为空则不改 CE 版式后缀 */
  private pushUnitPostText(fieldCode: string): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    const fromItem = item.unit.trim()
    if (!fromItem) return
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: fieldCode,
          properties: { postText: fromItem },
        },
      ])
    })
  }

  /**
   * 必填星号 → CE prefix（走 bracketColor，可红）。
   * 预览不显示；录入随 ui.required（含 uiExpr 动态必填）。
   */
  private pushRequiredMark(fieldCode: string): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    const snap = this.engine.getFieldState(fieldCode)
    const required = !this.previewPresentation && snap.ui.required === 1
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: fieldCode,
          properties: { prefix: formRequiredPrefix(required) },
        },
      ])
    })
  }

  /** Date / DateTime / Time → 统一推 CE dateFormat（CE 只有 date） */
  private pushDateFormat(fieldCode: string): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    const dateFormat = ceDateFormatForControlType(item.controlType)
    if (!dateFormat) return
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: fieldCode,
          properties: { dateFormat },
        },
      ])
    })
  }

  /**
   * 显隐同步：引擎 ui.visible=0 → CE control.hide=true（CE 原生支持 hide，
   * 渲染/光标跳过隐藏控件）。与 dom-gui FormField 的 v-if 同语义。
   */
  private pushVisibility(fieldCode: string): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    const snap = this.engine.getFieldState(fieldCode)
    const hide = snap.ui.visible === 0
    // 记住版式 underline（须在被改写前捕获），恢复可见时还原
    if (!this.designUnderline.has(fieldCode)) {
      const ctrl = this.editor.getControlByConceptId(fieldCode)
      this.designUnderline.set(fieldCode, ctrl?.underline !== false)
    }
    // CE 下划线渲染只看 control.underline、不检查 hide → 隐藏时须一并关掉，否则残留。
    // 禁用/只读由 pushReadonly 同 tick 收敛（uiExpr 按 visible→readonly 列序应用），此处不预读 disabled。
    const underline = hide ? false : (this.designUnderline.get(fieldCode) ?? true)
    this.withPushing(() => {
      this.editor.setControlProperties([
        { conceptId: fieldCode, properties: { hide, underline } },
      ])
    })
  }

  private pushReadonly(fieldCode: string): void {
    const item = this.engine.getItem(fieldCode)
    if (!item || !isCeBindableControlType(item.controlType)) return
    const snap = this.engine.getFieldState(fieldCode)
    const disabled = snap.ui.disabled === 1 || snap.ui.isReadonly === 1
    // 首次见到该控件时记住版式 underline；只读/禁用时关掉，避免像可填空
    if (!this.designUnderline.has(fieldCode)) {
      const ctrl = this.editor.getControlByConceptId(fieldCode)
      this.designUnderline.set(fieldCode, ctrl?.underline !== false)
    }
    const hidden = snap.ui.visible === 0
    const underline = disabled || hidden ? false : (this.designUnderline.get(fieldCode) ?? true)
    // 填写态只读：highlight 底色；预览不叠灰底，保留控件原样勾选态
    const highlight =
      disabled && !this.previewPresentation ? CE_READONLY_HIGHLIGHT : null
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: fieldCode,
          properties: { disabled, underline, highlight },
        },
      ])
    })
  }

  private async onCeContent(payload: {
    conceptId?: string | null
    value?: string | null
    code?: string | null
  }): Promise<void> {
    if (this.pushing) return
    const conceptId = payload.conceptId?.trim()
    if (!conceptId) return
    const item = this.engine.getItem(conceptId)
    if (!item || !isCeBindableControlType(item.controlType)) return

    let triple = cePayloadToFieldTriple({
      value: payload.value,
      code: payload.code,
      controlType: item.controlType,
    })
    // CE 把 Number 映成 text，无原生限输入；非法字符当场剥掉并回写 CE（对齐 dom-gui allow-input）
    if (isNumberControlType(item.controlType)) {
      const raw = String(triple.text ?? triple.value ?? '')
      const sanitized = sanitizeNumberInputForCe(raw)
      if (sanitized !== null) {
        const next = sanitized === '' ? null : sanitized
        triple = { value: next, text: next }
        this.withPushing(() => {
          this.editor.setControlValues([{ conceptId, value: next }])
        })
      }
    }
    const cur = this.engine.getFieldValue(conceptId)
    const additionalText = normalizeCeAdditionalText(
      item.controlType,
      item.options,
      triple.value,
      cur?.additionalText,
    )
    if (
      cur &&
      cur.value === triple.value &&
      cur.text === triple.text &&
      cur.additionalText === additionalText
    ) {
      return
    }

    this.receivingConceptId = conceptId
    this.editor.noteControlEditing?.(conceptId)
    try {
      await this.engine.setFieldValue(conceptId, triple.value, triple.text, additionalText)
    } finally {
      this.receivingConceptId = null
    }
  }

  private withPushing(fn: () => void): void {
    this.pushing = true
    try {
      fn()
    } finally {
      this.pushing = false
    }
  }
}
