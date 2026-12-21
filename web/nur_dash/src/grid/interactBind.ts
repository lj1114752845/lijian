import interact from 'interactjs'
import { clampRect, measureCells, pxToCell, rectToStyle } from './math'
import {
  MIN_PANEL_H,
  MIN_PANEL_W,
  type GridRect,
} from '../model/types'

export interface DashInteractOptions {
  getCols: () => number
  getRows: () => number
  getMargin: () => [number, number]
  isEdit: () => boolean
  onSelect: (id: string) => void
  onCommit: (id: string, rect: GridRect) => void
}

interface GestureState {
  id: string
  origin: GridRect
  /** 拖拽累计位移（官方文档 position.x/y） */
  x: number
  y: number
}

/**
 * 按 InteractJS 官方文档接线：
 * - 拖拽：transform + 累加 event.dx/dy
 * - 缩放：width/height + transform（deltaRect）
 * - 落点换算格子并写回；允许面板重叠
 */
export function bindDashInteract(canvas: HTMLElement, opts: DashInteractOptions): () => void {
  const stateMap = new WeakMap<Element, GestureState>()

  const metrics = () =>
    measureCells(
      canvas.clientWidth,
      canvas.clientHeight,
      opts.getCols(),
      opts.getRows(),
      opts.getMargin(),
    )

  const readOrigin = (el: HTMLElement): GridRect => ({
    x: Number(el.dataset.gx ?? 0),
    y: Number(el.dataset.gy ?? 0),
    w: Number(el.dataset.gw ?? MIN_PANEL_W),
    h: Number(el.dataset.gh ?? MIN_PANEL_H),
  })

  const applyBaseStyle = (el: HTMLElement, rect: GridRect) => {
    const s = rectToStyle(rect, metrics())
    el.style.left = s.left
    el.style.top = s.top
    el.style.width = s.width
    el.style.height = s.height
    el.style.transform = ''
    el.dataset.gx = String(rect.x)
    el.dataset.gy = String(rect.y)
    el.dataset.gw = String(rect.w)
    el.dataset.gh = String(rect.h)
    el.dataset.x = '0'
    el.dataset.y = '0'
  }

  const panelFromEvent = (event: { target: EventTarget }): HTMLElement | null => {
    const t = event.target as HTMLElement | null
    if (!t || typeof t.closest !== 'function') return null
    return t.closest('.dash-panel')
  }

  const dragCells = (origin: GridRect, dx: number, dy: number): GridRect => {
    const m = metrics()
    return clampRect(
      {
        x: origin.x + Math.round(dx / m.cellW),
        y: origin.y + Math.round(dy / m.cellH),
        w: origin.w,
        h: origin.h,
      },
      opts.getCols(),
      opts.getRows(),
      MIN_PANEL_W,
      MIN_PANEL_H,
    )
  }

  const resizeCells = (
    origin: GridRect,
    tx: number,
    ty: number,
    widthPx: number,
    heightPx: number,
  ): GridRect => {
    const m = metrics()
    const base = rectToStyle(origin, m)
    return clampRect(
      {
        x: pxToCell(parseFloat(base.left) + tx - m.marginX, m.cellW),
        y: pxToCell(parseFloat(base.top) + ty - m.marginY, m.cellH),
        w: Math.max(MIN_PANEL_W, pxToCell(widthPx + m.marginX * 2, m.cellW)),
        h: Math.max(MIN_PANEL_H, pxToCell(heightPx + m.marginY * 2, m.cellH)),
      },
      opts.getCols(),
      opts.getRows(),
      MIN_PANEL_W,
      MIN_PANEL_H,
    )
  }

  const api = interact('.dash-panel[data-editable="true"]', { context: canvas })
    .draggable({
      inertia: false,
      ignoreFrom: '.dash-panel__resize',
      listeners: {
        start(event) {
          if (!opts.isEdit()) return
          const el = panelFromEvent(event)
          const id = el?.dataset.id
          if (!el || !id) return
          stateMap.set(el, { id, origin: readOrigin(el), x: 0, y: 0 })
          opts.onSelect(id)
        },
        move(event) {
          const el = panelFromEvent(event)
          if (!el) return
          const st = stateMap.get(el)
          if (!st) return
          st.x += event.dx
          st.y += event.dy
          const m = metrics()
          const snapX = Math.round(st.x / m.cellW) * m.cellW
          const snapY = Math.round(st.y / m.cellH) * m.cellH
          el.style.transform = `translate(${snapX}px, ${snapY}px)`
        },
        end(event) {
          const el = panelFromEvent(event)
          if (!el) return
          const st = stateMap.get(el)
          if (!st) return
          stateMap.delete(el)
          const next = dragCells(st.origin, st.x, st.y)
          applyBaseStyle(el, next)
          opts.onCommit(st.id, next)
        },
      },
      modifiers: [
        interact.modifiers.restrictRect({
          restriction: canvas,
        }),
      ],
    })
    .resizable({
      inertia: false,
      edges: {
        left: '.dash-panel__resize--w, .dash-panel__resize--nw, .dash-panel__resize--sw',
        right: '.dash-panel__resize--e, .dash-panel__resize--ne, .dash-panel__resize--se',
        top: '.dash-panel__resize--n, .dash-panel__resize--nw, .dash-panel__resize--ne',
        bottom: '.dash-panel__resize--s, .dash-panel__resize--sw, .dash-panel__resize--se',
      },
      listeners: {
        start(event) {
          if (!opts.isEdit()) return
          const el = panelFromEvent(event)
          const id = el?.dataset.id
          if (!el || !id) return
          stateMap.set(el, { id, origin: readOrigin(el), x: 0, y: 0 })
          el.dataset.x = '0'
          el.dataset.y = '0'
          opts.onSelect(id)
        },
        move(event) {
          const el = panelFromEvent(event)
          if (!el) return
          const st = stateMap.get(el)
          if (!st) return

          let x = parseFloat(el.dataset.x || '0') || 0
          let y = parseFloat(el.dataset.y || '0') || 0
          x += event.deltaRect.left
          y += event.deltaRect.top

          Object.assign(el.style, {
            width: `${event.rect.width}px`,
            height: `${event.rect.height}px`,
            transform: `translate(${x}px, ${y}px)`,
          })
          el.dataset.x = String(x)
          el.dataset.y = String(y)
        },
        end(event) {
          const el = panelFromEvent(event)
          if (!el) return
          const st = stateMap.get(el)
          if (!st) return
          stateMap.delete(el)

          const x = parseFloat(el.dataset.x || '0') || 0
          const y = parseFloat(el.dataset.y || '0') || 0
          const next = resizeCells(
            st.origin,
            x,
            y,
            el.getBoundingClientRect().width,
            el.getBoundingClientRect().height,
          )
          applyBaseStyle(el, next)
          opts.onCommit(st.id, next)
        },
      },
      modifiers: [
        interact.modifiers.restrictEdges({
          outer: canvas,
        }),
        interact.modifiers.restrictSize({
          min: { width: 48, height: 36 },
        }),
      ],
    })

  return () => {
    api.unset()
  }
}
