/**
 * TableSheet 行：Engine ↔ CE 控件（conceptId = item.tempCode）。
 * 与 CeSheetBridge（conceptId = item.code）并列，勿混用。
 *
 * 录入中（与父单桥对齐）：
 * - 只跳过「正在录入的那一格」的 setControlValues / disabled，避免回声抢光标
 * - 兄弟列的值 / 选项 / 只读 / 必填照常推（即时写 CE，保证联动与 `$Data` 投影实时）
 * - CE handle：text/date 录入中写其它控件后还原选区（不用 locationControl）
 * - 获焦选择类控件时补推一次 options（防 CE 缓存旧 valueSets）
 * - 离开表内录入后再全量补推一次值，消化竞态漏推
 */
import type { SheetEngine } from '../engine/sheetEngine'
import type { SheetItem } from '../entities/meta/SheetItem'
import { findItemByTempCode } from '../tableSheet'
import {
  isNumberControlType,
  sanitizeNumberInputForCe,
} from '../utils/numberInput'
import { isCeBindableControlType } from './sanitizeConfig'
import {
  cePayloadToFieldTriple,
  fieldTripleToCeUpdate,
  isChoiceControlType,
  normalizeCeAdditionalText,
  optionsToValueSets,
} from './mapping'
import { formRequiredPrefix } from './requiredMark'
import type {
  CeControlContentChangePayload,
  CeEditorHandle,
  CeControlPropertiesUpdate,
} from './types'
import type { SheetListener } from '../types/events'
import type { SheetItemOption } from '../entities/meta/SheetItemOption'

export interface SubSheetRowBinding {
  rowId: string
  engine: SheetEngine
}

export class CeSubSheetBridge {
  private readonly editor: CeEditorHandle
  private rows: SubSheetRowBinding[] = []
  private unsubs: Array<() => void> = []
  private unsubCe: (() => void) | null = null
  private unsubFocus: (() => void) | null = null
  /** 当前 setFieldValue 进行中的 tempCode */
  private receivingTemp: string | null = null
  /** 用户正在编辑的表内控件（内容变更时钉住，直到焦点离开表内控件） */
  private editingTemp: string | null = null
  private pushing = false
  private bound = false

  constructor(editor: CeEditorHandle) {
    this.editor = editor
  }

  get isBound(): boolean {
    return this.bound
  }

  /** 替换行绑定并重新订阅（加行/删行/重画后调用） */
  bind(rows: SubSheetRowBinding[]): void {
    this.unbind()
    this.rows = [...rows]
    for (const row of this.rows) {
      const listener: SheetListener = {
        onFieldChange: (code) => {
          void this.pushField(row, code)
        },
        onOptionsChange: (code, options) => {
          this.pushOptions(row, code, options)
          void this.pushField(row, code)
        },
        onReadonlyChange: (code) => {
          this.pushReadonly(row, code)
        },
        onRequiredChange: (code) => {
          this.pushRequiredMark(row, code)
        },
      }
      this.unsubs.push(row.engine.subscribe(listener))
    }
    this.unsubCe = this.editor.onControlContentChange((payload) => {
      void this.onCeContent(payload)
    })
    this.unsubFocus = this.editor.onControlFocus((payload) => {
      this.onCeFocus(payload.conceptId)
    })
    this.bound = true
  }

  unbind(): void {
    for (const u of this.unsubs) u()
    this.unsubs = []
    if (this.unsubCe) {
      this.unsubCe()
      this.unsubCe = null
    }
    if (this.unsubFocus) {
      this.unsubFocus()
      this.unsubFocus = null
    }
    this.rows = []
    this.bound = false
    this.receivingTemp = null
    // 直接清录入态，勿走 setEditingTemp（避免对已清空 rows 做 flush）
    const was = this.editingTemp
    this.editingTemp = null
    if (was) this.editor.clearControlEditingIf?.(was)
    else this.editor.noteControlEditing?.(null)
    this.pushing = false
  }

  /** 把所有行当前选项+值+必填推到 CE（加行/重画后；录入中勿调） */
  pushAll(): void {
    for (const row of this.rows) {
      this.pushRowSnapshot(row)
    }
  }

  private setEditingTemp(next: string | null): void {
    const prev = this.editingTemp
    this.editingTemp = next
    if (next != null) {
      this.editor.noteControlEditing?.(next)
    } else if (prev != null) {
      // 仅当仍登记为该表内 temp 时清；若 controlChange 已切到父单项则不动
      this.editor.clearControlEditingIf?.(prev)
    }
    // 离开表内录入：补推录入中可能漏掉的值
    if (prev != null && next == null && this.bound) {
      this.flushValuesAfterEdit()
    }
  }

  private onCeFocus(conceptId: string | null | undefined): void {
    const id = conceptId?.trim() || null
    if (id) {
      const hit = this.resolveByTemp(id)
      if (hit) {
        this.setEditingTemp(id)
        // 选择类：获焦时用引擎当前选项再推一次，避免 CE 仍拿着改选项前的空列表（首点无项、二点才有）
        if (isChoiceControlType(hit.item.controlType)) {
          const snap = hit.row.engine.getFieldState(hit.item.code)
          this.pushOptions(hit.row, hit.item.code, snap.options)
        }
        return
      }
    }
    // 焦点离开表内控件（仅当本桥此前在表内录入时才清）
    if (this.editingTemp != null) {
      this.setEditingTemp(null)
    }
  }

  private resolveByTemp(tempCode: string): { row: SubSheetRowBinding; item: SheetItem } | null {
    const key = tempCode.trim()
    if (!key) return null
    for (const row of this.rows) {
      const item = findItemByTempCode(row.engine, key)
      if (item) return { row, item }
    }
    return null
  }

  private async onCeContent(payload: CeControlContentChangePayload): Promise<void> {
    if (this.pushing) return
    const temp = payload.conceptId?.trim()
    if (!temp) return
    const hit = this.resolveByTemp(temp)
    if (!hit) return
    const { row, item } = hit
    let triple = cePayloadToFieldTriple({
      value: payload.value,
      code: payload.code,
      controlType: item.controlType,
    })
    // CE Number→text：非法字符剥掉并回写（表内「量」等）
    if (isNumberControlType(item.controlType)) {
      const raw = String(triple.text ?? triple.value ?? '')
      const sanitized = sanitizeNumberInputForCe(raw)
      if (sanitized !== null) {
        const next = sanitized === '' ? null : sanitized
        triple = { value: next, text: next }
        this.withPushing(() => {
          this.editor.setControlValues([{ conceptId: temp, value: next }])
        })
      }
    }
    const cur = row.engine.getFieldValue(item.code)
    const additionalText = normalizeCeAdditionalText(
      item.controlType,
      item.options,
      triple.value,
      cur?.additionalText,
    )
    // 钉住录入态，直到焦点离开（比 receiving 窗口长，挡住异步投影回写本格）
    this.setEditingTemp(temp)
    this.receivingTemp = temp
    try {
      await row.engine.setFieldValue(item.code, triple.value, triple.text, additionalText)
    } finally {
      this.receivingTemp = null
    }
  }

  /**
   * 只挡正在 CE→引擎写入 / 正在录入的那一格（与父单 CeSheetBridge 同口径）。
   * 兄弟列的 dataExpr / optionSource / uiExpr 结果必须即时推到 CE。
   */
  private shouldSkipSelfPush(tempCode: string | null | undefined): boolean {
    const id = tempCode?.trim()
    if (!id) return false
    return this.receivingTemp === id || this.editingTemp === id
  }

  private pushField(
    row: SubSheetRowBinding,
    fieldCode: string,
    opts?: { force?: boolean },
  ): void {
    const item = row.engine.getItem(fieldCode)
    if (!item?.tempCode || !isCeBindableControlType(item.controlType)) return
    if (!opts?.force && this.shouldSkipSelfPush(item.tempCode)) return
    const snap = row.engine.getFieldState(fieldCode)
    const update = fieldTripleToCeUpdate(
      item.tempCode,
      { value: snap.data.value, text: snap.data.text },
      isChoiceControlType(item.controlType),
    )
    this.withPushing(() => {
      this.editor.setControlProperties([
        { conceptId: item.tempCode!, properties: { disabled: false } },
      ])
      this.editor.setControlValues([update])
    })
    this.pushReadonly(row, fieldCode, opts)
  }

  private pushOptions(
    row: SubSheetRowBinding,
    fieldCode: string,
    options: SheetItemOption[],
  ): void {
    const item = row.engine.getItem(fieldCode)
    if (!item?.tempCode || !isCeBindableControlType(item.controlType)) return
    if (!isChoiceControlType(item.controlType)) return
    const props: CeControlPropertiesUpdate = {
      conceptId: item.tempCode,
      properties: { valueSets: optionsToValueSets(options) },
    }
    this.withPushing(() => {
      this.editor.setControlProperties([props])
    })
  }

  private pushReadonly(
    row: SubSheetRowBinding,
    fieldCode: string,
    opts?: { force?: boolean },
  ): void {
    const item = row.engine.getItem(fieldCode)
    if (!item?.tempCode) return
    if (!opts?.force && this.shouldSkipSelfPush(item.tempCode)) return
    const snap = row.engine.getFieldState(fieldCode)
    const disabled = snap.ui.disabled === 1 || snap.ui.isReadonly === 1
    this.withPushing(() => {
      this.editor.setControlProperties([
        { conceptId: item.tempCode!, properties: { disabled } },
      ])
    })
  }

  private pushRequiredMark(row: SubSheetRowBinding, fieldCode: string): void {
    const item = row.engine.getItem(fieldCode)
    if (!item?.tempCode || !isCeBindableControlType(item.controlType)) return
    const snap = row.engine.getFieldState(fieldCode)
    const required = snap.ui.required === 1
    this.withPushing(() => {
      this.editor.setControlProperties([
        {
          conceptId: item.tempCode!,
          properties: { prefix: formRequiredPrefix(required) },
        },
      ])
    })
  }

  /** 失焦后：强制把引擎当前值写回 CE（无视尚在途的 receiving，避免竞态漏推） */
  private flushValuesAfterEdit(): void {
    for (const row of this.rows) {
      const sheet = row.engine.getSheet()
      if (!sheet) continue
      for (const item of sheet.getSortedItems()) {
        if (!isCeBindableControlType(item.controlType) || !item.tempCode) continue
        this.pushField(row, item.code, { force: true })
        this.pushRequiredMark(row, item.code)
      }
    }
  }

  private pushRowSnapshot(row: SubSheetRowBinding): void {
    const sheet = row.engine.getSheet()
    if (!sheet) return
    for (const item of sheet.getSortedItems()) {
      if (!isCeBindableControlType(item.controlType) || !item.tempCode) continue
      const snap = row.engine.getFieldState(item.code)
      if (isChoiceControlType(item.controlType)) {
        this.pushOptions(row, item.code, snap.options)
      }
      this.pushRequiredMark(row, item.code)
      void this.pushField(row, item.code)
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
