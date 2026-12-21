/**
 * @sheet/core — 医疗文书电子化配置平台核心库
 *
 * 元数据驱动表单引擎：配置加载、脚本联动、自动计算、校验。
 * 不依赖任何 UI 框架与 DOM，可在浏览器 / Node.js 环境运行。
 *
 * 公共面：
 * - 实体层：元数据层（Sheet/SheetItem/SheetItemOption）、数据实例层（SheetRecord/SheetRecordDetail）
 * - 引擎层：SheetEngine（联动/脚本/自写变更执行/校验）
 * - 传输类型（*Data，JSON 配置与记录数据的线格式）
 */

// 实体层（元数据实体自带配置 + 运行时状态）
export { Sheet } from './entities/meta/Sheet'
export { SheetRecord } from './entities/meta/SheetRecord'
export { SheetItem, SheetItemUi, SheetItemValues } from './entities/meta/SheetItem'
export { SheetItemOption } from './entities/meta/SheetItemOption'

// 引擎层
export { SheetEngine } from './engine/sheetEngine'
export type { SheetEngineOptions, FieldViewSnapshot, SheetInteractionMode } from './engine/sheetEngine'
export {
  PARAM_TRIGGER,
  SCORE_TRIGGER,
  SHEET_TRIGGER,
  DATA_TRIGGER,
  isParamTriggerToken,
  isScoreTriggerToken,
  isSheetTriggerToken,
} from './engine/triggerTokens'
export { validateItem } from './engine/validate'
export { logger, setLogger, resetLogger } from './utils/logger'
export type { Logger, LogFn } from './utils/logger'

// 传输类型（JSON 线格式）
export * from './types/config'
export * from './types/record'
export * from './types/selfChange'
export * from './types/runtime'
export * from './types/events'
export * from './types/adapters'

// Demo 辅助：向内部 sql.js 实例 seed 演示字典表（optionSource 为 SQL 的选项脚本使用）
export { seedDemoDictData } from './adapters/mock'
export { parseExtBool, toFlag, isFlagOn } from './utils/extBool'
export {
  isCompleteNumberValue,
  isNumberControlType,
  isPartialNumberInput,
  sanitizeNumberInputForCe,
} from './utils/numberInput'
export { configHasWeightedScores, itemHasWeightedScores } from './utils/scoring'
export {
  isHiddenControlType,
  isPresentationOmittedControlType,
} from './utils/controlKinds'
export {
  DEFAULT_FILE_ACCEPT_SUFFIXES,
  DEFAULT_IMAGE_ACCEPT,
  DEFAULT_IMAGE_SUFFIXES,
  DEFAULT_VIDEO_ACCEPT,
  DEFAULT_VIDEO_SUFFIXES,
  MEDIA_MULTI_SEP,
  fileMatchesSuffixes,
  isFileControlType,
  isImageControlType,
  isMediaControlType,
  isMediaValueEmpty,
  isVideoControlType,
  mediaAcceptAttr,
  normalizeSuffixList,
  parseMediaEntries,
  readFileAcceptSuffixes,
  readMediaMaxCount,
  readMediaMulti,
  serializeMediaEntries,
} from './utils/mediaUpload'
export type { SheetMediaEntry, SheetUploadRef } from './utils/mediaUpload'
export {
  applyComboboxPick,
  isComboboxControlType,
  readComboboxPickMode,
} from './utils/combobox'
export type { ComboboxPickMode } from './utils/combobox'

/** 表格多行 init / 批量 addRows 脚本缓存会话（默认关闭） */
export {
  beginScriptCacheSession,
  endScriptCacheSession,
  isScriptCacheSessionActive,
} from './script/scriptCache'

export {
  composeChoice,
  missingAdditionalOptions,
  parseCodes,
} from './choice/selection'
export type { ChoiceOptionLike, ChoiceSnapshot } from './choice/selection'

/** TableSheet：子文书表格 + tempCode / 组表 / 按需加载 / 导出组装 */
export {
  TABLE_SHEET_TEMP_CONCEPT_PREFIX,
  CE_DEFAULT_PAGE_WIDTH,
  CE_DEFAULT_PAGE_MARGINS,
  TABLE_SHEET_ACTION_COL_WIDTH,
  TABLE_SHEET_ACTION_ADD_COLOR,
  TABLE_SHEET_ACTION_DELETE_COLOR,
  ceContentWidth,
  equalColgroupFill,
  normalizeTableSheetDataColgroup,
  buildTableSheetActionLink,
  readTableSheetActionFromExtension,
  isTableSheetControlType,
  isNonFieldControlType,
  readChildSheetCode,
  readTableSheetWidth,
  encodeSubSheetIds,
  parseSubSheetIds,
  fieldValueFromSubSheetIds,
  newRecordId,
  isTableSheetTempConceptId,
  collectTableSheetParentCodesFromDocument,
  readTableSheetColgroupFromDocument,
  allocTempCode,
  assignTempCodesForRow,
  composeParentRecordWithSubSheets,
  buildTableSheetHeaderElement,
  tableSheetColumnsFromConfig,
  tableSheetDataColumnsFromConfig,
  buildTableSheetElementWithRows,
  snapshotRowItemsForTable,
  findItemByTempCode,
  loadTableSheetSession,
  createTableSheetRow,
  buildTableSheetColumnDataBag,
  TableSheetHostRuntime,
} from './tableSheet'
export type {
  TableSheetRowSession,
  TableSheetSession,
  LoadTableSheetSessionInput,
  AddTableSheetRowInput,
  TableSheetHostRuntimeContext,
  TableSheetColumnAttrBag,
} from './tableSheet'
export {
  resolveDataProp,
  isTableSheetColumnBag,
  mapTableSheetColumnAttr,
} from './runtime/dataBag'

/** 记录模块 CE 预览（横版表格） */
export {
  RECORD_CE_LANDSCAPE_WIDTH,
  RECORD_CE_LANDSCAPE_HEIGHT,
  RECORD_CE_EDITOR_OPTIONS,
  recordPreviewColumnsFromConfig,
  buildDefaultRecordCeDocument,
  fillRecordCeDocument,
  resolveRecordCeDocumentForDesigner,
} from './recordPreview/document'
export type { RecordPreviewColumn } from './recordPreview/document'

/** CE 轨：配置清洗 + Engine↔canvas-editor 同步桥 */
export {
  CE_BINDABLE_CONTROL_TYPES,
  isCeBindableControlType,
  sanitizeConfigForCe,
  sheetControlToCeType,
  optionsToValueSets,
  buildInsertPayloadForItem,
  ceLayoutPlaceholder,
  CE_FILL_PLACEHOLDER_KEY,
  readFillPlaceholder,
  withFillPlaceholder,
  ceDateFormatForControlType,
  cePayloadToFieldTriple,
  fieldTripleToCeUpdate,
  isChoiceControlType,
  assertCeConceptAlignment,
  CeSheetBridge,
  CeSubSheetBridge,
  CE_INVISIBLE_BRACKET,
  ceInvisibleBracketControlOption,
  withCeInvisibleBrackets,
  clonePlainCeDocument,
  withCeFormLockedTables,
  withCeDesignerEditableTables,
  ceFormControlOption,
  ceFormModeRule,
  CE_READONLY_HIGHLIGHT,
  shouldHideUnderlineInPreview,
  applyPreviewUnderlinePolicy,
  CE_REQUIRED_MARK,
  CE_REQUIRED_BRACKET_COLOR,
  CE_DESIGN_BRACE_OPEN,
  stripRequiredMark,
  formRequiredPrefix,
  designRequiredPrefix,
  stripDesignRequiredPrefix,
  CE_PLACEHOLDER_ZONES,
  fillPlaceholders,
  hasPlaceholders,
  hasHeaderArea,
  setHeaderArea,
  EMPTY_HEADER_LINE,
} from './ce'
export type {
  CeBindableControlType,
  CeValueSet,
  CeControlLayoutProps,
  CeControlSnapshot,
  CeControlValueUpdate,
  CeControlPropertiesUpdate,
  CeInsertControlPayload,
  CeControlContentChangePayload,
  CeControlFocusPayload,
  CeEditorHandle,
  CeConceptAlignment,
  CeSheetBridgeOptions,
  SubSheetRowBinding,
  FillPlaceholdersOptions,
} from './ce'
