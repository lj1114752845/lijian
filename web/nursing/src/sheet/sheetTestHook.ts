/**
 * 开发态文书自动化钩子（方案 2）：
 * 浏览器自动化不点 CE 画布，通过 window.__sheetTest 写字段 / 校验 / 暂存 / 归档。
 * 仅 import.meta.env.DEV 安装；生产构建不挂载。
 */

export type SheetTestFieldInput =
  | string
  | null
  | {
      value: string | null
      text?: string | null
      additionalText?: string | null
    }

/** 钩子可读的当前文书会话摘要 */
export interface SheetTestSnapshot {
  sheetCode: string
  recordId: string | null
  mode: string
  cureNo: string
  patientId: string
  score: number | null
  ready: boolean
}

export interface SheetTestHookApi {
  /** 当前 CE 表单引擎是否就绪 */
  ready: () => boolean
  /** 轮询就绪；超时返回 false */
  waitReady: (timeoutMs?: number) => Promise<boolean>
  /** 打开模板新建（等同点目录 +） */
  startNew: (sheetCode: string) => Promise<void>
  /** 按字段码写入；触发引擎联动与画布回显 */
  setFields: (fields: Record<string, SheetTestFieldInput>) => Promise<void>
  getField: (
    code: string,
  ) => { value: string | null; text: string | null; additionalText: string | null; score: number } | null
  /** 必填校验（含 TableSheet 子表） */
  validate: () => Promise<{
    valid: boolean
    errors: Record<string, string[]>
    notice: string | null
  }>
  saveDraft: () => Promise<void>
  /** 校验通过后归档（等同点「保存」） */
  submit: () => Promise<void>
  snapshot: () => SheetTestSnapshot
}

/** 宿主页面注入的实现 */
export type SheetTestHookHandlers = {
  isReady: () => boolean
  startNew: (sheetCode: string) => Promise<void>
  setFieldValue: (
    code: string,
    value: string | null,
    text?: string | null,
    additionalText?: string | null,
  ) => Promise<void>
  getFieldValue: (code: string) => {
    value: string | null
    text: string | null
    additionalText: string | null
    score: number
  } | null
  validate: SheetTestHookApi['validate']
  saveDraft: () => Promise<void>
  submit: () => Promise<void>
  snapshot: () => SheetTestSnapshot
}

const HOOK_KEY = '__sheetTest'

function sleep(ms: number) {
  return new Promise<void>((r) => setTimeout(r, ms))
}

/**
 * 安装 window.__sheetTest；非 DEV 直接 no-op。
 * @returns 卸载函数
 */
export function installSheetTestHook(handlers: SheetTestHookHandlers): () => void {
  if (!import.meta.env.DEV) return () => {}
  if (typeof window === 'undefined') return () => {}

  const api: SheetTestHookApi = {
    ready: () => handlers.isReady(),
    async waitReady(timeoutMs = 15000) {
      const deadline = Date.now() + timeoutMs
      while (Date.now() < deadline) {
        if (handlers.isReady()) return true
        await sleep(100)
      }
      return handlers.isReady()
    },
    startNew: (sheetCode) => handlers.startNew(sheetCode),
    async setFields(fields) {
      for (const [code, raw] of Object.entries(fields)) {
        const key = code.trim()
        if (!key) continue
        if (raw == null || typeof raw === 'string') {
          await handlers.setFieldValue(key, raw)
          continue
        }
        await handlers.setFieldValue(
          key,
          raw.value,
          raw.text === undefined ? raw.value : raw.text,
          raw.additionalText,
        )
      }
    },
    getField: (code) => handlers.getFieldValue(code.trim()),
    validate: () => handlers.validate(),
    saveDraft: () => handlers.saveDraft(),
    submit: () => handlers.submit(),
    snapshot: () => handlers.snapshot(),
  }

  ;(window as Window & { [HOOK_KEY]?: SheetTestHookApi })[HOOK_KEY] = api
  return () => {
    const w = window as Window & { [HOOK_KEY]?: SheetTestHookApi }
    if (w[HOOK_KEY] === api) delete w[HOOK_KEY]
  }
}
