/** GUI 出口：画布 / 结构侧栏 / 布局编辑一体（含树↔图选中联动） */
export { default as TempChartView } from './TempChartView.vue'
export { default as LayoutStructurePanel } from './LayoutStructurePanel.vue'
export { default as TempChartLayoutEditor } from './TempChartLayoutEditor.vue'

export {
  paintTemperatureChart,
  TempChartExporter,
  DEFAULT_DATA,
  TIME_SLOTS,
  DAY_COUNT,
  createDefaultLayoutStructure,
  cloneStructure,
  findStructureNode,
  type ITemperatureChartData,
  type ITemperatureBottomData,
  type ITemperatureEvent,
  type IVitalRecord,
  type TemperatureSite,
  type BottomDayCell,
  type LayoutStructureNode,
  type LayoutStructureType,
  type PropFieldSpec,
} from '@lijian/temp-chart-core'
