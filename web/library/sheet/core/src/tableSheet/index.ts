/**
 * TableSheet：父单容器项 + 子文书多行。
 *
 * - 模板项 controlType=TableSheet，ext.childSheetCode
 * - 行 Engine 内可绑字段挂 tempCode，仅当次 CE conceptId
 * - 父项 value = 子记录 id 列表；完整行见 RecordData.subSheets
 * - 配置/行数据由宿主 TableSheetDataSource 按需拉取（见 load.ts）
 * - CE：`CeFormTableSheetRuntime`；移动/无 CE：`TableSheetHostRuntime`
 */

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
} from './helpers'

export {
  loadTableSheetSession,
  createTableSheetRow,
} from './load'
export type {
  TableSheetRowSession,
  TableSheetSession,
  LoadTableSheetSessionInput,
  AddTableSheetRowInput,
} from './load'

export { buildTableSheetColumnDataBag } from './columnProjection'
export type { TableSheetColumnAttrBag } from './columnProjection'

export { TableSheetHostRuntime } from './hostRuntime'
export type { TableSheetHostRuntimeContext } from './hostRuntime'
