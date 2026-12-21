<script setup lang="ts">
/**
 * 体温单布局编辑器：左侧预览 + 右侧结构树，内建选中联动高亮。
 * 宿主只需 v-model 结构树与预览 data，不必自己接线 selectedKey。
 */
import { ref, watch } from 'vue'
import { NScrollbar } from 'naive-ui'
import {
  findStructureNode,
  preferDefaultSelectionKey,
  type ITemperatureChartData,
  type LayoutStructureNode,
} from '@lijian/temp-chart-core'
import TempChartView from './TempChartView.vue'
import LayoutStructurePanel from './LayoutStructurePanel.vue'

const props = withDefaults(
  defineProps<{
    modelValue: LayoutStructureNode
    data: ITemperatureChartData
    zoom?: number
    /** 预览区标题，默认「预览」 */
    previewTitle?: string
    /** 右侧编辑栏宽度 CSS，默认 clamp(460px, 34vw, 640px) */
    editorWidth?: string
  }>(),
  {
    zoom: 1,
    previewTitle: '预览',
    editorWidth: 'clamp(460px, 34vw, 640px)',
  },
)

const emit = defineEmits<{
  'update:modelValue': [LayoutStructureNode]
  change: []
  select: [key: string]
}>()

const selectedKey = ref(preferDefaultSelectionKey(props.modelValue))

function syncSelection(root: LayoutStructureNode) {
  if (findStructureNode(root, selectedKey.value)) return
  selectedKey.value = preferDefaultSelectionKey(root)
  emit('select', selectedKey.value)
}

function onSelect(key: string) {
  selectedKey.value = key
  emit('select', key)
}

function onStructureUpdate(next: LayoutStructureNode) {
  emit('update:modelValue', next)
  emit('change')
  syncSelection(next)
}

watch(
  () => props.modelValue,
  (root) => {
    syncSelection(root)
  },
)
</script>

<template>
  <div
    class="tc-layout-editor"
    :style="{ '--tc-layout-editor-width': editorWidth }"
  >
    <section class="tc-layout-editor__preview">
      <div class="tc-layout-editor__title">{{ previewTitle }}</div>
      <div class="tc-layout-editor__stage">
        <NScrollbar class="tc-layout-editor__scroll" x-scrollable>
          <div class="tc-layout-editor__chart-wrap">
            <TempChartView
              :data="data"
              :structure="modelValue"
              :selected-key="selectedKey"
              :zoom="zoom"
            />
          </div>
        </NScrollbar>
      </div>
    </section>
    <aside class="tc-layout-editor__editor">
      <LayoutStructurePanel
        :model-value="modelValue"
        @update:model-value="onStructureUpdate"
        @select="onSelect"
      />
    </aside>
  </div>
</template>

<style scoped>
.tc-layout-editor {
  flex: 1 1 0;
  min-width: 0;
  min-height: 0;
  width: 100%;
  display: flex;
  flex-direction: row;
  align-items: stretch;
  gap: 12px;
  overflow: hidden;
}
.tc-layout-editor__preview {
  flex: 1 1 0;
  min-width: 0;
  min-height: 0;
  background: var(--color-surface, #fff);
  border-radius: 12px;
  padding: 12px;
  box-shadow: 0 8px 20px var(--card-shadow, rgb(0 0 0 / 8%));
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.tc-layout-editor__editor {
  flex: 0 0 var(--tc-layout-editor-width);
  width: var(--tc-layout-editor-width);
  min-width: 0;
  min-height: 0;
  background: var(--color-surface, #fff);
  border-radius: 12px;
  padding: 0;
  box-shadow: 0 8px 20px var(--card-shadow, rgb(0 0 0 / 8%));
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.tc-layout-editor__editor :deep(.tc-struct) {
  flex: 1;
  min-height: 0;
  height: 100%;
}
.tc-layout-editor__title {
  font-weight: 700;
  margin-bottom: 10px;
  flex-shrink: 0;
}
.tc-layout-editor__stage {
  flex: 1 1 0;
  height: 0;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  background: var(--color-page, #f5f5f5);
  border: 1px solid var(--color-border, #e5e7eb);
  border-radius: 8px;
}
.tc-layout-editor__scroll {
  flex: 1 1 0;
  height: 0;
  min-width: 0;
  min-height: 0;
}
.tc-layout-editor__chart-wrap {
  display: flex;
  justify-content: center;
  align-items: flex-start;
  box-sizing: border-box;
  min-width: 100%;
  width: max-content;
  padding: 8px;
}
</style>
