<script setup lang="ts">
import { NEmpty, NScrollbar, NSpin, useMessage } from 'naive-ui'
import { computed, onUnmounted, ref, watch } from 'vue'
import { ApiError } from '../../api/http'
import { resolveDataArgs } from '@lijian/data-panel'
import { callDashProcedure } from '../../api/dashProc'
import { useDashVars } from '../../composables/useDashVars'
import { usePanelAutoCycle, type DashScrollbarInst } from '../../composables/usePanelAutoCycle'
import { useRiskTagColors } from '../../composables/useRiskTagColors'
import BedCardCanvas from './layout/BedCardCanvas.vue'
import type { BedCardRow } from './layout/types'
import { mapProcRowToBedCard } from './procRow'
import type { BedCardPanelConfig } from './types'

const props = defineProps<{
  config: BedCardPanelConfig
}>()

useRiskTagColors()
const { map: dashVars } = useDashVars()
const message = useMessage()

const rootRef = ref<HTMLElement | null>(null)
const scrollbarRef = ref<DashScrollbarInst | null>(null)
const loading = ref(false)
const errorText = ref('')
const rows = ref<{ id: string; row: BedCardRow }[]>([])

const layout = computed(() => props.config.cardLayout)
const scale = computed(() => Math.max(0.5, Math.min(1.5, props.config.cardScale || 1)))

const gridStyle = computed(() => {
  const cardW = Math.ceil(layout.value.width * scale.value)
  if (props.config.columns > 0) {
    return {
      gridTemplateColumns: `repeat(${props.config.columns}, minmax(0, 1fr))`,
    }
  }
  return {
    gridTemplateColumns: `repeat(auto-fill, minmax(${cardW}px, 1fr))`,
  }
})

let loadSeq = 0

async function reload() {
  const seq = ++loadSeq
  const procedure = props.config.dataSource?.trim()
  if (!procedure) {
    rows.value = []
    errorText.value = '请配置数据来源（存储过程）'
    return
  }
  const ward = dashVars.value.WardCode?.trim()
  if (!ward) {
    rows.value = []
    errorText.value = '请先选择病区'
    return
  }

  loading.value = true
  errorText.value = ''
  try {
    const raw = await callDashProcedure({
      procedure,
      args: resolveDataArgs(props.config.dataArgs, dashVars.value),
    })
    // 病区切换/自动刷新竞态：过期响应丢弃，避免 B 病区标题显示 A 病区数据
    if (seq !== loadSeq) return
    let mapped = raw.map((r, i) => ({
      id: r.visit_id || r.cure_no || `r-${i}`,
      row: mapProcRowToBedCard(r),
    }))
    if (props.config.occupiedOnly) {
      mapped = mapped.filter((x) => x.row.name || x.row.cureNo)
    }
    rows.value = mapped
  } catch (e) {
    if (seq !== loadSeq) return
    rows.value = []
    errorText.value = e instanceof ApiError ? e.message : e instanceof Error ? e.message : '加载失败'
    message.error(errorText.value)
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

let reloadDebounce: ReturnType<typeof setTimeout> | null = null
let firstLoad = true

watch(
  () => [
    props.config.dataSource,
    props.config.dataArgs,
    props.config.occupiedOnly,
    dashVars.value.WardCode,
  ],
  () => {
    // 首屏立即加载，避免进页面白等防抖；后续编辑配置逐键变更才防抖
    if (firstLoad) {
      firstLoad = false
      void reload()
      return
    }
    if (reloadDebounce != null) clearTimeout(reloadDebounce)
    reloadDebounce = setTimeout(() => {
      reloadDebounce = null
      void reload()
    }, 400)
  },
  { immediate: true },
)

onUnmounted(() => {
  if (reloadDebounce != null) clearTimeout(reloadDebounce)
})

const { onScrollbarScroll } = usePanelAutoCycle({
  panelScrollSec: computed(() => props.config.autoScrollIntervalSec),
  panelRefreshSec: computed(() => props.config.autoRefreshIntervalSec),
  scrollbarRef,
  rootRef,
  onRefresh: reload,
})
</script>

<template>
  <div ref="rootRef" class="bed-board">
    <NSpin :show="loading" class="bed-board__spin">
      <NScrollbar
        ref="scrollbarRef"
        class="bed-board__scroll"
        x-scrollable
        :on-scroll="onScrollbarScroll"
      >
        <div class="bed-board__inner">
          <NEmpty
            v-if="!loading && (errorText || !rows.length)"
            class="bed-board__empty"
            :description="errorText || '暂无床位数据'"
          />
          <div v-else class="bed-board__grid" :style="gridStyle">
            <div v-for="item in rows" :key="item.id" class="bed-board__cell">
              <BedCardCanvas :layout="layout" :row="item.row" :scale="scale" />
            </div>
          </div>
        </div>
      </NScrollbar>
    </NSpin>
  </div>
</template>

<style scoped>
.bed-board {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.bed-board__spin {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.bed-board__spin :deep(.n-spin-content) {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.bed-board__scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
}

.bed-board__inner {
  padding: 8px;
  box-sizing: border-box;
  min-width: 100%;
}

.bed-board__empty {
  padding: 32px 12px;
}

.bed-board__grid {
  display: grid;
  gap: 8px;
  align-items: start;
  justify-items: center;
}

.bed-board__cell {
  min-width: 0;
  display: flex;
  justify-content: center;
}
</style>
