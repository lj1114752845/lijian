<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  NButton,
  NInput,
  NModal,
  NScrollbar,
  NSelect,
  NSpace,
  NSpin,
  NSwitch,
  useMessage,
} from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { ApiError } from '../api/http'
import {
  fetchQcHomeLayout,
  listQcHomeLayouts,
  saveQcHomeLayout,
  setDefaultQcHomeLayout,
  UI_LAYOUT_CODE_DEFAULT,
  type UiLayoutDto,
} from '../api/uiLayout'
import QcHomeBoard from '../components/home/QcHomeBoard.vue'
import { useQcRealtimeReload } from '../composables/useQcRealtimeBridge'
import { injectSession } from '../composables/useSession'
import { hasPermission } from '../data/menus'
import {
  BUILTIN_QC_HOME_LAYOUT,
  parseQcHomeLayout,
  type QcHomeLayout,
  type QcHomeWidgetType,
} from '../types/qcHomeLayout'

const LS_CODE = 'nurqctl.qcHome.layoutCode'

const message = useMessage()
const { session } = injectSession()

/** 切换布局：有质控入口即可；编辑/保存认 qc:home:edit */
const canEditLayout = computed(() =>
  hasPermission(session.value?.user.permissions, 'qc:home:edit', session.value?.user.reserved),
)

const loadingBoard = ref(false)
/** 实时事件只推面板重拉，避免整板 NSpin + 重挂载占满连接 */
const boardDataEpoch = ref(0)
const saving = ref(false)
const editing = ref(false)
const layoutRows = ref<UiLayoutDto[]>([])
const currentCode = ref(UI_LAYOUT_CODE_DEFAULT)
const currentName = ref('质控首页默认')
const board = ref<QcHomeLayout>({ ...BUILTIN_QC_HOME_LAYOUT, widgets: [...BUILTIN_QC_HOME_LAYOUT.widgets] })
const boardRef = ref<{
  addWidget: (type: QcHomeWidgetType) => void
  snapshotLayout: () => QcHomeLayout
} | null>(null)
const dirty = ref(false)

function onAddChart() {
  if (!editing.value || !canEditLayout.value) return
  boardRef.value?.addWidget('chart')
  message.success('已添加图表')
}

function onAddTable() {
  if (!editing.value || !canEditLayout.value) return
  boardRef.value?.addWidget('table')
  message.success('已添加表格')
}

async function discardEdits() {
  if (!dirty.value) {
    editing.value = false
    return
  }
  loadingBoard.value = true
  try {
    const dto = await fetchQcHomeLayout(currentCode.value).catch(() => null)
    applyDto(dto)
    editing.value = false
    message.info('已放弃未保存的修改')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '恢复布局失败')
  } finally {
    loadingBoard.value = false
  }
}

const saveAsShow = ref(false)
const saveAsCode = ref('')
const saveAsName = ref('')
const saveAsDefault = ref(false)

const layoutOptions = computed<SelectOption[]>(() =>
  layoutRows.value.map((r) => ({
    label: `${r.name || r.code || '未命名'}${r.isDefault ? '（默认）' : ''}`,
    value: r.code || UI_LAYOUT_CODE_DEFAULT,
  })),
)

watch(editing, (on, wasOn) => {
  if (wasOn && !on && dirty.value) {
    message.warning('有未保存的布局修改，请先保存或另存为')
    editing.value = true
  }
})

function applyDto(dto: UiLayoutDto | null) {
  const parsed = parseQcHomeLayout(dto?.layoutJson) || BUILTIN_QC_HOME_LAYOUT
  board.value = { version: 1, widgets: parsed.widgets.map((w) => ({ ...w })) }
  currentCode.value = (dto?.code || UI_LAYOUT_CODE_DEFAULT).trim() || UI_LAYOUT_CODE_DEFAULT
  currentName.value = dto?.name?.trim() || currentCode.value
  dirty.value = false
  try {
    localStorage.setItem(LS_CODE, currentCode.value)
  } catch {
    /* ignore */
  }
}

async function refreshLayoutList() {
  layoutRows.value = await listQcHomeLayouts().catch(() => [])
}

async function loadBoard(preferredCode?: string | null) {
  loadingBoard.value = true
  try {
    await refreshLayoutList()
    const remembered = preferredCode || localStorage.getItem(LS_CODE) || ''
    let dto: UiLayoutDto | null = null
    if (remembered) {
      dto = await fetchQcHomeLayout(remembered).catch(() => null)
    }
    if (!dto) {
      dto = await fetchQcHomeLayout().catch(() => null)
    }
    if (!dto && layoutRows.value.length) {
      const def = layoutRows.value.find((r) => r.isDefault) || layoutRows.value[0]
      dto = def
    }
    applyDto(dto)
  } finally {
    loadingBoard.value = false
  }
}

async function onSwitchLayout(code: string) {
  if (dirty.value && editing.value) {
    message.warning('请先保存或退出编辑再切换布局')
    return
  }
  loadingBoard.value = true
  try {
    const dto = await fetchQcHomeLayout(code)
    if (!dto) {
      message.error('布局不存在')
      return
    }
    applyDto(dto)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载布局失败')
  } finally {
    loadingBoard.value = false
  }
}

function onBoardUpdate(next: QcHomeLayout) {
  board.value = next
  if (editing.value) dirty.value = true
}

function layoutPayload(): QcHomeLayout {
  return boardRef.value?.snapshotLayout?.() ?? board.value
}

async function saveCurrent() {
  if (!canEditLayout.value) {
    message.error('无看板编辑权限')
    return
  }
  saving.value = true
  try {
    const layout = layoutPayload()
    board.value = layout
    const dto = await saveQcHomeLayout({
      code: currentCode.value,
      name: currentName.value,
      layoutJson: JSON.stringify(layout),
    })
    applyDto(dto)
    await refreshLayoutList()
    message.success('布局已保存')
    editing.value = false
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function openSaveAs() {
  saveAsCode.value = `${currentCode.value}_COPY`
  saveAsName.value = `${currentName.value}（副本）`
  saveAsDefault.value = false
  saveAsShow.value = true
}

async function confirmSaveAs() {
  const code = saveAsCode.value.trim().toUpperCase().replace(/\s+/g, '_')
  if (!code) {
    message.warning('请填写布局编码')
    return
  }
  saving.value = true
  try {
    const layout = layoutPayload()
    board.value = layout
    const dto = await saveQcHomeLayout({
      code,
      name: saveAsName.value.trim() || code,
      isDefault: saveAsDefault.value,
      layoutJson: JSON.stringify(layout),
    })
    saveAsShow.value = false
    applyDto(dto)
    await refreshLayoutList()
    message.success('已另存为新布局')
    editing.value = false
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '另存失败')
  } finally {
    saving.value = false
  }
}

async function makeDefault() {
  saving.value = true
  try {
    await setDefaultQcHomeLayout(currentCode.value)
    await refreshLayoutList()
    message.success('已设为默认布局')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '设置失败')
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  void loadBoard()
})

useQcRealtimeReload(
  ['ADVERSE_CHANGED', 'CHECK_CHANGED', 'RISK_CHANGED', 'KPI_CHANGED'],
  () => {
    boardDataEpoch.value += 1
  },
)
</script>

<template>
  <div class="home">
    <Teleport defer to="#qc-header-toolbar">
      <div class="hdr-bar">
        <span class="hdr-current">{{ currentName }}</span>
        <NSpace size="small" align="center" wrap :wrap-item="false">
          <NSelect
            :value="currentCode"
            :options="layoutOptions"
            size="small"
            style="width: 168px"
            :disabled="editing && dirty"
            @update:value="(v: string) => void onSwitchLayout(v)"
          />
          <template v-if="canEditLayout">
            <NSwitch v-model:value="editing" size="small">
              <template #checked>编辑</template>
              <template #unchecked>浏览</template>
            </NSwitch>
            <NButton size="small" :disabled="!editing" @click="onAddChart">添加图表</NButton>
            <NButton size="small" :disabled="!editing" @click="onAddTable">添加表格</NButton>
            <NButton size="small" :disabled="!editing || !dirty" :loading="saving" type="primary" @click="saveCurrent">
              保存
            </NButton>
            <NButton size="small" :disabled="!editing" :loading="saving" @click="openSaveAs">另存为</NButton>
            <NButton
              size="small"
              quaternary
              :disabled="!editing || !dirty"
              :loading="loadingBoard"
              @click="discardEdits"
            >
              放弃修改
            </NButton>
            <NButton size="small" :disabled="!canEditLayout" :loading="saving" @click="makeDefault">设为默认</NButton>
          </template>
        </NSpace>
      </div>
    </Teleport>

    <div class="board-body">
      <NScrollbar class="board-scroll" :x-scrollable="false">
        <NSpin :show="loadingBoard" class="board-spin">
          <QcHomeBoard
            ref="boardRef"
            :layout="board"
            :editing="editing && canEditLayout"
            :data-epoch="boardDataEpoch"
            @update:layout="onBoardUpdate"
          />
        </NSpin>
      </NScrollbar>
    </div>

    <NModal
      v-model:show="saveAsShow"
      preset="card"
      title="另存为新布局"
      style="width: 420px"
      :mask-closable="false"
    >
      <div class="save-as">
        <label>编码</label>
        <NInput v-model:value="saveAsCode" placeholder="如 WEEKLY_KPI" />
        <label>名称</label>
        <NInput v-model:value="saveAsName" placeholder="显示名" />
        <div class="save-as-row">
          <span>设为默认</span>
          <NSwitch v-model:value="saveAsDefault" size="small" />
        </div>
      </div>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="saveAsShow = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="confirmSaveAs">确定</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
/* 勿 height:100%：叠 main-scroll 的 padding 会撑出整页滚动条（同 page-fill 口径） */
.home {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: 100%;
  height: auto;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-sizing: border-box;
}

.board-body {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.board-scroll {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  height: 100%;
}

.board-scroll :deep(.n-scrollbar-container) {
  max-height: 100%;
}

.board-scroll :deep(.n-scrollbar-content) {
  box-sizing: border-box;
  max-width: 100%;
}

.board-spin {
  width: 100%;
}

.board-spin :deep(.n-spin-content) {
  width: 100%;
}

.hdr-bar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  width: 100%;
  min-width: 0;
}

.hdr-current {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 140px;
}

.save-as {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.save-as label {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.save-as-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
}
</style>
