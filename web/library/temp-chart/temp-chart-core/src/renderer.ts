import Konva from 'konva'
import type {
  ITemperatureChartData,
  TemperatureChartOrientation,
} from './types'
import { KonvaSurface } from './konvaSurface'
import { buildHoverGroup } from './hover'
import { paintLayoutStructure } from './paintTree'
import { measureLayoutStructure, measureLayoutStructureWidth } from './measureTree'
import {
  cloneStructure,
  createDefaultLayoutStructure,
  type LayoutStructureNode,
} from './structure'
import { Box } from './layout/Box'

export type { ITemperatureChartRenderResult } from './types'
import type { ITemperatureChartRenderResult } from './types'

export interface PaintTemperatureChartResult extends ITemperatureChartRenderResult {
  stage: Konva.Stage
  nodeBoxes: Map<string, Box>
  structure: LayoutStructureNode
}

export interface PaintTemperatureChartOptions {
  orientation?: TemperatureChartOrientation
  pixelRatio?: number
  container?: HTMLDivElement | string
  interactive?: boolean
  /** 布局树（真相）；缺省用示例默认树 */
  structure?: LayoutStructureNode
}

/**
 * 按结构树顺序绘制体温单。
 */
export function paintTemperatureChart(
  data: ITemperatureChartData,
  options?: PaintTemperatureChartOptions,
): PaintTemperatureChartResult {
  const orientation = options?.orientation || 'landscape'
  const pr = options?.pixelRatio ?? 2
  Konva.pixelRatio = pr

  const structure = cloneStructure(
    options?.structure ?? createDefaultLayoutStructure(),
  )
  const contentWidth = measureLayoutStructureWidth(structure)
  const contentHeight = measureLayoutStructure(structure, data)
  const surface = new KonvaSurface(contentWidth, contentHeight)
  surface.defs('ce-tc-hatch')

  const painted = paintLayoutStructure(surface, data, structure)

  let outWidth = contentWidth
  let outHeight = Math.max(contentHeight, painted.height)
  let ephemeral: HTMLDivElement | null = null
  let container = options?.container
  if (!container && typeof document !== 'undefined') {
    ephemeral = document.createElement('div')
    ephemeral.style.cssText =
      'position:absolute;left:-99999px;top:0;width:0;height:0;overflow:hidden'
    document.body.appendChild(ephemeral)
    container = ephemeral
  }

  const stage = new Konva.Stage({
    ...(container ? { container } : {}),
    width: outWidth,
    height: outHeight,
  })

  const interactive =
    options?.interactive ?? Boolean(options?.container && !ephemeral)

  if (orientation === 'portrait') {
    outWidth = outHeight
    outHeight = contentWidth
    stage.width(outWidth)
    stage.height(outHeight)
    const wrap = new Konva.Layer({ listening: interactive })
    const g = new Konva.Group({
      x: outWidth,
      y: 0,
      rotation: 90,
      listening: interactive,
    })
    const children = [...surface.layer.getChildren()]
    for (const child of children) {
      child.moveTo(g)
    }
    if (interactive) {
      g.add(
        buildHoverGroup(data, painted.hoverGeometry, {
          fontFamily: surface.fontFamily,
          chartColors: painted.chartColors,
          fieldBinds: painted.fieldBinds,
        }),
      )
    }
    wrap.add(g)
    stage.add(wrap)
  } else {
    stage.add(surface.layer)
    if (interactive) {
      const hoverLayer = new Konva.Layer({ name: 'tc-hover', listening: true })
      hoverLayer.add(
        buildHoverGroup(data, painted.hoverGeometry, {
          fontFamily: surface.fontFamily,
          chartColors: painted.chartColors,
          fieldBinds: painted.fieldBinds,
        }),
      )
      stage.add(hoverLayer)
    }
  }

  const dataURL = stage.toDataURL({
    pixelRatio: pr,
    mimeType: 'image/png',
  })

  if (ephemeral && !options?.container) {
    stage.on('destroy', () => {
      ephemeral?.remove()
    })
  }

  return {
    dataURL,
    width: outWidth,
    height: outHeight,
    stage,
    nodeBoxes: painted.nodeBoxes,
    structure,
  }
}

