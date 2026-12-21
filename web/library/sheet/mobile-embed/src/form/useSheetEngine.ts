import { inject } from 'vue'

import type { Flag, SheetEngine, SheetItem, SheetItemOption } from '@sheet/core'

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

const KEY = 'mobileSheetContext'

export function useSheetEngine(): SheetContext {
  const ctx = inject<SheetContext>(KEY)
  if (!ctx) {
    throw new Error('[mobile-embed] useSheetEngine must be used inside <MobileSheetForm>')
  }
  return ctx
}

export function useSheetEngineProviderKey(): string {
  return KEY
}
