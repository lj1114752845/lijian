<script setup lang="ts">
/**
 * Demo：布局编辑用 TempChartLayoutEditor（内建树↔图选中）；预览态仅画布。
 */
import { computed, ref } from 'vue'
import {
  NButton,
  NButtonGroup,
  NConfigProvider,
  NText,
  zhCN,
  dateZhCN,
} from 'naive-ui'
import {
  TempChartView,
  TempChartLayoutEditor,
  createDefaultLayoutStructure,
  type LayoutStructureNode,
} from '@lijian/temp-chart-gui'
import { FULL_FEATURE_TEMP_CHART } from './sampleData'

type ViewMode = 'layout' | 'preview'

const structure = ref<LayoutStructureNode>(createDefaultLayoutStructure())
const mode = ref<ViewMode>('layout')
const zoom = ref(1)
const zoomPresets = [0.75, 1, 1.25, 1.5]

const isLayout = computed(() => mode.value === 'layout')

function setMode(m: ViewMode) {
  mode.value = m
}

function setZoom(z: number) {
  zoom.value = z
}
</script>

<template>
  <NConfigProvider :locale="zhCN" :date-locale="dateZhCN">
    <div class="page">
      <header class="bar">
        <strong>temp-chart</strong>
        <NButtonGroup size="small">
          <NButton
            :type="isLayout ? 'primary' : 'default'"
            @click="setMode('layout')"
          >
            布局模式
          </NButton>
          <NButton
            :type="!isLayout ? 'primary' : 'default'"
            @click="setMode('preview')"
          >
            预览模式
          </NButton>
        </NButtonGroup>
        <NText depth="3" class="bar__hint">
          {{
            isLayout
              ? '侧栏选中自动高亮预览积木'
              : '预览态：无选中高亮'
          }}
        </NText>
        <div class="bar__zoom">
          <NText depth="3">缩放</NText>
          <NButtonGroup size="tiny">
            <NButton
              v-for="z in zoomPresets"
              :key="z"
              :type="zoom === z ? 'primary' : 'default'"
              @click="setZoom(z)"
            >
              {{ Math.round(z * 100) }}%
            </NButton>
          </NButtonGroup>
        </div>
      </header>
      <div class="body">
        <TempChartLayoutEditor
          v-if="isLayout"
          v-model="structure"
          :data="FULL_FEATURE_TEMP_CHART"
          :zoom="zoom"
        />
        <main v-else class="chart">
          <TempChartView
            :data="FULL_FEATURE_TEMP_CHART"
            :structure="structure"
            :selected-key="null"
            :zoom="zoom"
          />
        </main>
      </div>
    </div>
  </NConfigProvider>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  min-height: 0;
  background: #f3f4f6;
}
.bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  padding: 10px 14px;
  background: #fff;
  border-bottom: 1px solid #e5e7eb;
  flex-shrink: 0;
}
.bar__hint {
  font-size: 13px;
}
.bar__zoom {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}
.body {
  flex: 1 1 0;
  min-height: 0;
  min-width: 0;
  padding: 12px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.chart {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding: 8px;
  background: #fff;
  border-radius: 12px;
}
</style>
