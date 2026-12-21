/**
 * @sheet/ce-gui
 * - CeSheetForm：填写 / 预览
 * - CeSheetDesigner：配置（左右栏内置默认；可插槽覆盖；内置排版条）
 * - CeDesignerFormatBar / ItemRail / ItemPanel：可单独复用的默认子件
 */

export { default as CeSheetForm } from './components/CeSheetForm.vue'
export type { CeSheetFormHost, CePresentation } from './components/CeSheetForm.vue'

export { default as CeSheetDesigner } from './components/CeSheetDesigner.vue'
export type { DesignerApi } from './components/CeSheetDesigner.vue'

export { default as CeDesignerFormatBar } from './components/CeDesignerFormatBar.vue'
export { default as CeDesignerItemRail } from './components/CeDesignerItemRail.vue'
export { default as CeDesignerItemPanel } from './components/CeDesignerItemPanel.vue'

export { createCanvasEditorHandle } from './adapter/createCanvasEditorHandle'
export type { CanvasEditorInstance } from './adapter/createCanvasEditorHandle'

/** 再导出 core CE 轨常用符号，宿主可少写一层路径 */
export {
  CeSheetBridge,
  assertCeConceptAlignment,
  ceLayoutPlaceholder,
  CE_INVISIBLE_BRACKET,
  ceInvisibleBracketControlOption,
  withCeInvisibleBrackets,
  buildInsertPayloadForItem,
  sheetControlToCeType,
  sanitizeConfigForCe,
  isCeBindableControlType,
} from '@sheet/core'
export type {
  CeEditorHandle,
  CeConceptAlignment,
  CeControlSnapshot,
  CeControlLayoutProps,
  ChildSheetInfo,
  ChildSheetSource,
} from '@sheet/core'
