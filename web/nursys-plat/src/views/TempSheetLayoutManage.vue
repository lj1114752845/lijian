<script setup lang="ts">
/**
 * 体温单布局维护：LayoutStructureNode ↔ lmn_ui_layout(TEMP_CHART)
 */
import { computed, onMounted, ref } from 'vue'
import {
  NButton,
  NCard,
  NInput,
  NModal,
  NPopconfirm,
  NSelect,
  NSpace,
  NText,
  useMessage,
} from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import {
  TempChartLayoutEditor,
} from '@lijian/temp-chart-gui'
import '@lijian/temp-chart-gui/style.css'
import { listBedWards, type BedWard } from '../api/bed'
import {
  deleteUiLayout,
  fetchUiLayout,
  listUiLayouts,
  saveUiLayout,
  type UiLayoutDto,
} from '../api/bedCardLayout'
import {
  createDefaultLayoutStructure,
  cloneStructure,
  emptyChartData,
  parseLayoutStructure,
  type LayoutStructureNode,
} from '../sheet/tempChartHost'
import { useDirtyLeaveGuard, useDirtyTargetSwitch } from '../composables/useDirtyLeaveGuard'

const LAYOUT_TYPE = 'TEMP_CHART' as const
const TARGET_DEFAULT = '__DEFAULT__'

const message = useMessage()
const wards = ref<BedWard[]>([])
const configs = ref<UiLayoutDto[]>([])
const targetKey = ref<string>(TARGET_DEFAULT)
const structure = ref<LayoutStructureNode>(createDefaultLayoutStructure())
/** 最近加载/保存快照，用于 dirty */
const savedJson = ref(JSON.stringify(structure.value))
const fromServer = ref(false)
const loading = ref(false)
const saving = ref(false)
/** 配置页不灌演示体征；表格行一律按布局展示 */
const previewData = emptyChartData()

const addOpen = ref(false)
const addWardCode = ref<string | null>(null)
const importOpen = ref(false)
const importText = ref('')
const exportOpen = ref(false)
const exportText = ref('')

const isDefaultTarget = computed(() => targetKey.value === TARGET_DEFAULT)
const currentWardCode = computed(() => (isDefaultTarget.value ? null : targetKey.value))

const dirty = computed(
  () => JSON.stringify(structure.value) !== savedJson.value,
)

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
  if (dirty.value) return '有未保存修改'
  if (isDefaultTarget.value) {
    if (fromServer.value) return '正在编辑全院默认布局；病区无专属配置时使用'
    return '全院默认尚未保存，当前为系统内置；保存后作为默认布局'
  }
  const code = currentWardCode.value
  if (fromServer.value) return `正在编辑病区「${code}」专属布局`
  return `病区「${code}」尚未保存专属配置（保存后生效）`
})

const canDelete = computed(() => {
  if (dirty.value) return false
  if (isDefaultTarget.value) return hasGlobalConfig.value
  return configuredWardCodes.value.has(currentWardCode.value ?? '')
})

function applyStructure(node: LayoutStructureNode) {
  structure.value = cloneStructure(node)
  savedJson.value = JSON.stringify(structure.value)
}

async function refreshConfigList() {
  configs.value = await listUiLayouts(LAYOUT_TYPE)
}

async function loadTarget(key: string) {
  loading.value = true
  try {
    if (key === TARGET_DEFAULT) {
      const dto = await fetchUiLayout(LAYOUT_TYPE, null, { exact: true })
      if (dto?.layoutJson) {
        applyStructure(parseLayoutStructure(JSON.parse(dto.layoutJson)))
        fromServer.value = true
      } else {
        applyStructure(createDefaultLayoutStructure())
        fromServer.value = false
      }
    } else {
      const dto = await fetchUiLayout(LAYOUT_TYPE, key, { exact: true })
      if (dto?.layoutJson) {
        applyStructure(parseLayoutStructure(JSON.parse(dto.layoutJson)))
        fromServer.value = true
      } else {
        const global = await fetchUiLayout(LAYOUT_TYPE, null, { exact: true })
        if (global?.layoutJson) {
          applyStructure(parseLayoutStructure(JSON.parse(global.layoutJson)))
        } else {
          applyStructure(createDefaultLayoutStructure())
        }
        fromServer.value = false
      }
    }
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载布局失败')
  } finally {
    loading.value = false
  }
}

async function onSave() {
  saving.value = true
  try {
    const layoutJson = JSON.stringify(structure.value)
    if (isDefaultTarget.value) {
      await saveUiLayout({
        layoutType: LAYOUT_TYPE,
        scope: 'GLOBAL',
        name: '体温单-默认',
        layoutJson,
      })
      fromServer.value = true
      savedJson.value = layoutJson
      message.success('已保存全院默认布局')
    } else {
      const code = currentWardCode.value?.trim()
      if (!code) {
        message.warning('请先选择病区')
        return
      }
      await saveUiLayout({
        layoutType: LAYOUT_TYPE,
        scope: 'WARD',
        wardCode: code,
        name: `体温单-${code}`,
        layoutJson,
      })
      fromServer.value = true
      savedJson.value = layoutJson
      message.success(`已保存病区 ${code} 布局`)
    }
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
      await deleteUiLayout({ layoutType: LAYOUT_TYPE, scope: 'GLOBAL' })
      message.success('已删除全院默认布局')
      await refreshConfigList()
      await loadTarget(TARGET_DEFAULT)
    } else {
      const code = currentWardCode.value?.trim()
      if (!code) return
      await deleteUiLayout({ layoutType: LAYOUT_TYPE, scope: 'WARD', wardCode: code })
      message.success(`已删除病区 ${code} 布局`)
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
  if (configuredWardCodes.value.has(code)) {
    message.warning('该病区已有配置')
    return
  }
  addOpen.value = false
  if (!configs.value.some((c) => c.scope === 'WARD' && c.wardCode === code)) {
    configs.value = [
      ...configs.value,
      {
        scope: 'WARD',
        wardCode: code,
        name: `体温单-${code}`,
        layoutJson: '',
      },
    ]
  }
  targetKey.value = code
  message.info('已切换到新病区，编辑后点「保存」保存')
}

function layoutJsonText(node: LayoutStructureNode): string {
  return JSON.stringify(node, null, 2)
}

async function copyText(text: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    return false
  }
}

async function onExport() {
  const text = layoutJsonText(structure.value)
  exportText.value = text
  const ok = await copyText(text)
  if (ok) message.success('已复制布局 JSON 到剪贴板')
  else {
    exportOpen.value = true
    message.info('无法写入剪贴板，请在弹窗中手动复制')
  }
}

function onExportDownload() {
  const text = layoutJsonText(structure.value)
  const blob = new Blob([text], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  const tag = isDefaultTarget.value ? 'default' : currentWardCode.value || 'layout'
  a.href = url
  a.download = `temp-chart-layout-${tag}.json`
  a.click()
  URL.revokeObjectURL(url)
  message.success('已下载布局文件')
}

function openImport() {
  importText.value = ''
  importOpen.value = true
}

async function pasteIntoImport() {
  try {
    const text = await navigator.clipboard.readText()
    if (!text.trim()) {
      message.warning('剪贴板为空')
      return
    }
    importText.value = text
  } catch {
    message.warning('无法读取剪贴板，请手动粘贴')
  }
}

function onImportConfirm() {
  const raw = importText.value.trim()
  if (!raw) {
    message.warning('请粘贴布局 JSON')
    return
  }
  try {
    const next = parseLayoutStructure(JSON.parse(raw))
    structure.value = next
    importOpen.value = false
    message.success('已导入布局（尚未保存，需点「保存」才会生效）')
  } catch (e) {
    message.error(e instanceof Error ? e.message : 'JSON 无效，无法导入')
  }
}

async function onExportCopyAgain() {
  if (await copyText(exportText.value)) message.success('已复制')
  else message.warning('请手动选择复制')
}

onMounted(async () => {
  try {
    ;[wards.value] = await Promise.all([listBedWards()])
    await refreshConfigList()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
    return
  }
  targetKey.value = TARGET_DEFAULT
  await loadTarget(TARGET_DEFAULT)
})

useDirtyTargetSwitch({ targetKey, dirty, loadTarget })
useDirtyLeaveGuard(dirty)
</script>

<template>
  <div class="page page-fill layout-page">
    <NCard :bordered="false" title="体温单布局" class="head-card">
      <template #header-extra>
        <NSpace align="center" wrap>
          <NSelect
            v-model:value="targetKey"
            :options="targetOptions"
            :loading="loading"
            placeholder="选择配置"
            filterable
            style="width: 260px"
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
          <NText depth="3" class="hint">{{ sourceHint }}</NText>
          <NButton @click="onExport">导出</NButton>
          <NButton @click="onExportDownload">下载</NButton>
          <NButton @click="openImport">导入</NButton>
          <NButton type="primary" :loading="saving" :disabled="!dirty" @click="onSave">
            {{ isDefaultTarget ? '保存默认布局' : '保存病区布局' }}
          </NButton>
        </NSpace>
      </template>
    </NCard>

    <TempChartLayoutEditor
      v-model="structure"
      :data="previewData"
    />

    <NModal
      v-model:show="addOpen"
      preset="dialog"
      title="新增病区布局"
      positive-text="确定"
      negative-text="取消"
      @positive-click="confirmAddWard"
    >
      <NText depth="3" class="modal-hint">
        为尚未配置的病区新建专属布局。将以当前默认布局（或系统内置）为底稿，保存后才写入该病区。
      </NText>
      <NSelect
        v-model:value="addWardCode"
        :options="addWardOptions"
        filterable
        placeholder="选择病区"
        style="width: 100%; margin-top: 12px"
      />
    </NModal>

    <NModal
      v-model:show="importOpen"
      preset="card"
      title="导入体温单布局"
      style="width: min(720px, 92vw)"
      :mask-closable="false"
    >
      <NText depth="3" class="modal-hint">粘贴布局 JSON，确认后写入当前编辑（仍需点保存才会生效）。</NText>
      <NSpace style="margin: 10px 0 8px">
        <NButton size="small" @click="pasteIntoImport">从剪贴板粘贴</NButton>
      </NSpace>
      <NInput
        v-model:value="importText"
        type="textarea"
        placeholder='{"id":"page","type":"page",...}'
        :autosize="{ minRows: 12, maxRows: 22 }"
        style="font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace"
      />
      <template #footer>
        <NSpace justify="end">
          <NButton @click="importOpen = false">取消</NButton>
          <NButton type="primary" @click="onImportConfirm">导入</NButton>
        </NSpace>
      </template>
    </NModal>

    <NModal
      v-model:show="exportOpen"
      preset="card"
      title="导出体温单布局"
      style="width: min(720px, 92vw)"
    >
      <NText depth="3" class="modal-hint">请全选复制下方 JSON。</NText>
      <NInput
        :value="exportText"
        type="textarea"
        readonly
        :autosize="{ minRows: 12, maxRows: 22 }"
        style="margin-top: 10px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace"
      />
      <template #footer>
        <NSpace justify="end">
          <NButton @click="exportOpen = false">关闭</NButton>
          <NButton type="primary" @click="onExportCopyAgain">再复制</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.layout-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  flex: 1;
  min-width: 0;
  min-height: 0;
  height: 100%;
  width: 100%;
  overflow: hidden;
}
.head-card {
  flex-shrink: 0;
}
.hint {
  max-width: 280px;
  font-size: 13px;
}
.modal-hint {
  font-size: 13px;
  line-height: 1.5;
}
</style>
