import type {
  ITemperatureChartData,
  TemperatureChartOrientation,
} from './types'
import type { LayoutStructureNode } from './structure'
import { paintTemperatureChart } from './renderer'

/**
 * Node / 浏览器出图门面。
 *
 * Node 静默存档前须加载 Konva canvas 后端：
 * ```ts
 * import 'konva/canvas-backend'
 * import { TempChartExporter } from '@lijian/temp-chart-core'
 * ```
 */
export class TempChartExporter {
  renderDataURL(
    data: ITemperatureChartData,
    options: {
      orientation?: TemperatureChartOrientation
      pixelRatio?: number
      /** 布局树；缺省用默认示例树（应传入护理落库 structure） */
      structure?: LayoutStructureNode
      /** 是否在返回后销毁 stage（默认 true） */
      destroy?: boolean
    } = {},
  ) {
    const result = paintTemperatureChart(data, {
      orientation: options.orientation,
      pixelRatio: options.pixelRatio,
      structure: options.structure,
      interactive: false,
    })
    if (options.destroy !== false) {
      result.stage.destroy()
    }
    return {
      dataURL: result.dataURL,
      width: result.width,
      height: result.height,
      stage: options.destroy === false ? result.stage : undefined,
    }
  }
}
