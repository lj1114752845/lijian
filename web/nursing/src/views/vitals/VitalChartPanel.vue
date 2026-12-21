<script setup lang="ts">
/**
 * 体温单展示：左侧画布（只读渲染 + 可横滚）。
 * 数据由 VitalsView 通过上下文提供（已落库周数据 + 当前草稿的合并结果）。
 */
import { NScrollbar } from 'naive-ui'
import { TempChartView } from '@lijian/temp-chart-gui'
import '@lijian/temp-chart-gui/style.css'
import { useVitalsContext } from './context'

const { chartData, layout, revision } = useVitalsContext()
</script>

<template>
  <main class="vitals-chart">
    <NScrollbar class="chart-scroll" x-scrollable>
      <div class="chart-wrap">
        <TempChartView
          :key="revision"
          :data="chartData"
          :structure="layout"
          :zoom="1"
        />
      </div>
    </NScrollbar>
  </main>
</template>

<style scoped>
.vitals-chart {
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  border-radius: 8px;
  background: var(--color-page);
  display: flex;
  flex-direction: column;
}
.chart-scroll {
  flex: 1 1 0;
  height: 0;
  min-width: 0;
  min-height: 0;
}
.chart-wrap {
  display: flex;
  justify-content: center;
  align-items: flex-start;
  box-sizing: border-box;
  min-width: 100%;
  width: max-content;
  padding: 8px;
}
.chart-wrap :deep(.tc-view) {
  max-width: none;
}
</style>
