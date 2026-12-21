import Konva from 'konva'
import { Box } from './layout/Box'

/** 用绘制阶段记录的 nodeBoxes 更新选中高亮 */
export function updateStructureSelection(
  stage: Konva.Stage,
  selectedKey: string | null | undefined,
  nodeBoxes?: Map<string, Box> | null,
): void {
  let layer = stage.getLayers().find((l) => l.name() === 'selection') ?? null
  if (!layer) {
    layer = new Konva.Layer({ name: 'selection', listening: false })
    stage.add(layer)
  }
  layer.destroyChildren()
  const box = selectedKey && nodeBoxes ? nodeBoxes.get(selectedKey) : null
  if (box && box.width > 0 && box.height > 0) {
    layer.add(
      new Konva.Rect({
        x: box.x + 0.5,
        y: box.y + 0.5,
        width: Math.max(0, box.width - 1),
        height: Math.max(0, box.height - 1),
        stroke: '#18a058',
        strokeWidth: 2,
        fill: 'rgba(24, 160, 88, 0.12)',
        dash: [6, 4],
        listening: false,
      }),
    )
  }
  layer.batchDraw()
}
