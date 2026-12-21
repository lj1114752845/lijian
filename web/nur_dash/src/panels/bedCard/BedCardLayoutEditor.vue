<script setup lang="ts">
import { NButton, NDropdown, NModal, NScrollbar, NSpace, NText } from 'naive-ui'
import BedCardCanvas from './layout/BedCardCanvas.vue'
import BedCardCardPropsForm from './layout/BedCardCardPropsForm.vue'
import BedCardWidgetPropsForm from './layout/BedCardWidgetPropsForm.vue'
import { useBedCardEditor } from './layout/useBedCardEditor'
import type { BedCardLayout } from './layout/types'

const show = defineModel<boolean>('show', { default: false })
const layoutModel = defineModel<BedCardLayout>('layout', { required: true })

const {
  draft,
  selectedId,
  previewRow,
  selected,
  showGenderColors,
  showCareColors,
  showBaseColor,
  addOptions,
  selectWidget,
  patchSelected,
  patchSelectedStyle,
  ruleSet,
  patchRuleSet,
  cardBgStops,
  setCardBgStop,
  onPreviewGender,
  onPreviewCare,
  addWidget,
  removeSelected,
  onWidgetPointerDown,
  onCanvasPointerDown,
  onPointerUp,
  onReset,
  onSave,
  onCancel,
} = useBedCardEditor(show, layoutModel)
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="床位卡布局"
    style="width: min(960px, 96vw)"
    :mask-closable="false"
    @after-leave="onPointerUp"
  >
    <NScrollbar style="max-height: min(85vh, 760px)">
    <div class="editor">
      <div class="editor__canvas">
        <NScrollbar class="editor__canvas-scroll" x-scrollable>
          <div
            class="editor__canvas-inner"
            @pointerdown="onCanvasPointerDown"
            @pointerdown.capture="onWidgetPointerDown"
          >
            <BedCardCanvas
              :layout="draft"
              :row="previewRow"
              design
              :selected-id="selectedId"
              @select="selectWidget"
            />
            <NText depth="3" style="font-size: 12px; margin-top: 8px; display: block">
              点空白改卡片 · 点组件改属性 · 拖拽调位置
            </NText>
          </div>
        </NScrollbar>
      </div>

      <aside class="editor__side">
        <div class="editor__side-tools">
          <NDropdown trigger="click" :options="addOptions" @select="addWidget">
            <NButton size="small" type="primary">添加组件</NButton>
          </NDropdown>
          <NButton size="small" :disabled="!selected" @click="removeSelected">删除选中</NButton>
          <NButton size="small" @click="onReset">恢复默认</NButton>
        </div>

        <NScrollbar class="editor__side-scroll">
          <div class="editor__side-inner">
            <BedCardCardPropsForm
              v-if="!selected"
              :layout="draft"
              :preview-row="previewRow"
              :card-bg-stops="cardBgStops"
              :set-card-bg-stop="setCardBgStop"
              :on-preview-gender="onPreviewGender"
            />
            <BedCardWidgetPropsForm
              v-else
              :selected="selected"
              :preview-row="previewRow"
              :show-base-color="showBaseColor"
              :show-gender-colors="showGenderColors"
              :show-care-colors="showCareColors"
              :patch-selected="patchSelected"
              :patch-selected-style="patchSelectedStyle"
              :rule-set="ruleSet"
              :patch-rule-set="patchRuleSet"
              :on-preview-gender="onPreviewGender"
              :on-preview-care="onPreviewCare"
            />
          </div>
        </NScrollbar>
      </aside>
    </div>
    </NScrollbar>

    <template #footer>
      <NSpace justify="end">
        <NButton @click="onCancel">取消</NButton>
        <NButton type="primary" @click="onSave">保存到面板配置</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.editor {
  display: grid;
  grid-template-columns: 1fr 300px;
  gap: 16px;
  height: min(70vh, 560px);
  min-height: 360px;
}

.editor__canvas {
  min-height: 0;
  background: var(--panel-body-bg);
  border-radius: 8px;
  overflow: hidden;
}

.editor__canvas-scroll {
  height: 100%;
}

.editor__canvas-inner {
  padding: 12px;
  display: inline-flex;
  flex-direction: column;
  align-items: flex-start;
  min-width: 100%;
  box-sizing: border-box;
}

.editor__side {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  overflow: hidden;
}

.editor__side-tools {
  flex: 0 0 auto;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.editor__side-scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
}

.editor__side-inner {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-right: 4px;
}

@media (max-width: 800px) {
  .editor {
    grid-template-columns: 1fr;
    height: auto;
    max-height: 80vh;
  }

  .editor__side-scroll {
    max-height: 40vh;
  }
}
</style>
