import type { Flag, SheetEngine, SheetItem, SheetItemOption } from '@sheet/core'

/** 表格式行内字段视图（由 SheetTable 组装后传给单元格） */
export interface FieldViewModel {
  code: string
  item: SheetItem
  data: {
    value: string | null
    text: string | null
    additionalText: string | null
  }
  ui: {
    visible: Flag
    required: Flag
    isReadonly: Flag
    disabled: Flag
    style: Record<string, unknown> | null
  }
  options: SheetItemOption[]
  errors: string[]
}

export interface GlobalMessage {
  type: 'success' | 'error'
  message: string
  ts: number
}

/** 行作用域上下文形状（类型导出；表内不 provide inject） */
export interface SheetContext {
  state: {
    loading: boolean
    ready: boolean
    fieldOrder: string[]
    fields: Record<string, FieldViewModel>
    messages: GlobalMessage[]
  }
  engine: SheetEngine
  setValue(
    code: string,
    value: string | null,
    text?: string | null,
    additionalText?: string | null,
  ): Promise<void>
  dismissMessage(ts: number): void
}
