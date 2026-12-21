import { computed, inject, type ComputedRef, type InjectionKey } from 'vue'
import { useWindowSize } from '@vueuse/core'
import type { Density } from '../types/viewport'

export type { Density }

export interface ViewportState {
  density: ComputedRef<Density>
  gridCols: ComputedRef<number>
  gridGap: ComputedRef<number>
  siderWidth: ComputedRef<number>
  siderCollapsedWidth: ComputedRef<number>
  controlSize: ComputedRef<'small' | 'medium'>
  avatarSize: ComputedRef<number>
  iconSize: ComputedRef<number>
  tableSize: ComputedRef<'small' | 'medium'>
}

export const viewportKey: InjectionKey<ViewportState> = Symbol('viewport')

export function injectViewport() {
  const viewport = inject(viewportKey)
  if (!viewport) {
    throw new Error('缺少视口配置')
  }
  return viewport
}

export function useViewport(): ViewportState {
  const { width, height } = useWindowSize()

  const density = computed<Density>(() => {
    if (width.value >= 2480 && height.value >= 1320) return 'qhd'
    if (width.value <= 1440 || height.value <= 820) return 'hd'
    return 'fhd'
  })

  const gridCols = computed(() => {
    if (width.value >= 2480) return 6
    if (width.value <= 1440) return 4
    return 5
  })

  const gridGap = computed(() => {
    if (density.value === 'qhd') return 28
    if (density.value === 'hd') return 20
    return 24
  })

  const siderWidth = computed(() => {
    if (density.value === 'qhd') return 228
    if (density.value === 'hd') return 176
    return 200
  })

  const siderCollapsedWidth = computed(() => {
    if (density.value === 'qhd') return 80
    if (density.value === 'hd') return 64
    return 72
  })

  const controlSize = computed(() => (density.value === 'hd' ? 'small' : 'medium'))
  const tableSize = computed(() => (density.value === 'hd' ? 'small' : 'medium'))
  const avatarSize = computed(() => {
    if (density.value === 'qhd') return 44
    if (density.value === 'hd') return 32
    return 40
  })
  const iconSize = computed(() => {
    if (density.value === 'qhd') return 22
    if (density.value === 'hd') return 16
    return 20
  })

  return {
    density,
    gridCols,
    gridGap,
    siderWidth,
    siderCollapsedWidth,
    controlSize,
    avatarSize,
    iconSize,
    tableSize,
  }
}
