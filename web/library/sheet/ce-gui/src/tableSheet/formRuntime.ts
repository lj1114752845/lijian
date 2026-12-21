/**
 * CeSheetForm 内 TableSheet 运行时：按需加载、重画表、表内加行、导出 subSheets。
 */
import {
  CeSubSheetBridge,
  buildTableSheetColumnDataBag,
  buildTableSheetElementWithRows,
  clonePlainCeDocument,
  composeParentRecordWithSubSheets,
  createTableSheetRow,
  encodeSubSheetIds,
  isTableSheetControlType,
  loadTableSheetSession,
  readChildSheetCode,
  readTableSheetActionFromExtension,
  readTableSheetWidth,
  snapshotRowItemsForTable,
  tableSheetColumnsFromConfig,
  readTableSheetColgroupFromDocument,
  normalizeTableSheetDataColgroup,
  type CeEditorHandle,
  type RecordData,
  type SheetConfigData,
  type SheetEngine,
  type TableSheetDataSource,
  type TableSheetSession,
} from '@sheet/core'

function isTableEl(el: unknown): el is Record<string, unknown> {
  return (
    !!el &&
    typeof el === 'object' &&
    String((el as { type?: string }).type ?? '').toLowerCase() === 'table'
  )
}

function tableParentItemCode(el: Record<string, unknown>): string | null {
  const ext = el.extension
  if (!ext || typeof ext !== 'object') return null
  const code = String((ext as { parentItemCode?: string }).parentItemCode ?? '').trim()
  return code || null
}

export function replaceTableSheetInDocument(
  document: unknown,
  parentItemCode: string,
  tableElement: Record<string, unknown>,
): unknown {
  const src = document as { main?: unknown[] }
  const main = Array.isArray(src?.main) ? [...src.main] : []
  const want = parentItemCode.trim()
  const idx = main.findIndex(
    (el) => isTableEl(el) && tableParentItemCode(el as Record<string, unknown>) === want,
  )
  if (idx >= 0) main[idx] = tableElement
  else main.push(tableElement)
  return { ...src, main }
}

export class CeFormTableSheetRuntime {
  private sessions: Record<string, TableSheetSession> = {}
  private subBridge: CeSubSheetBridge | null = null
  private unsubAdd: (() => void) | null = null
  private unsubRows: Array<() => void> = []
  /** 各表投影写入串行化，避免连改格子时旧 bag 覆盖新 bag */
  private projectionTail: Record<string, Promise<void>> = {}
  private adding = false
  /** 加/删行串行，避免连点叠请求 */
  private mutationTail: Promise<void> = Promise.resolve()
  private parentConfig: SheetConfigData | null = null
  private readonly getEngine: () => SheetEngine | null
  private readonly getEditor: () => CeEditorHandle | null
  private readonly dataSource: TableSheetDataSource
  private readonly ctx: {
    patientId?: string | null
    visitId?: string | null
    externalParams?: Record<string, unknown>
    operator?: { code?: string | null; name?: string | null }
    interactionMode?: 'edit' | 'readonly' | 'disabled'
    includeAddRow: boolean
  }

  constructor(
    getEngine: () => SheetEngine | null,
    getEditor: () => CeEditorHandle | null,
    dataSource: TableSheetDataSource,
    ctx: {
      patientId?: string | null
      visitId?: string | null
      externalParams?: Record<string, unknown>
      operator?: { code?: string | null; name?: string | null }
      interactionMode?: 'edit' | 'readonly' | 'disabled'
      includeAddRow: boolean
    },
  ) {
    this.getEngine = getEngine
    this.getEditor = getEditor
    this.dataSource = dataSource
    this.ctx = ctx
  }

  get sessionMap(): Record<string, TableSheetSession> {
    return this.sessions
  }

  destroy(): void {
    this.unsubAdd?.()
    this.unsubAdd = null
    this.clearRowListeners()
    this.subBridge?.unbind()
    this.subBridge = null
    this.sessions = {}
    this.parentConfig = null
    this.adding = false
    this.mutationTail = Promise.resolve()
    this.projectionTail = {}
  }

  /**
   * 挂载后：加载各 TableSheet 会话并重画填写态表格。
   * preloadSubSheets=快照 subSheets（父项 code → 子行）：按 id 优先用预载行、不打后端——
   * 纸面预览投影当前填写态（未落库行不 400，已改行不回退库值）。
   */
  async mount(
    config: SheetConfigData,
    preloadSubSheets?: Record<string, RecordData[]>,
  ): Promise<void> {
    const eng = this.getEngine()
    const editor = this.getEditor()
    if (!eng || !editor) return

    this.destroy()
    this.parentConfig = config
    this.wireAddListener()

    const tableItems = config.items.filter((i) => isTableSheetControlType(i.controlType))
    if (tableItems.length === 0) return

    const present = collectCodes(editor.getDocument())
    const map: Record<string, TableSheetSession> = {}
    for (const item of tableItems) {
      const childCode = readChildSheetCode(item)
      if (!childCode) continue
      if (!present.has(item.code)) continue
      const parentItem = eng.getItem(item.code)
      if (!parentItem) continue

      const sess = await loadTableSheetSession({
        parentItem,
        parentSheetCode: config.code,
        dataSource: this.dataSource,
        patientId: this.ctx.patientId,
        visitId: this.ctx.visitId,
        externalParams: { ...(this.ctx.externalParams ?? {}) },
        rowEngineOptions: {
          operator: this.ctx.operator,
          interactionMode: this.ctx.interactionMode ?? 'edit',
        },
        assignTempCodes: true,
        preloadRows: preloadSubSheets?.[item.code],
      })
      map[item.code] = sess
      await eng.setFieldValue(
        item.code,
        encodeSubSheetIds(sess.rows.map((r) => r.rowId)),
        null,
      )
    }
    this.sessions = map
    this.rebuildAll()
    await this.syncAllProjections()
  }

  /** 父桥 pushAll 后重推子行（交互模式软切换） */
  pushChildren(): void {
    this.subBridge?.pushAll()
  }

  /**
   * 10-H2：运行时切换交互模式（归档/只读软切换）。
   * 构造期 ctx.includeAddRow 不跟随宿主切换，须由宿主 watch 调用本方法同步，
   * 否则归档后仍可加删行。同步 ctx 与各行引擎。
   */
  setInteractionMode(mode: 'edit' | 'readonly' | 'disabled'): void {
    this.ctx.interactionMode = mode
    this.ctx.includeAddRow = mode === 'edit'
    for (const sess of Object.values(this.sessions)) {
      for (const row of sess.rows) {
        row.engine.setInteractionMode(mode)
      }
    }
  }

  /** 换 $Param 时同步到各子行 Engine */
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
   * 父 Engine.validateAll 只验「容器是否有行」，不验表内列；保存前必须经 CeSheetForm.validateAll 合并。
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

  private rebuildAll(): void {
    const eng = this.getEngine()
    const editor = this.getEditor()
    const config = this.parentConfig
    if (!eng || !editor || !config) return

    let doc: unknown = clonePlainCeDocument(editor.getDocument())
    for (const item of config.items) {
      if (!isTableSheetControlType(item.controlType)) continue
      const sess = this.sessions[item.code]
      if (!sess) continue
      const columns = tableSheetColumnsFromConfig(sess.config)
      const rawCg = readTableSheetColgroupFromDocument(doc, item.code)
      const dataCg = normalizeTableSheetDataColgroup(rawCg, columns.length) ?? undefined
      const tableWidth = readTableSheetWidth(item)
      const table = buildTableSheetElementWithRows({
        columns,
        rows: sess.rows.map((r) => ({
          rowId: r.rowId,
          items: snapshotRowItemsForTable(r.engine),
        })),
        // 有文档列宽则保留（配置拖拽）；否则按 item.tableWidth，空=铺满表单
        ...(dataCg
          ? { colgroup: dataCg }
          : tableWidth != null
            ? { contentWidth: tableWidth }
            : {}),
        parentItemCode: item.code,
        tableExtension: {
          parentItemCode: item.code,
          childSheetCode: sess.childSheetCode,
        },
        // 预览/只读：无操作列；填写：末列表头「新增」、行内「删除」
        includeActionColumn: this.ctx.includeAddRow,
      })
      doc = replaceTableSheetInDocument(doc, item.code, table)
    }
    editor.setDocument(doc)

    this.subBridge?.unbind()
    this.subBridge = new CeSubSheetBridge(editor)
    const allRows = Object.values(this.sessions).flatMap((s) => s.rows)
    this.subBridge.bind(allRows.map((r) => ({ rowId: r.rowId, engine: r.engine })))
    this.subBridge.pushAll()
    this.bindRowListeners()
  }

  private clearRowListeners(): void {
    for (const u of this.unsubRows) u()
    this.unsubRows = []
  }

  /** 行字段变更 → 即时重算 `$Data.<表项>.<列码>`（焦点由 CE handle 写回后拉回表内格） */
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

  /** 等在途列投影写完（校验/导出前调用，避免父单 $Data 公式读到旧袋） */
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

  /** 入队时即置 adding，连点在排队前被拦下（勿在 addRow finally 里早清） */
  private enqueueMutation(fn: () => Promise<void>): void {
    if (this.adding) return
    this.adding = true
    this.mutationTail = this.mutationTail
      .catch(() => {})
      .then(fn)
      .finally(() => {
        this.adding = false
      })
  }

  private wireAddListener(): void {
    const editor = this.getEditor()
    if (!editor?.onRangeElementClick) return
    this.unsubAdd?.()
    this.unsubAdd = editor.onRangeElementClick(({ extension }) => {
      if (!this.ctx.includeAddRow) return
      const hit = readTableSheetActionFromExtension(extension)
      if (!hit) return
      if (hit.kind === 'add') {
        this.enqueueMutation(() => this.addRow(hit.parentItemCode))
      } else {
        this.enqueueMutation(() => this.deleteRow(hit.rowId))
      }
    })
  }

  private async addRow(parentItemCode: string): Promise<void> {
    if (!this.ctx.includeAddRow) return
    const sess = this.sessions[parentItemCode]
    const eng = this.getEngine()
    const editor = this.getEditor()
    if (!sess || !eng || !editor) return

    const row = await createTableSheetRow({
      config: sess.config,
      patientId: this.ctx.patientId,
      visitId: this.ctx.visitId,
      externalParams: { ...(this.ctx.externalParams ?? {}) },
      rowEngineOptions: {
        operator: this.ctx.operator,
        interactionMode: this.ctx.interactionMode ?? 'edit',
      },
    })
    const next: TableSheetSession = { ...sess, rows: [...sess.rows, row] }
    this.sessions = { ...this.sessions, [parentItemCode]: next }
    await eng.setFieldValue(
      parentItemCode,
      encodeSubSheetIds(next.rows.map((r) => r.rowId)),
      null,
    )
    this.rebuildAll()
    await this.syncProjection(parentItemCode)
  }

  private async deleteRow(rowId: string): Promise<void> {
    if (!this.ctx.includeAddRow) return
    const eng = this.getEngine()
    if (!eng) return

    let parentItemCode: string | null = null
    let nextSessions = this.sessions
    for (const [code, sess] of Object.entries(this.sessions)) {
      if (!sess.rows.some((r) => r.rowId === rowId)) continue
      parentItemCode = code
      const rows = sess.rows.filter((r) => r.rowId !== rowId)
      nextSessions = { ...this.sessions, [code]: { ...sess, rows } }
      break
    }
    if (!parentItemCode) return

    this.sessions = nextSessions
    const sess = this.sessions[parentItemCode]!
    await eng.setFieldValue(
      parentItemCode,
      encodeSubSheetIds(sess.rows.map((r) => r.rowId)),
      null,
    )
    this.rebuildAll()
    await this.syncProjection(parentItemCode)
  }
}

function collectCodes(document: unknown): Set<string> {
  const set = new Set<string>()
  const walk = (node: unknown): void => {
    if (node == null) return
    if (Array.isArray(node)) {
      for (const n of node) walk(n)
      return
    }
    if (typeof node !== 'object') return
    const o = node as Record<string, unknown>
    if (String(o.type ?? '').toLowerCase() === 'table') {
      const code = tableParentItemCode(o)
      if (code) set.add(code)
    }
    for (const key of ['value', 'valueList', 'trList', 'tdList', 'main', 'header', 'footer', 'data'] as const) {
      if (key in o) walk(o[key])
    }
  }
  walk(document)
  return set
}
