import type {
  DataPanelConfig,
  DataPanelTableStyle,
  DataPanelToolbarControl,
} from '@lijian/data-panel'
import type { BasePanelConfig } from '../baseConfig'

/**
 * 基于 @lijian/data-panel 的图表 / 表格配置。
 * 壳层字段（title / showHeader / 自动滚动等）+ DataPanelConfig。
 */
export interface DashDataPanelConfig extends BasePanelConfig, DataPanelConfig {
  parse: string
  toolbar?: DataPanelToolbarControl[]
  style?: DataPanelTableStyle
}
