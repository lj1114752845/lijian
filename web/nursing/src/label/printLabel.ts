import { createApp, h as vnode, nextTick } from 'vue'
import LabelCanvas from '../components/label/LabelCanvas.vue'
import type { LabelLayout, LabelRow } from '../types/labelLayout'
import {
  A4_HEIGHT_MM,
  A4_WIDTH_MM,
  calcA4Grid,
  paginateRows,
} from './a4Sheet'

const LABEL_PRINT_CSS = `
.label-canvas {
  position: relative; overflow: hidden; box-sizing: border-box;
  background: #fff; border: none !important; box-shadow: none !important;
}
.lw { position: absolute; overflow: hidden; box-sizing: border-box; line-height: 1.15; }
.lw.clamp .text {
  display: -webkit-box; -webkit-box-orient: vertical; overflow: hidden; white-space: normal;
}
.text {
  display: block; white-space: nowrap; text-overflow: ellipsis; overflow: hidden;
  width: 100%; height: 100%;
}
.code-stack {
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  width: 100%; height: 100%; gap: 0.15em;
}
.qr { flex: 1 1 auto; min-height: 0; max-width: 100%; max-height: 100%; object-fit: contain; }
.bar { flex: 1 1 auto; min-height: 0; width: 100%; max-height: 100%; }
.human {
  flex: 0 0 auto; font-size: 0.85em; line-height: 1.1; text-align: center;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis; max-width: 100%;
}
`

function waitPrint(iframe: HTMLIFrameElement): Promise<void> {
  return new Promise<void>((resolve, reject) => {
    const win = iframe.contentWindow
    if (!win) {
      reject(new Error('打印窗口不可用'))
      return
    }
    win.focus()
    win.onafterprint = () => resolve()
    setTimeout(() => resolve(), 1500)
    win.print()
  })
}

async function mountLabelCanvases(
  host: HTMLElement,
  layout: LabelLayout,
  rows: LabelRow[],
): Promise<{ app: ReturnType<typeof createApp>; canvases: Element[] }> {
  const app = createApp({
    render: () =>
      rows.map((row, i) =>
        vnode(LabelCanvas, {
          key: `${i}-${row.bedNo ?? ''}`,
          layout,
          row,
          unit: 'mm',
          design: false,
        }),
      ),
  })
  app.mount(host)
  await nextTick()
  // 等二维码/条码异步绘完（多张略加长）
  await new Promise((r) => setTimeout(r, Math.min(80 + rows.length * 40, 800)))
  const canvases = [...host.querySelectorAll('.label-canvas')]
  if (canvases.length !== rows.length) {
    app.unmount()
    throw new Error('标签渲染失败')
  }
  return { app, canvases }
}

function openPrintFrame(): { iframe: HTMLIFrameElement; doc: Document } {
  const iframe = document.createElement('iframe')
  iframe.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0'
  document.body.appendChild(iframe)
  const doc = iframe.contentDocument
  if (!doc) {
    iframe.remove()
    throw new Error('无法创建打印帧')
  }
  return { iframe, doc }
}

/** 浏览器打印：按模板 mm 尺寸出一页（腕带等单张） */
export async function printLabelLayout(layout: LabelLayout, row: LabelRow): Promise<void> {
  const host = document.createElement('div')
  host.setAttribute('aria-hidden', 'true')
  host.style.cssText = 'position:fixed;left:-10000px;top:0;width:0;height:0;overflow:hidden'
  document.body.appendChild(host)

  let app: ReturnType<typeof createApp> | null = null
  let iframe: HTMLIFrameElement | null = null
  try {
    const mounted = await mountLabelCanvases(host, layout, [row])
    app = mounted.app
    const canvas = mounted.canvases[0]!
    const frame = openPrintFrame()
    iframe = frame.iframe
    const pageW = layout.widthMm
    const pageH = layout.heightMm
    frame.doc.open()
    frame.doc.write(`<!doctype html><html><head><meta charset="utf-8"/><title>标签打印</title>
<style>
@page { size: ${pageW}mm ${pageH}mm; margin: 0; }
html, body { margin: 0; padding: 0; }
body { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
${LABEL_PRINT_CSS}
</style></head><body></body></html>`)
    frame.doc.close()
    frame.doc.body.appendChild(canvas.cloneNode(true))
    await waitPrint(iframe)
  } finally {
    app?.unmount()
    host.remove()
    iframe?.remove()
  }
}

/**
 * A4 竖版多标签：按卡片尺寸网格排布，超出自动分页；打印后沿格线裁剪。
 */
export async function printLabelLayoutsOnA4(
  layout: LabelLayout,
  rows: LabelRow[],
): Promise<void> {
  if (!rows.length) throw new Error('没有可打印的内容')

  const grid = calcA4Grid(layout)
  const pages = paginateRows(rows, grid.perPage)

  const host = document.createElement('div')
  host.setAttribute('aria-hidden', 'true')
  host.style.cssText = 'position:fixed;left:-10000px;top:0;width:0;height:0;overflow:hidden'
  document.body.appendChild(host)

  let app: ReturnType<typeof createApp> | null = null
  let iframe: HTMLIFrameElement | null = null
  try {
    const mounted = await mountLabelCanvases(host, layout, rows)
    app = mounted.app
    const { canvases } = mounted
    const frame = openPrintFrame()
    iframe = frame.iframe
    frame.doc.open()
    frame.doc.write(`<!doctype html><html><head><meta charset="utf-8"/><title>床位卡 A4 打印</title>
<style>
@page { size: ${A4_WIDTH_MM}mm ${A4_HEIGHT_MM}mm; margin: 0; }
html, body { margin: 0; padding: 0; }
body { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
.a4-page {
  width: ${A4_WIDTH_MM}mm;
  height: ${A4_HEIGHT_MM}mm;
  box-sizing: border-box;
  padding: ${grid.marginMm}mm;
  page-break-after: always;
  break-after: page;
}
.a4-page:last-child {
  page-break-after: auto;
  break-after: auto;
}
.a4-grid {
  display: grid;
  grid-template-columns: repeat(${grid.cols}, ${layout.widthMm}mm);
  grid-auto-rows: ${layout.heightMm}mm;
  gap: ${grid.gapMm}mm;
  width: max-content;
}
.a4-cell {
  width: ${layout.widthMm}mm;
  height: ${layout.heightMm}mm;
  box-sizing: border-box;
  overflow: hidden;
  /* 裁剪参考线（打印可见浅灰） */
  outline: 0.2mm dashed #bbb;
  outline-offset: -0.1mm;
}
${LABEL_PRINT_CSS}
</style></head><body></body></html>`)
    frame.doc.close()

    let offset = 0
    for (const pageRows of pages) {
      const pageEl = frame.doc.createElement('div')
      pageEl.className = 'a4-page'
      const gridEl = frame.doc.createElement('div')
      gridEl.className = 'a4-grid'
      for (let i = 0; i < pageRows.length; i++) {
        const cell = frame.doc.createElement('div')
        cell.className = 'a4-cell'
        cell.appendChild(canvases[offset + i]!.cloneNode(true))
        gridEl.appendChild(cell)
      }
      pageEl.appendChild(gridEl)
      frame.doc.body.appendChild(pageEl)
      offset += pageRows.length
    }

    await waitPrint(iframe)
  } finally {
    app?.unmount()
    host.remove()
    iframe?.remove()
  }
}
