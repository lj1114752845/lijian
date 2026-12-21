/**
 * CE 轨：配置清洗 + Engine↔canvas-editor 同步桥
 */

export {
  CE_BINDABLE_CONTROL_TYPES,
  isCeBindableControlType,
  sanitizeConfigForCe,
} from './sanitizeConfig'
export type { CeBindableControlType } from './sanitizeConfig'

export type {
  CeValueSet,
  CeControlLayoutProps,
  CeControlSnapshot,
  CeControlValueUpdate,
  CeControlPropertiesUpdate,
  CeInsertControlPayload,
  CeControlContentChangePayload,
  CeControlFocusPayload,
  CeEditorHandle,
} from './types'
export {
  CE_INVISIBLE_BRACKET,
  ceInvisibleBracketControlOption,
  withCeInvisibleBrackets,
} from './brackets'

export { clonePlainCeDocument } from './cloneDocument'

export {
  withCeFormLockedTables,
  withCeDesignerEditableTables,
  ceFormControlOption,
  ceFormModeRule,
  CE_READONLY_HIGHLIGHT,
} from './formDocument'

export {
  shouldHideUnderlineInPreview,
  applyPreviewUnderlinePolicy,
} from './previewUnderline'

export {
  sheetControlToCeType,
  optionsToValueSets,
  buildInsertPayloadForItem,
  ceLayoutPlaceholder,
  CE_FILL_PLACEHOLDER_KEY,
  readFillPlaceholder,
  withFillPlaceholder,
  ceDateFormatForControlType,
  cePayloadToFieldTriple,
  normalizeCeAdditionalText,
  fieldTripleToCeUpdate,
  isChoiceControlType,
} from './mapping'

export {
  CE_REQUIRED_MARK,
  CE_REQUIRED_BRACKET_COLOR,
  CE_DESIGN_BRACE_OPEN,
  stripRequiredMark,
  formRequiredPrefix,
  designRequiredPrefix,
  stripDesignRequiredPrefix,
} from './requiredMark'

export { assertCeConceptAlignment } from './alignment'
export type { CeConceptAlignment } from './alignment'

export { CeSheetBridge } from './bridge'
export type { CeSheetBridgeOptions } from './bridge'

export { CeSubSheetBridge } from './subSheetBridge'
export type { SubSheetRowBinding } from './subSheetBridge'

export {
  CE_PLACEHOLDER_ZONES,
  fillPlaceholders,
  hasPlaceholders,
} from './placeholder'
export type { FillPlaceholdersOptions } from './placeholder'

export {
  EMPTY_HEADER_LINE,
  hasHeaderArea,
  setHeaderArea,
} from './headerArea'
