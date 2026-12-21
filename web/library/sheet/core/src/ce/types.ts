/**
 * canvas-editor 适配面：bridge 只依赖本接口，便于单测与换壳。
 * GUI 层用真实 Editor 实现 createCanvasEditorHandle。
 */

export interface CeValueSet {
  value: string
  code: string
}

/** 配置态可编辑的版式属性（prefix/postfix 不放面板：配置态用 CE 默认 {}，填写/预览改零宽括号） */
export interface CeControlLayoutProps {
  minWidth?: number | null
  underline?: boolean | null
  border?: boolean | null
  /**
   * 填写态提示文字（存 extension.fillPlaceholder）。
   * 配置态控件上显示的仍是「占位:标题」。
   */
  placeholder?: string | null
  /** 必填红星写在 prefix（CE 用 bracketColor 着色） */
  prefix?: string | null
  preText?: string | null
  postText?: string | null
  flexDirection?: 'row' | 'column' | null
  dateFormat?: string | null
  font?: string | null
  size?: number | null
  bold?: boolean | null
  italic?: boolean | null
  highlight?: string | null
}

export interface CeControlSnapshot extends CeControlLayoutProps {
  id?: string | null
  conceptId?: string | null
  type?: string | null
  value?: string | null
  /** SELECT/RADIO/CHECKBOX 的存储码（有则优先于 value） */
  code?: string | null
  disabled?: boolean | null
  valueSets?: CeValueSet[] | null
  /** 原始 extension（含 fillPlaceholder） */
  extension?: Record<string, unknown> | null
}

export interface CeControlValueUpdate {
  conceptId: string
  value: string | null
  code?: string | null
}

export interface CeControlPropertiesUpdate {
  conceptId?: string
  id?: string
  properties: Record<string, unknown>
}

export interface CeInsertControlPayload {
  /** CE ControlType 字符串，如 text / select / radio / checkbox / date */
  type: string
  conceptId: string
  /** 配置态显示用（通常 占位:标题） */
  placeholder?: string | null
  /** 填写态提示，写入 extension.fillPlaceholder */
  fillPlaceholder?: string | null
  valueSets?: CeValueSet[] | null
  disabled?: boolean
  /** 最小宽度 px；省略则内容自适应 */
  minWidth?: number | null
  /** 默认 true */
  underline?: boolean | null
  border?: boolean | null
  /** 配置态必填红星等：写入 CE control.prefix */
  prefix?: string | null
  preText?: string | null
  postText?: string | null
  flexDirection?: 'row' | 'column' | null
  dateFormat?: string | null
}

export interface CeControlContentChangePayload {
  conceptId?: string | null
  value?: string | null
  code?: string | null
  control?: CeControlSnapshot | null
}

export interface CeControlFocusPayload {
  conceptId?: string | null
  id?: string | null
  control?: CeControlSnapshot | null
}

/**
 * 编辑器句柄：读写控件、监听内容/焦点、插入控件、只读模式、文档序列化。
 */
export interface CeEditorHandle {
  getControlList(): CeControlSnapshot[]
  getControlByConceptId(conceptId: string): CeControlSnapshot | null
  setControlValues(updates: CeControlValueUpdate[]): void
  setControlProperties(updates: CeControlPropertiesUpdate[]): void
  /**
   * 登记当前正在录入的 conceptId（父单项码或表内 ts_*）。
   * text/date 录入中写其它控件后，CE handle 会还原选区保光标；值本身始终即时写。
   */
  noteControlEditing?(conceptId: string | null): void
  /**
   * 仅当仍登记为 expected 时清录入态。
   * 表内失焦用：避免冲掉 controlChange 已切到父单项的焦点登记。
   */
  clearControlEditingIf?(expected: string): void
  insertControl(payload: CeInsertControlPayload): void
  /**
   * 在当前光标处插入元素列表（表格 / 文本等）。
   * 对应 canvas-editor `executeInsertElementList`；勿用 setDocument + push 到末尾。
   */
  insertElementList?(elements: unknown[]): void
  /** edit=配置；form=填写（仅控件可编）；readonly=预览（保留勾选态）；print 仅打印场景慎用（会收成纯文本） */
  setEditorMode(mode: 'edit' | 'form' | 'readonly' | 'print' | 'design'): void
  /**
   * 切换可编辑区（header/main/footer）。仅配置态使用：
   * 页眉区默认可编辑，但空页眉高度为 0 时无处可点，需显式跳入。
   */
  setZone?(zone: 'header' | 'main' | 'footer'): void
  setReadonly(readonly: boolean): void
  onControlContentChange(
    handler: (payload: CeControlContentChangePayload) => void,
  ): () => void
  onControlFocus(handler: (payload: CeControlFocusPayload) => void): () => void
  onDocumentChange?(handler: () => void): () => void
  /**
   * 鼠标抬起后读当前选区 startElement.extension（及单元格 / 表格 extension）。
   * 用于 TableSheet 操作列文本按钮（非 control），以及配置态选中表格。
   */
  onRangeElementClick?(
    handler: (payload: {
      extension: Record<string, unknown> | null
      /** 光标所在表格的 extension（TableSheet 的 parentItemCode 在此） */
      tableExtension: Record<string, unknown> | null
      isTable: boolean
    }) => void,
  ): () => void
  getDocument(): unknown
  setDocument(data: unknown): void
  destroy(): void
}

