<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NCard,
  NDivider,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NPopconfirm,
  NSelect,
  NSpace,
  NSwitch,
  NText,
  useMessage,
} from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import LabelCanvas from '../components/label/LabelCanvas.vue'
import {
  cloneLabelLayout,
  createLabelWidget,
  labelWidgetTypeLabels,
  loadBedCardLabelLayout,
  normalizeLabelLayout,
  persistBedCardLabelLayout,
} from '../composables/useLabelLayout'
import { useDirtyLeaveGuard, useDirtyTargetSwitch } from '../composables/useDirtyLeaveGuard'
import { listBedWards, type BedWard } from '../api/bed'
import {
  deleteUiLayout,
  fetchUiLayout,
  listUiLayouts,
  parseLabelLayoutJson,
  type UiLayoutDto,
} from '../api/bedCardLayout'
import { defaultBedCardLabelLayout, defaultBedCardPreviewRow } from '../data/defaultBedCardLabel'
import { LABEL_BIND_HINT, LABEL_WIDGET_TYPE_OPTIONS } from '../label/fields'
import { LABEL_PX_PER_MM, clampMm, pxToMm } from '../label/mm'
import type { LabelLayout, LabelRow, LabelWidget, LabelWidgetType } from '../types/labelLayout'

const TARGET_DEFAULT = '__DEFAULT__'
const message = useMessage()

const draft = ref<LabelLayout>(cloneLabelLayout(defaultBedCardLabelLayout))
const selectedId = ref<string | null>(draft.value.widgets[0]?.id ?? null)
/** 最近加载/保存快照，用于 dirty */
const savedJson = ref(JSON.stringify(draft.value))
const dirty = computed(() => JSON.stringify(draft.value) !== savedJson.value)
const previewRow = ref<LabelRow>({ ...defaultBedCardPreviewRow })
const mockJson = ref(JSON.stringify(defaultBedCardPreviewRow, null, 2))

const wards = ref<BedWard[]>([])
const configs = ref<UiLayoutDto[]>([])
const targetKey = ref(TARGET_DEFAULT)
const fromServer = ref(false)
const loadingLayout = ref(false)
const saving = ref(false)
const addOpen = ref(false)
const addWardCode = ref<string | null>(null)

const isDefaultTarget = computed(() => targetKey.value === TARGET_DEFAULT)
const currentWardCode = computed(() => (isDefaultTarget.value ? null : targetKey.value))
const selected = computed(() => draft.value.widgets.find((w) => w.id === selectedId.value) ?? null)

const configuredWardCodes = computed(() => {
  const set = new Set<string>()
  for (const c of configs.value) {
    if (c.scope === 'WARD' && c.wardCode) set.add(c.wardCode)
  }
  return set
})

const hasGlobalConfig = computed(() => configs.value.some((c) => c.scope === 'GLOBAL'))

const targetOptions = computed<SelectOption[]>(() => {
  const opts: SelectOption[] = [
    {
      label: hasGlobalConfig.value ? '默认布局（全院）' : '默认布局（全院 · 未配置）',
      value: TARGET_DEFAULT,
    },
  ]
  for (const w of wards.value) {
    if (!configuredWardCodes.value.has(w.code)) continue
    opts.push({ label: `${w.name}（${w.code}）`, value: w.code })
  }
  return opts
})

const addWardOptions = computed<SelectOption[]>(() =>
  wards.value
    .filter((w) => !configuredWardCodes.value.has(w.code))
    .map((w) => ({ label: `${w.name}（${w.code}）`, value: w.code })),
)

const sourceHint = computed(() => {
  if (isDefaultTarget.value) {
    if (fromServer.value) return '正在编辑全院默认床位卡；病区无专属时使用此布局'
    return '全院默认尚未保存，当前为系统内置；保存后作为全院默认'
  }
  const code = currentWardCode.value
  if (fromServer.value) return `正在编辑病区「${code}」专属床位卡`
  return `病区「${code}」尚无专属配置；底稿来自默认，保存后写入该病区`
})

const canDelete = computed(() => fromServer.value)

const drag = reactive({ id: null as string | null, startX: 0, startY: 0, ox: 0, oy: 0 })

function applyDraft(layout: LabelLayout, server: boolean) {
  draft.value = cloneLabelLayout(normalizeLabelLayout(layout, defaultBedCardLabelLayout))
  fromServer.value = server
  selectedId.value = draft.value.widgets[0]?.id ?? null
  savedJson.value = JSON.stringify(draft.value)
}

async function refreshConfigList() {
  configs.value = await listUiLayouts('LABEL_BED_CARD')
}

async function loadTarget(key: string) {
  loadingLayout.value = true
  try {
    if (key === TARGET_DEFAULT) {
      const r = await loadBedCardLabelLayout(null, { exact: true })
      applyDraft(r.layout, r.fromServer)
    } else {
      const r = await loadBedCardLabelLayout(key, { exact: true })
      if (r.fromServer) {
        applyDraft(r.layout, true)
      } else {
        const g = await loadBedCardLabelLayout(null, { exact: true })
        applyDraft(g.layout, false)
      }
    }
  } finally {
    loadingLayout.value = false
  }
}

useDirtyTargetSwitch({ targetKey, dirty, loadTarget })
useDirtyLeaveGuard(dirty)

onMounted(async () => {
  try {
    wards.value = await listBedWards()
  } catch {
    wards.value = []
  }
  try {
    await refreshConfigList()
  } catch {
    configs.value = []
  }
  await loadTarget(TARGET_DEFAULT)
})

function addWidget(type: LabelWidgetType) {
  const w = createLabelWidget(type)
  draft.value.widgets.push(w)
  selectedId.value = w.id
}

function removeSelected() {
  if (!selectedId.value) return
  const i = draft.value.widgets.findIndex((w) => w.id === selectedId.value)
  if (i < 0) return
  draft.value.widgets.splice(i, 1)
  selectedId.value = draft.value.widgets[0]?.id ?? null
}

function onPointerMove(e: PointerEvent) {
  if (!drag.id) return
  const w = draft.value.widgets.find((x) => x.id === drag.id)
  if (!w) return
  const dxMm = pxToMm(e.clientX - drag.startX)
  const dyMm = pxToMm(e.clientY - drag.startY)
  w.x = clampMm(drag.ox + dxMm, 0, draft.value.widthMm - 1)
  w.y = clampMm(drag.oy + dyMm, 0, draft.value.heightMm - 1)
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
    const next: LabelRow = {}
    for (const [k, v] of Object.entries(parsed)) {
      next[k] = v == null ? '' : String(v)
    }
    previewRow.value = next
    message.success('已应用预览样本')
  } catch {
    message.error('Mock JSON 解析失败')
  }
}

async function onSave() {
  saving.value = true
  try {
    if (isDefaultTarget.value) {
      await persistBedCardLabelLayout(cloneLabelLayout(draft.value), { scope: 'GLOBAL' })
      fromServer.value = true
      message.success('已保存全院默认床位卡')
    } else {
      const code = currentWardCode.value?.trim()
      if (!code) {
        message.warning('请先选择病区')
        return
      }
      await persistBedCardLabelLayout(cloneLabelLayout(draft.value), { scope: 'WARD', wardCode: code })
      fromServer.value = true
      message.success(`已保存病区 ${code} 床位卡`)
    }
    savedJson.value = JSON.stringify(draft.value)
    await refreshConfigList()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function onDelete() {
  if (!canDelete.value) return
  try {
    if (isDefaultTarget.value) {
      await deleteUiLayout({ layoutType: 'LABEL_BED_CARD', scope: 'GLOBAL' })
      message.success('已删除全院默认床位卡')
      await refreshConfigList()
      await loadTarget(TARGET_DEFAULT)
    } else {
      const code = currentWardCode.value?.trim()
      if (!code) return
      await deleteUiLayout({ layoutType: 'LABEL_BED_CARD', scope: 'WARD', wardCode: code })
      message.success(`已删除病区 ${code} 床位卡`)
      await refreshConfigList()
      targetKey.value = TARGET_DEFAULT
    }
  } catch (e) {
    message.error(e instanceof Error ? e.message : '删除失败')
  }
}

function openAddWard() {
  if (!addWardOptions.value.length) {
    message.warning('所有病区均已有专属布局')
    return
  }
  addWardCode.value = String(addWardOptions.value[0]!.value)
  addOpen.value = true
}

async function confirmAddWard() {
  const code = addWardCode.value?.trim()
  if (!code) {
    message.warning('请选择病区')
    return
  }
  addOpen.value = false
  if (!configs.value.some((c) => c.scope === 'WARD' && c.wardCode === code)) {
    configs.value = [
      ...configs.value,
      { scope: 'WARD', wardCode: code, name: `床位卡-${code}`, layoutJson: '' },
    ]
  }
  targetKey.value = code
  message.info('已切换到新病区，编辑后点「保存」保存')
}

async function onReset() {
  if (isDefaultTarget.value) {
    applyDraft(defaultBedCardLabelLayout, false)
    message.info('已恢复系统内置模板（尚未保存）')
    return
  }
  try {
    const global = await fetchUiLayout('LABEL_BED_CARD', null, { exact: true })
    const g = global?.layoutJson ? parseLabelLayoutJson(global.layoutJson) : null
    applyDraft(g ?? defaultBedCardLabelLayout, false)
    message.info(g ? '已用全院默认作底稿（尚未保存）' : '无全院默认，已恢复系统内置（尚未保存）')
  } catch {
    applyDraft(defaultBedCardLabelLayout, false)
    message.info('已恢复系统内置模板（尚未保存）')
  }
}

function patchSelected(patch: Partial<LabelWidget>) {
  const w = selected.value
  if (!w) return
  Object.assign(w, patch)
  if (patch.style) {
    w.style = { ...w.style, ...patch.style }
  }
}
</script>

<template>
  <div class="page page-fill layout-page">
    <NCard :bordered="false" title="床位卡标签布局" class="head-card">
      <template #header-extra>
        <NSpace>
          <NSelect v-model:value="targetKey" :options="targetOptions" style="width: 240px" />
          <NButton @click="openAddWard">加病区</NButton>
          <NButton @click="onReset">恢复底稿</NButton>
          <NPopconfirm v-if="canDelete" @positive-click="onDelete">
            <template #trigger>
              <NButton type="error" secondary>删除</NButton>
            </template>
            确认删除当前配置？
          </NPopconfirm>
          <NButton type="primary" :loading="saving" @click="onSave">保存</NButton>
        </NSpace>
      </template>
      <NText depth="3">{{ sourceHint }} · 画布单位 mm · 预览 {{ LABEL_PX_PER_MM }}px/mm · 默认方正 50×50</NText>
    </NCard>

    <div class="body">
      <NCard size="small" title="组件" class="side">
        <NSpace vertical>
          <NButton
            v-for="opt in LABEL_WIDGET_TYPE_OPTIONS"
            :key="opt.value"
            block
            @click="addWidget(opt.value as LabelWidgetType)"
          >
            添加 {{ opt.label }}
          </NButton>
          <NButton block type="error" secondary :disabled="!selectedId" @click="removeSelected">
            删除选中
          </NButton>
        </NSpace>
        <NDivider />
        <NText depth="3">纸张尺寸（mm）</NText>
        <NForm label-placement="left" label-width="56" size="small" class="size-form">
          <NFormItem label="宽">
            <NInputNumber
              :value="draft.widthMm"
              :min="10"
              :max="500"
              :show-button="false"
              @update:value="(v) => (draft.widthMm = Number(v) || 10)"
            />
          </NFormItem>
          <NFormItem label="高">
            <NInputNumber
              :value="draft.heightMm"
              :min="5"
              :max="200"
              :show-button="false"
              @update:value="(v) => (draft.heightMm = Number(v) || 5)"
            />
          </NFormItem>
          <NFormItem label="名称">
            <NInput v-model:value="draft.name" />
          </NFormItem>
        </NForm>
      </NCard>

      <div class="canvas-wrap" @pointerdown="onCanvasPointerDown">
        <div v-if="loadingLayout" class="loading">加载中…</div>
        <div class="canvas-scroller" @pointerdown="onWidgetPointerDown">
          <LabelCanvas
            :layout="draft"
            :row="previewRow"
            design
            :selected-id="selectedId"
            unit="px"
            @select="(id) => (selectedId = id)"
          />
        </div>
      </div>

      <NCard size="small" title="属性" class="side props">
        <template v-if="selected">
          <NForm label-placement="left" label-width="72" size="small">
            <NFormItem label="类型">
              <NText>{{ labelWidgetTypeLabels[selected.type] }}</NText>
            </NFormItem>
            <NFormItem label="X/Y">
              <NSpace>
                <NInputNumber
                  :value="selected.x"
                  :show-button="false"
                  style="width: 72px"
                  @update:value="(v) => patchSelected({ x: Number(v) || 0 })"
                />
                <NInputNumber
                  :value="selected.y"
                  :show-button="false"
                  style="width: 72px"
                  @update:value="(v) => patchSelected({ y: Number(v) || 0 })"
                />
              </NSpace>
            </NFormItem>
            <NFormItem label="宽/高">
              <NSpace>
                <NInputNumber
                  :value="selected.w"
                  :min="1"
                  :show-button="false"
                  style="width: 72px"
                  @update:value="(v) => patchSelected({ w: Number(v) || 1 })"
                />
                <NInputNumber
                  :value="selected.h"
                  :min="1"
                  :show-button="false"
                  style="width: 72px"
                  @update:value="(v) => patchSelected({ h: Number(v) || 1 })"
                />
              </NSpace>
            </NFormItem>
            <NFormItem v-if="selected.type === 'text'" label="文案">
              <NInput
                :value="selected.text"
                @update:value="(v) => patchSelected({ text: v })"
              />
            </NFormItem>
            <NFormItem v-else label="绑定">
              <NInput
                :value="selected.bind"
                placeholder="如 cureNo / bedNo / name"
                @update:value="(v) => patchSelected({ bind: v })"
              />
            </NFormItem>
            <NText v-if="selected.type !== 'text'" depth="3" style="display: block; margin: -4px 0 8px">
              {{ LABEL_BIND_HINT }}
            </NText>
            <NFormItem v-if="selected.type === 'qrcode' || selected.type === 'barcode'" label="明文">
              <NSwitch
                :value="selected.showText !== false"
                @update:value="(v) => patchSelected({ showText: v })"
              />
            </NFormItem>
            <NFormItem label="字号mm">
              <NInputNumber
                :value="selected.style?.fontSizeMm ?? 3.5"
                :min="1"
                :max="20"
                :show-button="false"
                @update:value="(v) => patchSelected({ style: { fontSizeMm: Number(v) || 3.5 } })"
              />
            </NFormItem>
          </NForm>
        </template>
        <NText v-else depth="3">选中画布组件以编辑属性</NText>
        <NDivider />
        <NText depth="3">预览样本 JSON</NText>
        <NInput
          v-model:value="mockJson"
          type="textarea"
          :rows="8"
          class="mock"
        />
        <NButton block style="margin-top: 8px" @click="applyMock">应用样本</NButton>
      </NCard>
    </div>

    <NModal v-model:show="addOpen" preset="dialog" title="新增病区床位卡" positive-text="确定" @positive-click="confirmAddWard">
      <NSelect v-model:value="addWardCode" :options="addWardOptions" />
    </NModal>
  </div>
</template>

<style scoped>
.layout-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}
.head-card {
  flex: 0 0 auto;
}
.body {
  flex: 1 1 auto;
  min-height: 0;
  display: grid;
  grid-template-columns: 200px 1fr 280px;
  gap: 12px;
}
.side {
  min-height: 0;
  overflow: auto;
}
.canvas-wrap {
  min-height: 0;
  overflow: auto;
  background: var(--color-page);
  border-radius: 8px;
  padding: 16px;
  position: relative;
}
.canvas-scroller {
  display: inline-block;
  min-width: 100%;
}
.loading {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.6);
  z-index: 2;
}
.size-form {
  margin-top: 8px;
}
.mock {
  margin-top: 8px;
  font-family: ui-monospace, monospace;
  font-size: 12px;
}
</style>
