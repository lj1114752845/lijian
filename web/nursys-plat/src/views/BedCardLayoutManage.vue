<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NDivider,
  NModal,
  NPopconfirm,
  NScrollbar,
  NSelect,
  NSpace,
  NText,
  useMessage,
} from 'naive-ui'
import BedCardCanvas from '../components/bedCard/BedCardCanvas.vue'
import BedCardHoverActionList from '../components/bedCard/BedCardHoverActionList.vue'
import BedCardInspector from '../components/bedCard/BedCardInspector.vue'
import { createWidget, widgetTypeLabels } from '../composables/useBedCardLayout'
import { useBedCardLayoutPersist } from '../composables/useBedCardLayoutPersist'
import { bedActions } from '../data/bedActions'
import { defaultPreviewRow } from '../data/defaultBedCardLayout'
import { applyRulePatch } from '../bedCard/styleRules'
import { carePreviewLabel } from '../bedCard/previewOptions'
import type {
  BedCardRow,
  BedCardWidget,
  BedCardWidgetStyle,
  BedCardWidgetType,
} from '../types/bedCardLayout'

const message = useMessage()
const {
  draft,
  uiNotice,
  selectedId,
  targetKey,
  loadingLayout,
  saving,
  addOpen,
  addWardCode,
  isDefaultTarget,
  currentWardCode,
  targetOptions,
  addWardOptions,
  sourceHint,
  canDelete,
  onSave,
  onDelete,
  onReset,
  openAddWard,
  confirmAddWard,
} = useBedCardLayoutPersist()

watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)

const previewRow = ref<BedCardRow>({ ...defaultPreviewRow })
const mockJson = ref(JSON.stringify(defaultPreviewRow, null, 2))

const selected = computed(() => draft.value.widgets.find((w) => w.id === selectedId.value) ?? null)

const typeOptions = (Object.keys(widgetTypeLabels) as BedCardWidgetType[]).map((k) => ({
  label: widgetTypeLabels[k],
  value: k,
}))

const drag = reactive<{
  id: string | null
  ox: number
  oy: number
  startX: number
  startY: number
}>({ id: null, ox: 0, oy: 0, startX: 0, startY: 0 })

function selectWidget(id: string) {
  selectedId.value = id
}

function patchSelected(patch: Partial<BedCardWidget>) {
  const w = selected.value
  if (!w) return
  Object.assign(w, patch)
}

function patchSelectedStyle(patch: Record<string, unknown>) {
  const w = selected.value
  if (!w) return
  w.style = { ...(w.style ?? {}), ...patch }
}

function patchBindKey(key: string, value: string) {
  const w = selected.value
  if (!w) return
  w.binds = { ...(w.binds ?? {}), [key]: value }
}

function patchRuleSet(field: string, eq: string, patch: Partial<BedCardWidgetStyle>) {
  const w = selected.value
  if (!w) return
  w.style = applyRulePatch(w.style, field, eq, patch)
}

function onPreviewGender(v: string | null) {
  if (!v) return
  previewRow.value = { ...previewRow.value, gender: v }
  syncMockFromPreview()
}

function onPreviewCare(v: string | null) {
  if (!v) return
  previewRow.value = {
    ...previewRow.value,
    careLevelCode: v,
    careLevel: carePreviewLabel[v] ?? v,
  }
  syncMockFromPreview()
}

function syncMockFromPreview() {
  mockJson.value = JSON.stringify(previewRow.value, null, 2)
}

function addWidget(type: BedCardWidgetType) {
  const w = createWidget(type, {
    x: 16 + (draft.value.widgets.length % 5) * 8,
    y: 16 + (draft.value.widgets.length % 5) * 8,
  })
  draft.value.widgets.push(w)
  selectedId.value = w.id
  message.success(`已添加「${widgetTypeLabels[type]}」`)
}

function removeSelected() {
  if (!selectedId.value) return
  const i = draft.value.widgets.findIndex((w) => w.id === selectedId.value)
  if (i < 0) return
  draft.value.widgets.splice(i, 1)
  selectedId.value = null
}

function onPointerMove(e: PointerEvent) {
  if (!drag.id) return
  const w = draft.value.widgets.find((x) => x.id === drag.id)
  if (!w) return
  const dx = Math.round(e.clientX - drag.startX)
  const dy = Math.round(e.clientY - drag.startY)
  w.x = Math.max(0, Math.min(draft.value.width - 8, drag.ox + dx))
  w.y = Math.max(0, Math.min(draft.value.height - 8, drag.oy + dy))
}

function onPointerUp() {
  if (!drag.id) return
  drag.id = null
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
}

onBeforeUnmount(() => {
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  drag.id = null
})

function onWidgetPointerDown(e: PointerEvent) {
  const el = (e.target as HTMLElement).closest('[data-widget-id]') as HTMLElement | null
  if (!el) return
  const id = el.dataset.widgetId
  if (!id) return
  selectedId.value = id
  const w = draft.value.widgets.find((x) => x.id === id)
  if (!w) return
  drag.id = w.id
  drag.startX = e.clientX
  drag.startY = e.clientY
  drag.ox = w.x
  drag.oy = w.y
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', onPointerUp)
}

function onCanvasPointerDown(e: PointerEvent) {
  if (!(e.target as HTMLElement).closest?.('[data-widget-id]')) {
    selectedId.value = null
  }
}

function applyMock() {
  try {
    const parsed = JSON.parse(mockJson.value) as Record<string, unknown>
    const next: BedCardRow = {}
    for (const [k, v] of Object.entries(parsed)) {
      next[k] = v == null ? '' : String(v)
    }
    previewRow.value = next
    message.success('已应用预览样本')
  } catch {
    message.error('Mock JSON 解析失败')
  }
}

/** 已启用的悬浮菜单（按 draft 顺序）；未启用的能力池项跟在后面供勾选 */
const hoverActionRows = computed(() => {
  const enabled = new Set(draft.value.hoverActions ?? [])
  const ordered = (draft.value.hoverActions ?? [])
    .map((key) => bedActions.find((a) => a.key === key))
    .filter((a): a is (typeof bedActions)[number] => Boolean(a))
    .map((a) => ({ ...a, enabled: true }))
  const rest = bedActions
    .filter((a) => !enabled.has(a.key))
    .map((a) => ({ ...a, enabled: false }))
  return [...ordered, ...rest]
})

const hoverActionsList = computed(() => draft.value.hoverActions ?? [])

function toggleHoverAction(key: string, checked: boolean) {
  const list = [...(draft.value.hoverActions ?? [])]
  const i = list.indexOf(key)
  if (checked && i < 0) list.push(key)
  if (!checked && i >= 0) list.splice(i, 1)
  draft.value.hoverActions = list
}

function moveHoverAction(key: string, dir: -1 | 1) {
  const list = [...(draft.value.hoverActions ?? [])]
  const i = list.indexOf(key)
  if (i < 0) return
  const j = i + dir
  if (j < 0 || j >= list.length) return
  ;[list[i], list[j]] = [list[j]!, list[i]!]
  draft.value.hoverActions = list
}
</script>

<template>
  <div class="page page-fill layout-page">
    <NCard :bordered="false" title="床位卡布局" class="head-card">
      <template #header-extra>
        <NSpace align="center" wrap>
          <NSelect
            v-model:value="targetKey"
            :options="targetOptions"
            :loading="loadingLayout"
            placeholder="选择配置"
            filterable
            style="width: 280px"
          />
          <NButton @click="openAddWard">新增病区配置</NButton>
          <NPopconfirm :disabled="!canDelete" @positive-click="onDelete">
            <template #trigger>
              <NButton :disabled="!canDelete" type="error" secondary>删除当前配置</NButton>
            </template>
            {{
              isDefaultTarget
                ? '确认删除全院默认布局？病区无专属配置时将回退系统内置。'
                : `确认删除病区「${currentWardCode}」专属布局？`
            }}
          </NPopconfirm>
          <NText depth="3" class="source-hint">{{ sourceHint }}</NText>
          <NButton @click="onReset">
            {{ isDefaultTarget ? '恢复内置' : '用默认底稿' }}
          </NButton>
          <NButton type="primary" :loading="saving" @click="onSave">
            {{ isDefaultTarget ? '保存默认布局' : '保存病区布局' }}
          </NButton>
        </NSpace>
      </template>
    </NCard>

    <div class="workspace">
      <aside class="palette">
        <div class="aside-title">添加组件</div>
        <NScrollbar class="pane-scroll">
          <NSpace vertical :size="8">
            <NButton
              v-for="opt in typeOptions"
              :key="opt.value"
              block
              secondary
              @click="addWidget(opt.value)"
            >
              {{ opt.label }}
            </NButton>
          </NSpace>
        </NScrollbar>
      </aside>

      <section class="canvas-pane">
        <div class="pane-title">预览 / 编辑</div>
        <NScrollbar class="canvas-scroll" x-scrollable>
          <div
            class="canvas-stage"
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
            <NText depth="3" class="canvas-hint">
              点空白改卡片 · 点组件改属性 · 拖拽调位置
            </NText>
          </div>
        </NScrollbar>
        <NDivider />
        <BedCardHoverActionList
          :rows="hoverActionRows"
          :hover-actions="hoverActionsList"
          @toggle="toggleHoverAction"
          @move="moveHoverAction"
        />
      </section>

      <BedCardInspector
        :draft="draft"
        :selected="selected"
        :preview-row="previewRow"
        v-model:mock-json="mockJson"
        :patch-selected="patchSelected"
        :patch-selected-style="patchSelectedStyle"
        :patch-bind-key="patchBindKey"
        :patch-rule-set="patchRuleSet"
        @remove="removeSelected"
        @preview-gender="onPreviewGender"
        @preview-care="onPreviewCare"
        @apply-mock="applyMock"
      />
    </div>

    <NModal
      v-model:show="addOpen"
      preset="dialog"
      title="新增病区布局"
      positive-text="确定"
      negative-text="取消"
      @positive-click="confirmAddWard"
    >
      <NText depth="3">
        为尚未配置的病区新建专属布局。将以全院默认（或系统内置）为底稿，保存后才写入该病区。
      </NText>
      <NSelect
        v-model:value="addWardCode"
        :options="addWardOptions"
        filterable
        placeholder="选择病区"
        style="width: 100%; margin-top: 12px"
      />
    </NModal>
  </div>
</template>

<style scoped>
.layout-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}

.head-card {
  flex-shrink: 0;
}

.source-hint {
  max-width: 360px;
  font-size: 13px;
}

.workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 160px minmax(0, 1fr) 300px;
  gap: 12px;
  overflow: hidden;
}

.palette,
.canvas-pane {
  background: var(--color-surface);
  border-radius: 12px;
  padding: 12px;
  box-shadow: 0 8px 20px var(--card-shadow);
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.aside-title,
.pane-title {
  font-weight: 700;
  margin-bottom: 10px;
  flex-shrink: 0;
}

.pane-scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
}

.canvas-scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
}

.canvas-stage {
  display: inline-flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 16px;
  background: var(--color-page);
  border-radius: 8px;
  touch-action: none;
  min-width: 100%;
  box-sizing: border-box;
}

.canvas-hint {
  font-size: 12px;
  margin-top: 8px;
  display: block;
}

@media (max-width: 960px) {
  .workspace {
    grid-template-columns: 1fr;
  }

  .palette {
    max-height: 160px;
  }
}
</style>
