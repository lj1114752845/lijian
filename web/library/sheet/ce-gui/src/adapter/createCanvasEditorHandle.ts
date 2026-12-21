import type {
  CeControlFocusPayload,
  CeControlContentChangePayload,
  CeControlSnapshot,
  CeControlPropertiesUpdate,
  CeControlValueUpdate,
  CeEditorHandle,
  CeInsertControlPayload,
} from '@sheet/core'
import { logger, readFillPlaceholder, withFillPlaceholder } from '@sheet/core'

/** 最小化 Editor 运行时形状（避免强依赖残缺 types） */
export interface CanvasEditorInstance {
  command: {
    getControlList: () => unknown[]
    getControlValue: (payload?: { conceptId?: string }) => unknown
    executeSetControlValue: (payload: unknown) => void
    executeSetControlValueList?: (payload: unknown) => void
    executeSetControlProperties: (payload: unknown) => void
    executeSetControlPropertiesList?: (payload: unknown) => void
    executeInsertControl: (payload: unknown) => void
    /** 光标处插入任意元素（含 table） */
    executeInsertElementList?: (elements: unknown[]) => void
    executeMode?: (mode: unknown) => void
    updateOptions?: (opts: Record<string, unknown>) => void
    getValue: () => { data?: unknown } | unknown
    setValue?: (data: unknown) => void
    executeSetValue?: (data: unknown) => void
    getRangeContext?: () => {
      isTable?: boolean
      startElement?: unknown
      tableElement?: unknown
      trIndex?: number | null
      tdIndex?: number | null
    } | null
    /** 当前选区（写回后还原光标；表内须先 setPositionContext） */
    getRange?: () => {
      startIndex?: number
      endIndex?: number
      tableId?: string | null
      startTdIndex?: number | null
      endTdIndex?: number | null
      startTrIndex?: number | null
      endTrIndex?: number | null
    }
    executeSetRange?: (
      startIndex: number,
      endIndex: number,
      tableId?: string | null,
      startTdIndex?: number | null,
      endTdIndex?: number | null,
      startTrIndex?: number | null,
      endTrIndex?: number | null,
    ) => void
    /** 表内选区依赖 positionContext；只 setRange 不切回单元格会看不见光标 */
    executeSetPositionContext?: (ctx: {
      tableId?: string | null
      startTrIndex?: number | null
      startTdIndex?: number | null
      isTable?: boolean
    }) => void
    /** 配置态排版 */
    executeUndo?: () => void
    executeRedo?: () => void
    executeBold?: () => void
    executeItalic?: () => void
    executeUnderline?: () => void
    executeStrikeout?: () => void
    executeSuperscript?: () => void
    executeSubscript?: () => void
    executeColor?: (color: string | null) => void
    executeTitle?: (level: string | null) => void
    executeList?: (listType: string | null, listStyle?: string) => void
    executeSeparator?: (dashArray: number[], option?: { lineWidth?: number; color?: string }) => void
    executePageBreak?: () => void
    executeAddWatermark?: (payload: {
      data: string
      color?: string
      opacity?: number
      size?: number
      font?: string
    }) => void
    executeDeleteWatermark?: () => void
    executeSize?: (size: number) => void
    executeSizeAdd?: () => void
    executeSizeMinus?: () => void
    executeRowFlex?: (flex: string) => void
    executeInsertTable?: (row: number, col: number) => void
    /**
     * 定位到控件。options.position：
     * - before（默认）= 控件内最前
     * - after = 控件内最后（录入回焦用这个，避免跳到文本开头）
     */
    executeLocationControl?: (
      controlId: string,
      options?: { position?: 'before' | 'after' | 'outer-before' | 'outer-after' },
    ) => void
  }
  listener: {
    controlContentChange: ((payload: unknown) => void) | null
    controlChange: ((payload: unknown) => void) | null
    contentChange: (() => void) | null
  }
  eventBus?: {
    on: (eventName: string, callback: (...args: unknown[]) => void) => void
    off: (eventName: string, callback: (...args: unknown[]) => void) => void
  }
  destroy: () => void
}

function asRecord(v: unknown): Record<string, unknown> | null {
  return v && typeof v === 'object' ? (v as Record<string, unknown>) : null
}

function flattenControlValue(raw: unknown): string | null {
  if (raw == null) return null
  if (typeof raw === 'string') return raw
  if (typeof raw === 'number' || typeof raw === 'boolean') return String(raw)
  if (Array.isArray(raw)) {
    const parts: string[] = []
    for (const el of raw) {
      if (typeof el === 'string' || typeof el === 'number' || typeof el === 'boolean') {
        parts.push(String(el))
        continue
      }
      const o = asRecord(el)
      if (!o || o.value == null) continue
      if (typeof o.value === 'string' || typeof o.value === 'number' || typeof o.value === 'boolean') {
        parts.push(String(o.value))
      }
    }
    const s = parts.join('')
    return s.length ? s : null
  }
  return String(raw)
}

function asBool(v: unknown): boolean | null {
  if (typeof v === 'boolean') return v
  return null
}

function asNum(v: unknown): number | null {
  if (typeof v === 'number' && Number.isFinite(v)) return v
  if (v == null || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

function asStr(v: unknown): string | null {
  if (v == null) return null
  return String(v)
}

function snapFromUnknown(raw: unknown): CeControlSnapshot {
  const o = asRecord(raw) ?? {}
  const control = asRecord(o.control) ?? o
  const flex = control.flexDirection
  const extension = asRecord(control.extension)
  const fillPh = readFillPlaceholder(extension)
  return {
    id:
      (control.id as string | null | undefined) ??
      (o.controlId as string | null | undefined) ??
      null,
    conceptId: (control.conceptId as string | null | undefined) ?? null,
    type: (control.type as string | null | undefined) ?? null,
    value: flattenControlValue(control.value ?? o.value),
    code: (control.code as string | null | undefined) ?? null,
    disabled: asBool(control.disabled),
    valueSets: (control.valueSets as CeControlSnapshot['valueSets']) ?? null,
    // 面板展示填写态提示；配置态控件上仍是「占位:xxx」
    placeholder: fillPh || asStr(control.placeholder),
    minWidth: asNum(control.minWidth),
    underline: asBool(control.underline),
    border: asBool(control.border),
    prefix: asStr(control.prefix),
    preText: asStr(control.preText),
    postText: asStr(control.postText),
    flexDirection: flex === 'row' || flex === 'column' ? flex : null,
    dateFormat: asStr(control.dateFormat),
    font: asStr(control.font),
    size: asNum(control.size),
    bold: asBool(control.bold),
    italic: asBool(control.italic),
    highlight: asStr(control.highlight),
    extension,
  }
}

/**
 * 把 @hufe921/canvas-editor 实例包成 CeEditorHandle。
 */
export function createCanvasEditorHandle(editor: CanvasEditorInstance): CeEditorHandle {
  /**
   * 正在录入的 conceptId。
   * 策略（实时回写 + 可见光标）：
   * - setControlValues / setControlProperties 一律即时写（联动 / `$Data` 实时）
   * - CE 写完会 `isSetCursor:false`，text/date 录入中须还原选区并切回表内 positionContext
   * - 不用 executeLocationControl（会跳到控件头/尾）
   */
  let editingConceptId: string | null = null

  /**
   * CE listener 只有单槽；父桥 + SubSheetBridge 会同时订阅。
   * 禁止用 prev 链式覆盖：Sub 重绑 unbind 会把 Parent 的 handler 冲掉。
   */
  const contentHandlers = new Set<(payload: unknown) => void>()
  const focusHandlers = new Set<(payload: unknown) => void>()
  const docHandlers = new Set<() => void>()
  const origContent = editor.listener.controlContentChange
  const origFocus = editor.listener.controlChange
  const origDoc = editor.listener.contentChange
  editor.listener.controlContentChange = (payload: unknown) => {
    for (const h of [...contentHandlers]) h(payload)
    if (typeof origContent === 'function') origContent(payload)
  }
  editor.listener.controlChange = (payload: unknown) => {
    const snap = snapFromUnknown(payload)
    editingConceptId = snap.conceptId?.trim() || null
    for (const h of [...focusHandlers]) h(payload)
    if (typeof origFocus === 'function') origFocus(payload)
  }
  editor.listener.contentChange = () => {
    for (const h of [...docHandlers]) h()
    if (typeof origDoc === 'function') origDoc()
  }

  function ceTypeByConceptId(conceptId: string): string | null {
    const list = editor.command.getControlList?.() ?? []
    for (const raw of list) {
      const o = asRecord(raw) ?? {}
      const control = asRecord(o.control) ?? o
      if (asStr(control.conceptId) === conceptId) {
        return asStr(control.type)?.toLowerCase() || null
      }
    }
    return null
  }

  /** text/date 有中间光标；select/radio/checkbox 没有 */
  function isCaretSensitiveCeType(type: string | null | undefined): boolean {
    const t = (type ?? '').toLowerCase()
    return t === 'text' || t === 'date'
  }

  /**
   * CE setValue/setProps 结束渲染固定 isSetCursor:false，会把光标藏掉；
   * 表内还必须先 setPositionContext，否则 range 落在错误 elementList 上——能输入但看不见光标。
   */
  function shouldPreserveCaret(): boolean {
    const editing = editingConceptId?.trim()
    if (!editing) return false
    return isCaretSensitiveCeType(ceTypeByConceptId(editing))
  }

  type SavedRange = {
    startIndex?: number
    endIndex?: number
    tableId?: string | null
    startTdIndex?: number | null
    endTdIndex?: number | null
    startTrIndex?: number | null
    endTrIndex?: number | null
  }

  function captureRange(): SavedRange | null {
    if (!shouldPreserveCaret() || typeof editor.command.getRange !== 'function') return null
    try {
      return editor.command.getRange() ?? null
    } catch {
      return null
    }
  }

  function restoreSavedRange(range: SavedRange): void {
    const start = range.startIndex
    const end = range.endIndex
    if (typeof start !== 'number' || typeof end !== 'number' || start < 0 || end < 0) return
    try {
      const tableId = range.tableId?.trim() || null
      if (tableId && typeof editor.command.executeSetPositionContext === 'function') {
        editor.command.executeSetPositionContext({
          isTable: true,
          tableId,
          startTrIndex: range.startTrIndex ?? null,
          startTdIndex: range.startTdIndex ?? null,
        })
      }
      if (typeof editor.command.executeSetRange !== 'function') return
      editor.command.executeSetRange(
        start,
        end,
        tableId,
        range.startTdIndex ?? undefined,
        range.endTdIndex ?? undefined,
        range.startTrIndex ?? undefined,
        range.endTrIndex ?? undefined,
      )
    } catch (e) {
      logger.debug('[ce] restore caret failed', e)
    }
  }

  function withCaretPreserve(fn: () => void): void {
    const saved = captureRange()
    fn()
    if (saved) restoreSavedRange(saved)
  }

  function applySetValues(updates: CeControlValueUpdate[]): void {
    if (updates.length === 0) return
    const list = editor.command.getControlList?.() ?? []
    const typeByConcept = new Map<string, string>()
    for (const raw of list) {
      const o = asRecord(raw) ?? {}
      const control = asRecord(o.control) ?? o
      const cid = asStr(control.conceptId)
      const typ = asStr(control.type)
      if (cid && typ) typeByConcept.set(cid, typ)
    }
    const payload = updates.map((u) => {
      const raw =
        u.code != null && String(u.code).length > 0 ? u.code : u.value
      const typ = typeByConcept.get(u.conceptId)?.toLowerCase()
      if (typ === 'date' && typeof raw === 'string' && raw.length > 0) {
        return { conceptId: u.conceptId, value: [{ value: raw }] }
      }
      return { conceptId: u.conceptId, value: raw }
    })
    if (typeof editor.command.executeSetControlValueList !== 'function') {
      throw new Error('[ce] executeSetControlValueList 不可用')
    }
    editor.command.executeSetControlValueList(payload)
  }

  function applySetProps(updates: CeControlPropertiesUpdate[]): void {
    if (updates.length === 0) return
    const payload = updates.map((u) => ({
      ...(u.conceptId ? { conceptId: u.conceptId } : {}),
      ...(u.id ? { id: u.id } : {}),
      properties: u.properties,
    }))
    if (typeof editor.command.executeSetControlPropertiesList !== 'function') {
      throw new Error('[ce] executeSetControlPropertiesList 不可用')
    }
    editor.command.executeSetControlPropertiesList(payload)
  }

  const setValues = (updates: CeControlValueUpdate[]) => {
    // CE ISetControlValueOption 只有 value：选择类须已是 code；text 类为显示值
    // DATE：字符串会走 setSelect 并按字符拆开；应传 [{ value }] 走 setValue，回显才稳
    if (updates.length === 0) return
    withCaretPreserve(() => applySetValues(updates))
  }

  const setProps = (updates: CeControlPropertiesUpdate[]) => {
    if (updates.length === 0) return
    withCaretPreserve(() => applySetProps(updates))
  }

  return {
    getControlList() {
      const list = editor.command.getControlList() ?? []
      return list.map(snapFromUnknown)
    },
    getControlByConceptId(conceptId: string) {
      const list = this.getControlList()
      return list.find((c) => c.conceptId === conceptId) ?? null
    },
    setControlValues: setValues,
    setControlProperties: setProps,
    noteControlEditing(conceptId: string | null) {
      editingConceptId = conceptId?.trim() || null
    },
    /** 仅当仍登记为 expected 时清录入态（表内失焦，避免冲掉已切到父单的焦点登记） */
    clearControlEditingIf(expected: string) {
      const id = expected.trim()
      if (!id || editingConceptId !== id) return
      editingConceptId = null
    },
    insertControl(payload: CeInsertControlPayload) {
      const fillPh = (payload.fillPlaceholder ?? '请输入').trim() || '请输入'
      const control: Record<string, unknown> = {
        type: payload.type,
        conceptId: payload.conceptId,
        placeholder: payload.placeholder ?? '占位:未挂字段',
        value: null,
        underline: payload.underline !== false,
        // 填写态打开文档还会再锁；设计态 designMode 仍可删
        deletable: false,
        extension: withFillPlaceholder(null, fillPh),
      }
      if (payload.minWidth != null && payload.minWidth > 0) {
        control.minWidth = payload.minWidth
      }
      if (payload.border != null) control.border = payload.border
      if (payload.prefix) control.prefix = payload.prefix
      if (payload.preText) control.preText = payload.preText
      if (payload.postText) control.postText = payload.postText
      if (payload.dateFormat) control.dateFormat = payload.dateFormat
      if (payload.valueSets) {
        control.valueSets = payload.valueSets
        control.code = null
        if (payload.type === 'radio' || payload.type === 'checkbox') {
          control.flexDirection = payload.flexDirection ?? 'row'
        }
      } else if (payload.flexDirection) {
        control.flexDirection = payload.flexDirection
      }
      if (payload.disabled != null) control.disabled = payload.disabled
      editor.command.executeInsertControl({
        type: 'control',
        value: '',
        control,
      })
    },
    insertElementList(elements: unknown[]) {
      const list = Array.isArray(elements) ? elements : []
      if (!list.length) return
      if (typeof editor.command.executeInsertElementList !== 'function') {
        throw new Error('[ce] executeInsertElementList 不可用，无法在光标处插入')
      }
      editor.command.executeInsertElementList(list)
    },
    setEditorMode(mode) {
      if (typeof editor.command.executeMode === 'function') {
        editor.command.executeMode(mode)
      }
    },
    setZone(zone) {
      // EditorZone 为字符串枚举（header/main/footer），直接传字面量
      const cmd = editor.command as unknown as {
        executeSetZone?: (z: string) => void
        executeSetRange?: (startIndex: number, endIndex: number) => void
      }
      if (typeof cmd.executeSetZone !== 'function') return
      cmd.executeSetZone(zone)
      // 切区时 CE 会 clearRange(-1,-1)；range 非法时键盘输入会被 insertElementList 直接丢弃，
      // 表现为「点了页眉却打不进字」。这里把光标落到该区最后一个元素上。
      if (typeof cmd.executeSetRange !== 'function') return
      try {
        const doc = asRecord(this.getDocument())
        const list = doc ? doc[zone] : null
        const idx = Array.isArray(list) && list.length > 0 ? list.length - 1 : 0
        cmd.executeSetRange(idx, idx)
      } catch (e) {
        logger.debug('[ce] restore caret on zone switch failed', e)
      }
    },
    setReadonly(readonly: boolean) {
      this.setEditorMode(readonly ? 'readonly' : 'form')
    },
    onControlContentChange(handler) {
      const wrap = (payload: unknown) => {
        const snap = snapFromUnknown(payload)
        // getControlValue 返回规范化 string / code，比 control.value(IElement[]) 更稳
        let value = snap.value
        let code = snap.code
        if (snap.conceptId) {
          try {
            const got = editor.command.getControlValue({ conceptId: snap.conceptId })
            const row = Array.isArray(got) ? asRecord(got[0]) : asRecord(got)
            if (row) {
              if (row.value != null) value = flattenControlValue(row.value)
              if (row.innerText != null && (value == null || value === '')) {
                value = String(row.innerText)
              }
              if (row.code != null) code = String(row.code)
            }
          } catch (e) {
            logger.debug('[ce] getControlValue failed', snap.conceptId, e)
          }
        }
        const p: CeControlContentChangePayload = {
          conceptId: snap.conceptId,
          value,
          code,
          control: { ...snap, value, code },
        }
        handler(p)
      }
      contentHandlers.add(wrap)
      return () => {
        contentHandlers.delete(wrap)
      }
    },
    onControlFocus(handler) {
      const wrap = (payload: unknown) => {
        const snap = snapFromUnknown(payload)
        const p: CeControlFocusPayload = {
          conceptId: snap.conceptId,
          id: snap.id,
          control: snap,
        }
        handler(p)
      }
      focusHandlers.add(wrap)
      return () => {
        focusHandlers.delete(wrap)
      }
    },
    onDocumentChange(handler) {
      docHandlers.add(handler)
      return () => {
        docHandlers.delete(handler)
      }
    },
    onRangeElementClick(handler) {
      const bus = editor.eventBus
      if (!bus?.on || !bus?.off) return () => {}
      const fn = () => {
        queueMicrotask(() => {
          try {
            const ctx = editor.command.getRangeContext?.()
            if (!ctx) {
              handler({ extension: null, tableExtension: null, isTable: false })
              return
            }
            const table = asRecord(ctx.tableElement)
            const tableExtension = asRecord(table?.extension)
            const start = asRecord(ctx.startElement)
            let ext = asRecord(start?.extension)
            // 点在格内文本上时 extension 在元素上；否则回退单元格 extension
            if (!ext && ctx.isTable && ctx.trIndex != null && ctx.tdIndex != null) {
              const trList = Array.isArray(table?.trList) ? table!.trList : []
              const tr = asRecord(trList[ctx.trIndex as number])
              const tdList = Array.isArray(tr?.tdList) ? tr!.tdList : []
              const td = asRecord(tdList[ctx.tdIndex as number])
              ext = asRecord(td?.extension)
            }
            handler({
              extension: ext,
              tableExtension,
              isTable: !!ctx.isTable,
            })
          } catch {
            handler({ extension: null, tableExtension: null, isTable: false })
          }
        })
      }
      bus.on('mouseup', fn)
      return () => bus.off('mouseup', fn)
    },
    getDocument() {
      const result = editor.command.getValue()
      const rec = asRecord(result)
      if (rec && 'data' in rec) return rec.data
      return result
    },
    setDocument(data: unknown) {
      // 整表替换后 conceptId / 控件 id 可能失效
      editingConceptId = null
      if (typeof editor.command.executeSetValue !== 'function') {
        throw new Error('[ce] executeSetValue 不可用')
      }
      editor.command.executeSetValue(data)
    },
    destroy() {
      contentHandlers.clear()
      focusHandlers.clear()
      docHandlers.clear()
      editingConceptId = null
      editor.listener.controlContentChange = origContent
      editor.listener.controlChange = origFocus
      editor.listener.contentChange = origDoc
      editor.destroy()
    },
  }
}
