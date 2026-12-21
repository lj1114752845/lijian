import {
  computed,
  onBeforeUnmount,
  unref,
  watch,
  type MaybeRef,
  type Ref,
} from 'vue'
import { useDashStore } from './useDashStore'

/** 面板 > 0 用面板；否则用全局；全局 ≤0 则关闭 */
export function resolveIntervalSec(
  panelSec: number | null | undefined,
  globalSec: number | null | undefined,
): number {
  const p = Number(panelSec)
  if (Number.isFinite(p) && p > 0) return Math.min(3600, Math.round(p))
  const g = Number(globalSec)
  if (Number.isFinite(g) && g > 0) return Math.min(3600, Math.round(g))
  return 0
}

export type DashScrollbarInst = {
  scrollTo: (options: { left?: number; top?: number; behavior?: ScrollBehavior } | number, y?: number) => void
  scrollBy: (options: { left?: number; top?: number; behavior?: ScrollBehavior } | number, y?: number) => void
}

/**
 * 床位卡 / 数据列表：自动刷新 + 自动滚动（到底后下次回顶）。
 * 仅展示模式生效；配置模式不滚动、不刷新。
 * 通过 NScrollbar 实例 scrollBy/scrollTo 驱动（与手势滚动同一容器）。
 */
export function usePanelAutoCycle(options: {
  panelScrollSec: MaybeRef<number | null | undefined>
  panelRefreshSec: MaybeRef<number | null | undefined>
  /** 可选：无滚动容器的面板（数据表格/图表）只接自动刷新，不接自动滚动 */
  scrollbarRef?: Ref<DashScrollbarInst | null | undefined>
  /** 可选：面板根，用于探测容器尺寸 */
  rootRef?: Ref<HTMLElement | null | undefined>
  onRefresh: () => void | Promise<void>
  /**
   * 每次滚动占可视高度的比例。
   * 默认 0.9：接近整页，减少底部只露出半行/半卡。
   */
  scrollStepRatio?: number
}) {
  const store = useDashStore()
  let scrollTimer: ReturnType<typeof setInterval> | null = null
  let refreshTimer: ReturnType<typeof setInterval> | null = null
  let refreshKickoff: ReturnType<typeof setTimeout> | null = null

  /** 由 NScrollbar @scroll 同步 */
  let lastTop = 0
  let lastMax = 0
  let lastClientH = 0
  const stepRatio = options.scrollStepRatio ?? 0.9

  const scrollSec = computed(() =>
    resolveIntervalSec(unref(options.panelScrollSec), store.app.value.common.autoScrollIntervalSec),
  )
  const refreshSec = computed(() =>
    resolveIntervalSec(
      unref(options.panelRefreshSec),
      store.app.value.common.autoRefreshIntervalSec,
    ),
  )

  function clearScroll() {
    if (scrollTimer != null) {
      clearInterval(scrollTimer)
      scrollTimer = null
    }
  }

  function clearRefresh() {
    if (refreshKickoff != null) {
      clearTimeout(refreshKickoff)
      refreshKickoff = null
    }
    if (refreshTimer != null) {
      clearInterval(refreshTimer)
      refreshTimer = null
    }
  }

  function findContainer(): HTMLElement | null {
    const root = options.rootRef?.value
    const bar = options.scrollbarRef?.value as (DashScrollbarInst & { $el?: HTMLElement }) | null | undefined
    const scope = root ?? bar?.$el ?? null
    if (!scope || typeof scope.querySelector !== 'function') return null
    return (
      (scope.querySelector('.n-scrollbar-container') as HTMLElement | null) ||
      (scope.querySelector('[class*="scrollbar-container"]') as HTMLElement | null)
    )
  }

  function syncMetricsFromDom() {
    const el = findContainer()
    if (!el) return false
    lastTop = el.scrollTop
    lastClientH = el.clientHeight
    lastMax = Math.max(0, el.scrollHeight - el.clientHeight)
    return lastMax > 4
  }

  /** 给模板 @scroll 绑：同步滚动位置 */
  function onScrollbarScroll(e: Event) {
    const t = e.target as HTMLElement | null
    if (!t) return
    lastTop = t.scrollTop
    lastClientH = t.clientHeight
    lastMax = Math.max(0, t.scrollHeight - t.clientHeight)
  }

  function tickScroll() {
    if (store.mode.value !== 'view') return
    const bar = options.scrollbarRef?.value
    if (!bar?.scrollBy || !bar?.scrollTo) return

    // 每次 tick 先从 DOM 校准（避免从未手动滚过时 lastMax=0）
    syncMetricsFromDom()
    if (lastMax <= 4) return

    const atBottom = lastTop >= lastMax - 4
    if (atBottom) {
      bar.scrollTo({ top: 0, behavior: 'smooth' })
      lastTop = 0
      return
    }
    // 一次翻近一整屏，避免底部只露出半行/半卡
    const viewH = lastClientH || 120
    const step = Math.round(viewH * stepRatio)
    bar.scrollBy({ top: Math.max(step, 1), behavior: 'smooth' })
  }

  function restartScroll() {
    clearScroll()
    // 配置模式不自动滚动
    if (store.mode.value !== 'view' || scrollSec.value <= 0) return
    syncMetricsFromDom()
    scrollTimer = setInterval(() => tickScroll(), scrollSec.value * 1000)
  }

  function restartRefresh() {
    clearRefresh()
    // 配置模式不自动刷新
    if (store.mode.value !== 'view' || refreshSec.value <= 0) return
    const baseMs = refreshSec.value * 1000
    // 面板间相位抖动，避免同刻并发打满后端
    const firstDelay = Math.round(baseMs * (0.8 + Math.random() * 0.4))
    refreshKickoff = setTimeout(() => {
      refreshKickoff = null
      void options.onRefresh()
      refreshTimer = setInterval(() => {
        void options.onRefresh()
      }, baseMs)
    }, firstDelay)
  }

  watch(
    [scrollSec, () => store.mode.value],
    () => restartScroll(),
    { immediate: true },
  )
  watch(
    [refreshSec, () => store.mode.value],
    () => restartRefresh(),
    { immediate: true },
  )

  onBeforeUnmount(() => {
    clearScroll()
    clearRefresh()
  })

  return { scrollSec, refreshSec, onScrollbarScroll }
}
