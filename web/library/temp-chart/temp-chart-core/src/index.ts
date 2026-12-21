export type {
  TemperatureSite,
  TemperatureChartOrientation,
  IVitalRecord,
  ITemperatureEvent,
  ITemperatureBottomData,
  ITemperaturePatient,
  ITemperatureChartData,
  ITemperatureChartRenderResult,
  BottomDayCell,
} from './types'

export {
  DAY_COUNT,
  TIME_SLOTS,
  TEMP_MIN,
  TEMP_MAX,
  PULSE_MIN,
  PULSE_MAX,
  LAYOUT,
  COLORS,
  DEFAULT_DATA,
  BOTTOM_ROWS,
  SHEET_LABELS,
  GRID_WIDTH,
  GRID_HEIGHT,
} from './constant'

export {
  paintTemperatureChart,
  type PaintTemperatureChartResult,
  type PaintTemperatureChartOptions,
} from './renderer'

export { TempChartExporter } from './exporter'

export {
  formatVitalHoverText,
  buildVitalHoverLines,
  type HoverTextLine,
  type VitalHoverFieldBinds,
} from './hover'

export { hourToSlot, parseDate, addDays, formatDate } from './dateUtil'

export {
  normalizeTemperatureSite,
  temperatureSiteLabel,
} from './temperatureSite'

export { dedupeVitalRecords } from './vitalRecords'

export {
  Size,
  Box,
  EdgeInsets,
  LayoutConstraints,
  LayoutDirection,
  CrossAlign,
  MainAlign,
  LayoutNode,
  StackNode,
  LabelTextNode,
  TitleBlock,
} from './layout'

export {
  createPatientBar,
  paintLayoutTree,
  paintTimeAxis,
  paintChartBand,
  paintRespirationRow,
  paintPainRow,
} from './components'

export type { PatientFieldSpec } from './components/PatientBar'

export {
  createSheetGeometry,
  bindBandY,
  resolvePageInsets,
  pageWidthOf,
  PAGE_CONTENT_WIDTH,
  painY,
  type SheetGeometry,
  type PageInsets,
} from './geometry'

export {
  resolveBlockMargin,
  titleContentHeight,
  textRowContentHeight,
  type BlockMargin,
} from './blockMargin'

export { updateStructureSelection } from './selection'

export {
  ALL_BLOCK_TYPES,
  LAYOUT_TYPE_LABEL,
  allowedChildTypes,
  cloneStructure,
  createDefaultLayoutStructure,
  createEmptyChild,
  editableFieldsForType,
  findStructureNode,
  findStructureParent,
  findFirstStructureByType,
  preferDefaultSelectionKey,
  insertStructureChild,
  moveStructureNode,
  newNodeId,
  readEditableValue,
  removeStructureNode,
  writeEditableValue,
  type LayoutStructureNode,
  type LayoutStructureType,
  type PropFieldKind,
  type PropFieldSpec,
} from './structure'

export { measureLayoutStructure, layoutStructureBoxes } from './measureTree'

export {
  DEFAULT_RED_HOURS,
  parseRedHours,
  parseSlotColorMode,
  resolveTimeAxisPaintOptions,
  resolveTimeSlotColor,
  type SlotColorMode,
  type TimeAxisPaintOptions,
} from './timeSlotStyle'

export {
  DEFAULT_CHART_COLORS,
  resolveChartPaintColors,
  type ChartPaintColors,
} from './chartStyle'

export {
  LAYOUT_CONTAINER_TYPES,
  isLayoutContainerType,
  resolveChartFieldBind,
  resolveRespirationBind,
  resolvePainBind,
  readVitalSlotNumber,
  type ChartFieldBind,
  type BandFieldBind,
} from './dataBind'

export {
  paintSheetTable,
  measureSheetTableHeight,
  resolveVisibleTableRows,
  resolveDayCellParts,
  TABLE_ROW_ROLE_OPTIONS,
  type TableRowRole,
  type ResolvedTableRow,
} from './sheetTable'

export {
  VitalSlotStatus,
  parseVitalSlotStatus,
  hasVitalSlotStatus,
  vitalSlotStatusLabel,
  resolveBreakOnStatus,
} from './slotStatus'
