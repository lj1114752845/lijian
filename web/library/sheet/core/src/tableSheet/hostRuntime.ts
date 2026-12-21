/**
 * TableSheet 宿主运行时（与 UI 无关）：会话加载、列投影进 $Data、加删行、导出 subSheets。
 * CE / 移动端各自挂 UI，共用本类。
 */
import type { SheetConfigData } from '../types/config'
import type { RecordData } from '../types/record'
import type { TableSheetDataSource } from '../types/adapters'
import type { SheetEngine, SheetEngineOptions } from '../engine/sheetEngine'
import { buildTableSheetColumnDataBag } from './columnProjection'
import {
  composeParentRecordWithSubSheets,
  encodeSubSheetIds,
  isTableSheetControlType,
  readChildSheetCode,
} from './helpers'
import {
  createTableSheetRow,
  loadTableSheetSession,
  type TableSheetSession,
} from './load'

export interface TableSheetHostRuntimeContext {
  patientId?: string | null
  visitId?: string | null
  externalParams?: Record<string, unknown>
  operator?: { code?: string | null; name?: string | null }
  interactionMode?: 'edit' | 'readonly' | 'disabled'
  /** 是否允许加删行；只读态请传 false */
  includeAddRow?: boolean
}

export class TableSheetHostRuntime {
  private sessions: Record<string, TableSheetSession> = {}
  private unsubRows: Array<() => void> = []
  private projectionTail: Record<string, Promise<void>> = {}
  private mutating = false
  private readonly getEngine: () => SheetEngine | null
  private readonly dataSource: TableSheetDataSource
  private readonly ctx: TableSheetHostRuntimeContext
  private readonly onSessionsChange?: () => void

  constructor(
    getEngine: () => SheetEngine | null,
    dataSource: TableSheetDataSource,
    ctx: TableSheetHostRuntimeContext,
    onSessionsChange?: () => void,
  ) {
    this.getEngine = getEngine
    this.dataSource = dataSource
    this.ctx = ctx
    this.onSessionsChange = onSessionsChange
  }

  get sessionMap(): Record<string, TableSheetSession> {
    return this.sessions
  }

  get canEditRows(): boolean {
    return this.ctx.includeAddRow !== false && this.ctx.interactionMode !== 'readonly'
  }

  /**
   * 10-H2：运行时切换交互模式（归档/只读软切换）。
   * 构造期 ctx.interactionMode 不会自动跟随宿主切换，须由宿主在 interactionMode
   * 变化时调用本方法同步 ctx 与各行引擎，否则归档后 canEditRows 仍为 true 可加删行。
   */
  setInteractionMode(mode: 'edit' | 'readonly' | 'disabled'): void {
    this.ctx.interactionMode = mode
    this.ctx.includeAddRow = mode === 'edit'
    const eng = this.getEngine()
    if (eng) eng.setInteractionMode(mode)
    for (const sess of Object.values(this.sessions)) {
      for (const row of sess.rows) {
        row.engine.setInteractionMode(mode)
      }
    }
  }

  destroy(): void {
    this.clearRowListeners()
    this.sessions = {}
    this.mutating = false
    this.projectionTail = {}
  }

  /**
   * 加载配置中已有 TableSheet 项的会话（不依赖版式是否插入表）。
   * 移动端：凡模板有 TableSheet 项即加载；CE 侧可自行按文档过滤后再调。
   */
  async mount(config: SheetConfigData, opts?: { onlyParentCodes?: Set<string> }): Promise<void> {
    const eng = this.getEngine()
    if (!eng) return

    this.destroy()

    const tableItems = config.items.filter((i) => isTableSheetControlType(i.controlType))
    const map: Record<string, TableSheetSession> = {}
    for (const item of tableItems) {
      if (opts?.onlyParentCodes && !opts.onlyParentCodes.has(item.code)) continue
      const childCode = readChildSheetCode(item)
      if (!childCode) continue
      const parentItem = eng.getItem(item.code)
      if (!parentItem) continue

      const sess = await loadTableSheetSession({
        parentItem,
        parentSheetCode: config.code,
        dataSource: this.dataSource,
        patientId: this.ctx.patientId,
        visitId: this.ctx.visitId,
        externalParams: { ...(this.ctx.externalParams ?? {}) },
        rowEngineOptions: this.rowEngineOptions(),
        assignTempCodes: true,
      })
      map[item.code] = sess
      await eng.setFieldValue(
        item.code,
        encodeSubSheetIds(sess.rows.map((r) => r.rowId)),
        null,
      )
    }
    this.sessions = map
    this.bindRowListeners()
    await this.syncAllProjections()
    this.onSessionsChange?.()
  }

  async setExternalParams(params: Record<string, unknown>): Promise<void> {
    for (const sess of Object.values(this.sessions)) {
      for (const row of sess.rows) {
        await row.engine.setExternalParams(params)
      }
    }
  }

  composeExport(parent: RecordData, options?: { changedOnly?: boolean }): RecordData {
    const subSheets: Record<string, RecordData[]> = {}
    for (const [code, sess] of Object.entries(this.sessions)) {
      // 与父单同一 changedOnly，避免增量落库时子表语义分裂
      subSheets[code] = sess.rows.map((r) => r.engine.exportJSON(options))
    }
    if (Object.keys(subSheets).length === 0) return parent
    return composeParentRecordWithSubSheets(parent, subSheets)
  }

  /**
   * 校验各 TableSheet 子行字段（含列必填）。
   * 父 Engine.validateAll 只验「容器是否有行」，不验表内列；保存前必须合并本结果。
   */
  async validateChildren(): Promise<{ valid: boolean; errors: Record<string, string[]> }> {
    const errors: Record<string, string[]> = {}
    for (const [code, sess] of Object.entries(this.sessions)) {
      for (const row of sess.rows) {
        const r = await row.engine.validateAll()
        if (!r.valid) {
          for (const [field, msgs] of Object.entries(r.errors)) {
            const key = `${code}.${row.rowId}.${field}`
            errors[key] = msgs.length > 0 ? msgs : [`请填写${field}`]
          }
        }
      }
    }
    return { valid: Object.keys(errors).length === 0, errors }
  }

  async addRow(parentItemCode: string): Promise<boolean> {
    if (this.mutating || !this.canEditRows) return false
    const sess = this.sessions[parentItemCode]
    const eng = this.getEngine()
    if (!sess || !eng) return false

    this.mutating = true
    try {
      const row = await createTableSheetRow({
        config: sess.config,
        patientId: this.ctx.patientId,
        visitId: this.ctx.visitId,
        externalParams: { ...(this.ctx.externalParams ?? {}) },
        rowEngineOptions: this.rowEngineOptions(),
      })
      const next: TableSheetSession = { ...sess, rows: [...sess.rows, row] }
      this.sessions = { ...this.sessions, [parentItemCode]: next }
      await eng.setFieldValue(
        parentItemCode,
        encodeSubSheetIds(next.rows.map((r) => r.rowId)),
        null,
      )
      this.bindRowListeners()
      await this.syncProjection(parentItemCode)
      this.onSessionsChange?.()
      return true
    } finally {
      this.mutating = false
    }
  }

  async deleteRow(rowId: string): Promise<boolean> {
    if (this.mutating || !this.canEditRows) return false
    const eng = this.getEngine()
    if (!eng) return false

    let parentItemCode: string | null = null
    let nextSessions = this.sessions
    for (const [code, sess] of Object.entries(this.sessions)) {
      if (!sess.rows.some((r) => r.rowId === rowId)) continue
      parentItemCode = code
      nextSessions = {
        ...this.sessions,
        [code]: { ...sess, rows: sess.rows.filter((r) => r.rowId !== rowId) },
      }
      break
    }
    if (!parentItemCode) return false

    this.mutating = true
    try {
      this.sessions = nextSessions
      const sess = this.sessions[parentItemCode]!
      await eng.setFieldValue(
        parentItemCode,
        encodeSubSheetIds(sess.rows.map((r) => r.rowId)),
        null,
      )
      this.bindRowListeners()
      await this.syncProjection(parentItemCode)
      this.onSessionsChange?.()
      return true
    } finally {
      this.mutating = false
    }
  }

  private rowEngineOptions(): SheetEngineOptions {
    return {
      operator: this.ctx.operator,
      interactionMode: this.ctx.interactionMode ?? 'edit',
    }
  }

  private clearRowListeners(): void {
    for (const u of this.unsubRows) u()
    this.unsubRows = []
  }

  private bindRowListeners(): void {
    this.clearRowListeners()
    for (const [parentCode, sess] of Object.entries(this.sessions)) {
      for (const row of sess.rows) {
        this.unsubRows.push(
          row.engine.subscribe({
            onFieldChange: () => {
              void this.syncProjection(parentCode)
            },
          }),
        )
      }
    }
  }

  private async syncProjection(parentItemCode: string): Promise<void> {
    const prev = this.projectionTail[parentItemCode] ?? Promise.resolve()
    const next = prev
      .catch(() => {})
      .then(async () => {
        const eng = this.getEngine()
        const sess = this.sessions[parentItemCode]
        if (!eng || !sess) return
        const bag = buildTableSheetColumnDataBag(sess)
        await eng.writeDataBagSource(parentItemCode, bag)
      })
    this.projectionTail[parentItemCode] = next
    await next
  }

  /** 等在途列投影写完（校验/导出前调用） */
  async awaitProjections(): Promise<void> {
    // 等待期间可能又入队新投影，循环排空直至 tail 稳定
    for (let i = 0; i < 32; i++) {
      const pending = Object.values(this.projectionTail)
      if (pending.length === 0) return
      await Promise.all(pending.map((p) => p.catch(() => {})))
      const next = Object.values(this.projectionTail)
      if (next.length === pending.length && next.every((p, idx) => p === pending[idx])) return
    }
  }

  private async syncAllProjections(): Promise<void> {
    for (const code of Object.keys(this.sessions)) {
      await this.syncProjection(code)
    }
  }
}
