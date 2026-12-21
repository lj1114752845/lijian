import { computed, inject, onMounted, onUnmounted, ref, type ComputedRef, type InjectionKey } from 'vue'
import type { Density } from '../types/viewport'

export type { Density }

export interface ViewportState {
  density: ComputedRef<Density>
  siderWidth: ComputedRef<number>
  siderCollapsedWidth: ComputedRef<number>
  iconSize: ComputedRef<number>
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
  const width = ref(typeof window !== 'undefined' ? window.innerWidth : 1920)
  const height = ref(typeof window !== 'undefined' ? window.innerHeight : 1080)

  function onResize() {
    width.value = window.innerWidth
    height.value = window.innerHeight
  }

  onMounted(() => {
    window.addEventListener('resize', onResize)
    onResize()
  })
  onUnmounted(() => window.removeEventListener('resize', onResize))

  const density = computed<Density>(() => {
    if (width.value >= 2480 && height.value >= 1320) return 'qhd'
    if (width.value <= 1440 || height.value <= 820) return 'hd'
    return 'fhd'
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

  const iconSize = computed(() => {
    if (density.value === 'qhd') return 22
    if (density.value === 'hd') return 16
    return 20
  })

  return { density, siderWidth, siderCollapsedWidth, iconSize }
}
