/**
 * @sheet/dom-gui — 医疗文书 DOM 录入（Vue 3 + Naive UI）。
 *
 * - SheetTable：多行表格式（RECORD）
 * - SheetForm：轻量单表（临时整改单等；Image/Video/File 需 host.uploadFile）
 * 正式版式单表请用 @sheet/ce-gui 的 CeSheetForm。
 */

export { default as SheetTable } from './components/SheetTable.vue'
export type { SheetTableHost } from './components/SheetTable.vue'
export { default as SheetForm } from './components/SheetForm.vue'
export type { SheetFormHost } from './composables/sheetFormHost'
export type { SheetTableTheme } from './theme'
export type { SheetInteractionMode } from '@sheet/core'
export { sheetThemeStyle, SHEET_THEME_VARS } from './theme'
/** 行/字段视图类型（由 SheetTable / SheetForm 组装后传入） */
export type { FieldViewModel, GlobalMessage, SheetContext } from './composables/fieldTypes'
