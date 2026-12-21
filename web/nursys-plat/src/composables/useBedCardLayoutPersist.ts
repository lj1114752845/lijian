import { computed, onMounted, ref } from 'vue'
import type { SelectOption } from 'naive-ui'
import { listBedWards, type BedWard } from '../api/bed'
import {
  deleteBedCardLayout,
  fetchBedCardLayout,
  listBedCardLayouts,
  parseLayoutJson,
  type UiLayoutDto,
} from '../api/bedCardLayout'
import { TARGET_DEFAULT } from '../bedCard/previewOptions'
import { defaultBedCardLayout } from '../data/defaultBedCardLayout'
import type { BedCardLayout } from '../types/bedCardLayout'
import { cloneLayout, useBedCardLayout } from './useBedCardLayout'
import { createUiNotice } from '../utils/uiNotice'
import { useDirtyLeaveGuard, useDirtyTargetSwitch } from './useDirtyLeaveGuard'

/**
 * 床位卡布局管理页：目标选择、加载/保存/删除/重置与病区配置列表。
 * 编辑器交互（拖拽、选中、预览）仍留在页面。
 */
export function useBedCardLayoutPersist() {
  const message = createUiNotice()
  const { layout: stored, save, persistToServer } = useBedCardLayout()

  const draft = ref<BedCardLayout>(cloneLayout(stored.value))
  const selectedId = ref<string | null>(null)
  /** 最近加载/保存快照，用于 dirty */
  const savedJson = ref(JSON.stringify(draft.value))
  const dirty = computed(() => JSON.stringify(draft.value) !== savedJson.value)

  const wards = ref<BedWard[]>([])
  const configs = ref<UiLayoutDto[]>([])
  const targetKey = ref<string>(TARGET_DEFAULT)
  /** 当前草稿是否来自库中精确配置（GLOBAL 或该病区 WARD） */
  const fromServer = ref(false)
  const loadingLayout = ref(false)
  const saving = ref(false)
  const addOpen = ref(false)
  const addWardCode = ref<string | null>(null)

  const isDefaultTarget = computed(() => targetKey.value === TARGET_DEFAULT)
  const currentWardCode = computed(() => (isDefaultTarget.value ? null : targetKey.value))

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
      if (fromServer.value) return '正在编辑全院默认布局；病区无专属配置时床位卡使用此布局'
      return '全院默认尚未保存，当前为系统内置；保存后作为全院默认'
    }
    const code = currentWardCode.value
    if (fromServer.value) return `正在编辑病区「${code}」专属布局`
    return `病区「${code}」尚无专属配置；底稿来自默认布局（或系统内置），保存后写入该病区`
  })

  const canDelete = computed(() => {
    if (isDefaultTarget.value) return hasGlobalConfig.value
    return configuredWardCodes.value.has(currentWardCode.value ?? '')
  })

  function applyDraft(layout: BedCardLayout, hitServer: boolean) {
    draft.value = cloneLayout(layout)
    selectedId.value = null
    fromServer.value = hitServer
    savedJson.value = JSON.stringify(draft.value)
    save(cloneLayout(layout))
  }

  async function refreshConfigList() {
    configs.value = await listBedCardLayouts()
  }

  async function loadTarget(key: string) {
    loadingLayout.value = true
    try {
      if (key === TARGET_DEFAULT) {
        const dto = await fetchBedCardLayout(null, { exact: true })
        const parsed = dto?.layoutJson ? parseLayoutJson(dto.layoutJson) : null
        applyDraft(parsed ?? defaultBedCardLayout, Boolean(parsed))
      } else {
        const dto = await fetchBedCardLayout(key, { exact: true })
        const parsed = dto?.layoutJson ? parseLayoutJson(dto.layoutJson) : null
        if (parsed) {
          applyDraft(parsed, true)
        } else {
          const global = await fetchBedCardLayout(null, { exact: true })
          const g = global?.layoutJson ? parseLayoutJson(global.layoutJson) : null
          applyDraft(g ?? defaultBedCardLayout, false)
        }
      }
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载布局失败')
    } finally {
      loadingLayout.value = false
    }
  }

  async function onSave() {
    saving.value = true
    try {
      if (isDefaultTarget.value) {
        await persistToServer(cloneLayout(draft.value), { scope: 'GLOBAL' })
        fromServer.value = true
        message.success('已保存全院默认布局')
      } else {
        const code = currentWardCode.value?.trim()
        if (!code) {
          message.warning('请先选择病区')
          return
        }
        await persistToServer(cloneLayout(draft.value), { scope: 'WARD', wardCode: code })
        fromServer.value = true
        message.success(`已保存病区 ${code} 布局`)
      }
      savedJson.value = JSON.stringify(draft.value)
      await refreshConfigList()
    } catch (e) {
      save(cloneLayout(draft.value))
      message.error(e instanceof Error ? e.message : '保存到服务器失败，已写入本机缓存')
    } finally {
      saving.value = false
    }
  }

  async function onDelete() {
    if (!canDelete.value) return
    try {
      if (isDefaultTarget.value) {
        await deleteBedCardLayout({ scope: 'GLOBAL' })
        message.success('已删除全院默认布局')
        await refreshConfigList()
        await loadTarget(TARGET_DEFAULT)
      } else {
        const code = currentWardCode.value?.trim()
        if (!code) return
        await deleteBedCardLayout({ scope: 'WARD', wardCode: code })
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
        { scope: 'WARD', wardCode: code, name: `床位卡-${code}`, layoutJson: '' },
      ]
    }
    targetKey.value = code
    message.info('已切换到新病区，编辑后点「保存」保存')
  }

  async function onReset() {
    if (isDefaultTarget.value) {
      applyDraft(defaultBedCardLayout, false)
      message.info('已恢复系统内置模板（尚未保存，需点保存才会覆盖全院默认）')
      return
    }
    try {
      const global = await fetchBedCardLayout(null, { exact: true })
      const g = global?.layoutJson ? parseLayoutJson(global.layoutJson) : null
      if (g) {
        applyDraft(g, false)
        message.info('已用全院默认作底稿（尚未保存，需点保存才会写入该病区）')
      } else {
        applyDraft(defaultBedCardLayout, false)
        message.info('无全院默认，已恢复系统内置（尚未保存）')
      }
    } catch {
      applyDraft(defaultBedCardLayout, false)
      message.info('已恢复系统内置模板（尚未保存）')
    }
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

  // 目标切换守卫加在本层：页面只 v-model 绑 targetKey，watch 仅此处一份，不会双重弹窗
  useDirtyTargetSwitch({ targetKey, dirty, loadTarget })
  useDirtyLeaveGuard(dirty)

  return {
    draft,
    uiNotice: message,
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
  }
}
