<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NCheckbox,
  NInput,
  NInputNumber,
  NScrollbar,
  NSpace,
  NText,
  useDialog,
  useMessage,
} from 'naive-ui'
import {
  applyDateRangeParams,
  defaultRangeValue,
  defaultToolbarParams,
  resolveDataArgs,
  type DataPanelToolbarControl,
} from '@lijian/data-panel'
import { callDashProcedure } from '../api/dashProc'
import { ApiError } from '../api/http'
import { useDashStore } from '../composables/useDashStore'
import { useDashVars } from '../composables/useDashVars'
import { getPanelDef, panelTypeLabel } from '../panels/definition'
import type { BasePanelConfig } from '../panels/baseConfig'

const store = useDashStore()
const dialog = useDialog()
const message = useMessage()
const { map: dashVars } = useDashVars()
const panel = computed(() => store.selectedPanel())
const def = computed(() => (panel.value ? getPanelDef(panel.value.type) : undefined))

const typeLabel = computed(() => (panel.value ? panelTypeLabel(panel.value.type) : ''))

const rootRef = ref<HTMLElement | null>(null)
const pos = ref({ x: 12, y: 12 })
const dragging = ref(false)

const procTesting = ref(false)
const procTestArgs = ref('')
const procTestResult = ref('')
const PROC_TEST_MAX_ROWS = 200

let dragCleanup: (() => void) | null = null

function placeDefault() {
  const el = rootRef.value
  if (!el) return
  const parent = (el.offsetParent as HTMLElement | null) ?? document.documentElement
  const pw = parent.clientWidth
  const ph = parent.clientHeight
  const w = el.offsetWidth
  const h = el.offsetHeight
  pos.value = {
    x: Math.max(8, pw - w - 12),
    y: Math.max(8, Math.min(12, ph - h - 8)),
  }
}

watch(
  () => panel.value?.id,
  async (id, prev) => {
    procTestArgs.value = ''
    procTestResult.value = ''
    if (!id) return
    await nextTick()
    if (!prev) placeDefault()
  },
)

function clampPos(x: number, y: number) {
  const el = rootRef.value
  if (!el) return { x, y }
  const parent = (el.offsetParent as HTMLElement | null) ?? document.documentElement
  const maxX = Math.max(0, parent.clientWidth - el.offsetWidth)
  const maxY = Math.max(0, parent.clientHeight - el.offsetHeight)
  return {
    x: Math.max(0, Math.min(maxX, x)),
    y: Math.max(0, Math.min(maxY, y)),
  }
}

function onDragStart(e: PointerEvent) {
  if (e.button !== 0) return
  const t = e.target as HTMLElement | null
  if (t?.closest('button, a, input, textarea')) return

  dragging.value = true
  const startX = e.clientX
  const startY = e.clientY
  const ox = pos.value.x
  const oy = pos.value.y

  const onMove = (ev: PointerEvent) => {
    pos.value = clampPos(ox + ev.clientX - startX, oy + ev.clientY - startY)
  }
  const onUp = () => {
    dragging.value = false
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    dragCleanup = null
  }
  dragCleanup?.()
  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  dragCleanup = onUp
  e.preventDefault()
}

onBeforeUnmount(() => {
  dragCleanup?.()
})

function onExtraConfig(cfg: BasePanelConfig) {
  const id = panel.value?.id
  if (!id) return
  store.setPanelConfig(id, cfg)
}

function onTitle(v: string) {
  const id = panel.value?.id
  if (!id) return
  store.updatePanelConfig(id, { title: v })
}

function onShowHeader(v: boolean) {
  const id = panel.value?.id
  if (!id) return
  store.updatePanelConfig(id, { showHeader: v })
}

function onDataSource(v: string) {
  const id = panel.value?.id
  if (!id) return
  store.updatePanelConfig(id, { dataSource: v.replace(/\s+/g, ' ').trim() })
}

function onDataArgs(v: string) {
  const id = panel.value?.id
  if (!id) return
  store.updatePanelConfig(id, { dataArgs: v.trim() || '@WardCode' })
}

function buildProcTestVars(): Record<string, string> {
  const cfg = panel.value?.config as { toolbar?: DataPanelToolbarControl[] } | undefined
  const fromTb = defaultToolbarParams(cfg?.toolbar)
  const vars: Record<string, string> = { ...dashVars.value, ...fromTb }
  const argsRaw = (panel.value?.config.dataArgs || '').toLowerCase()
  if (
    (argsRaw.includes('@periodstart') || argsRaw.includes('@periodend')) &&
    (!vars.periodStart || !vars.periodEnd)
  ) {
    applyDateRangeParams(vars, 'period', defaultRangeValue(7))
  }
  return vars
}

async function onTestProcedure() {
  const p = panel.value
  if (!p) return
  const procedure = (p.config.dataSource || '').replace(/\s+/g, ' ').trim()
  if (!procedure) {
    message.warning('请先填写存储过程名')
    return
  }
  procTesting.value = true
  procTestResult.value = ''
  try {
    const vars = buildProcTestVars()
    const args = resolveDataArgs(p.config.dataArgs, vars)
    procTestArgs.value = JSON.stringify(args)
    const rows = await callDashProcedure({ procedure, args })
    const clipped = rows.length > PROC_TEST_MAX_ROWS
    const slice = clipped ? rows.slice(0, PROC_TEST_MAX_ROWS) : rows
    const payload = {
      procedure,
      args,
      rowCount: rows.length,
      ...(clipped ? { truncatedTo: PROC_TEST_MAX_ROWS } : {}),
      rows: slice,
    }
    procTestResult.value = JSON.stringify(payload, null, 2)
    message.success(
      clipped
        ? `返回 ${rows.length} 行（已截断展示前 ${PROC_TEST_MAX_ROWS} 行）`
        : `返回 ${rows.length} 行`,
    )
  } catch (e) {
    const msg = e instanceof ApiError ? e.message : e instanceof Error ? e.message : '调用失败'
    procTestResult.value = ''
    message.error(msg)
  } finally {
    procTesting.value = false
  }
}

async function onCopyProcTest() {
  const text = procTestResult.value.trim()
  if (!text) {
    message.warning('暂无结果可复制')
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    message.success('已复制，可粘贴给 AI 生成 parse')
  } catch {
    message.error('复制失败，请手动全选复制')
  }
}

const showAutoCycle = computed(() => !!def.value?.usesAutoCycle)
const showProcSource = computed(() => !!def.value?.usesDataSource)

function onAutoScrollSec(v: number | null) {
  const id = panel.value?.id
  if (!id) return
  store.updatePanelConfig(id, {
    autoScrollIntervalSec: Math.max(0, Math.min(3600, Math.round(v ?? 0))),
  })
}

function onAutoRefreshSec(v: number | null) {
  const id = panel.value?.id
  if (!id) return
  store.updatePanelConfig(id, {
    autoRefreshIntervalSec: Math.max(0, Math.min(3600, Math.round(v ?? 0))),
  })
}

function onDelete() {
  const id = panel.value?.id
  if (!id) return
  dialog.warning({
    title: '删除面板',
    content: '删除该面板？',
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => store.removePanel(id),
  })
}
</script>

<template>
  <aside
    v-if="store.mode.value === 'edit' && panel"
    ref="rootRef"
    class="inspector"
    :class="{ 'is-dragging': dragging }"
    :style="{ left: `${pos.x}px`, top: `${pos.y}px` }"
  >
    <NCard size="small" :bordered="true" class="inspector__card">
      <template #header>
        <div class="inspector__drag" @pointerdown="onDragStart">
          面板配置 · {{ typeLabel }}
        </div>
      </template>
      <template #header-extra>
        <NButton text type="primary" @click="store.selectPanel(null)">关闭</NButton>
      </template>
      <NScrollbar style="max-height: min(64vh, calc(100vh - 140px))">
        <NSpace vertical :size="12" style="padding-bottom: 4px">
          <div class="field">
            <NText depth="3" style="font-size: 12px">标题</NText>
            <NInput size="small" :value="panel.config.title" @update:value="onTitle" />
          </div>
          <NCheckbox :checked="panel.config.showHeader" @update:checked="onShowHeader">
            显示标题栏
          </NCheckbox>
          <template v-if="showProcSource">
            <div class="field">
              <NText depth="3" style="font-size: 12px">数据来源（存储过程）</NText>
              <NInput
                type="textarea"
                size="small"
                :rows="2"
                :value="panel.config.dataSource"
                placeholder="usp_…（不需要可留空）"
                @update:value="onDataSource"
              />
            </div>
            <div class="field">
              <NText depth="3" style="font-size: 12px">存过参数（本地 @Xxx → 字面量）</NText>
              <NInput
                type="textarea"
                size="small"
                :rows="3"
                :value="panel.config.dataArgs"
                placeholder="@WardCode"
                @update:value="onDataArgs"
              />
              <NSpace :size="6" style="margin-top: 4px">
                <NButton size="tiny" type="primary" secondary :loading="procTesting" @click="onTestProcedure">
                  测试运行
                </NButton>
                <NButton
                  size="tiny"
                  quaternary
                  :disabled="!procTestResult"
                  @click="onCopyProcTest"
                >
                  复制结果
                </NButton>
              </NSpace>
              <NText v-if="procTestArgs" depth="3" style="font-size: 12px; word-break: break-all">
                入参 {{ procTestArgs }}
              </NText>
              <NInput
                v-if="procTestResult"
                type="textarea"
                size="small"
                :rows="8"
                readonly
                :value="procTestResult"
                class="proc-test-out"
              />
            </div>
          </template>
          <template v-if="showAutoCycle">
            <div class="field">
              <NText depth="3" style="font-size: 12px">自动滚动（秒）</NText>
              <NInputNumber
                size="small"
                :value="panel.config.autoScrollIntervalSec ?? 0"
                :min="0"
                :max="3600"
                :step="1"
                style="width: 100%"
                @update:value="onAutoScrollSec"
              />
              <NText depth="3" style="font-size: 12px">0 或空 = 用全局</NText>
            </div>
            <div class="field">
              <NText depth="3" style="font-size: 12px">自动刷新（秒）</NText>
              <NInputNumber
                size="small"
                :value="panel.config.autoRefreshIntervalSec ?? 0"
                :min="0"
                :max="3600"
                :step="1"
                style="width: 100%"
                @update:value="onAutoRefreshSec"
              />
              <NText depth="3" style="font-size: 12px">0 或空 = 用全局</NText>
            </div>
          </template>
          <NText depth="3" style="font-size: 12px">
            位置 {{ panel.x }},{{ panel.y }} · 大小 {{ panel.w }}×{{ panel.h }}
          </NText>

          <!-- 配置缺口：各面板 Settings 自行实现 -->
          <component
            :is="def.Settings"
            v-if="def?.Settings"
            :config="panel.config"
            @update:config="onExtraConfig"
          />
          <NText
            v-else-if="panel.type === 'richText'"
            depth="3"
            style="font-size: 12px"
          >
            配置模式仅可拖拽缩放；展示模式下编辑正文，选中文字可设样式。
          </NText>

          <NButton size="small" type="error" ghost @click="onDelete">删除面板</NButton>
        </NSpace>
      </NScrollbar>
    </NCard>
  </aside>
</template>

<style scoped>
.inspector {
  position: absolute;
  z-index: 20;
  width: 320px;
  max-height: min(72vh, calc(100% - 24px));
}

.inspector.is-dragging {
  z-index: 30;
}

.inspector.is-dragging .inspector__card {
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.18);
}

.inspector__card {
  max-height: 100%;
  overflow: hidden;
}

.inspector__drag {
  cursor: grab;
  font-weight: 600;
  user-select: none;
  touch-action: none;
}

.inspector.is-dragging .inspector__drag {
  cursor: grabbing;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.proc-test-out :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.35;
}
</style>
