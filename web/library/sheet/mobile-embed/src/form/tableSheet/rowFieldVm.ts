import type { SheetEngine } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

/** 与 MobileSheetForm.fieldViewOf 同口径，供 TableSheet 行内复用 FieldRenderer */
export function fieldViewOf(engine: SheetEngine, code: string): FieldViewModel | null {
  const item = engine.getItem(code)
  if (!item) return null
  const snap = engine.getFieldState(code)
  return {
    code,
    item,
    data: {
      value: snap.data.value,
      text: snap.data.text,
      additionalText: snap.data.additionalText,
    },
    ui: {
      visible: snap.ui.visible,
      required: snap.ui.required,
      isReadonly: snap.ui.isReadonly,
      disabled: snap.ui.disabled,
      style: snap.ui.style,
    },
    options: snap.options,
    errors: snap.errors,
  }
}
