import { computed, h, onMounted, reactive, ref } from 'vue'
import { NButton, NPopconfirm, NSpace, NTag } from 'naive-ui'
import { createUiNotice } from '../utils/uiNotice'
import type { DataTableColumns, FormInst, FormRules, SelectOption } from 'naive-ui'
import {
  createCareTpl,
  createCareTplItem,
  deleteCareTpl,
  deleteCareTplItem,
  listCareTplItems,
  listCareTpls,
  updateCareTpl,
  updateCareTplItem,
  updateCareTplStatus,
  type CareTplItemRow,
  type CareTplRow,
} from '../api/careRules'
import { listMetadataLookups } from '../api/lookup'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'

export function useCareTplManage() {
  const message = createUiNotice()
  const riskTagOptions = ref<SelectOption[]>([])
  
  /** tpl | items —— 对齐文书维护的「文书 / 文书项」 */
  const activeTab = ref<'tpl' | 'items'>('tpl')
  
  const loading = ref(false)
  const itemLoading = ref(false)
  const tplError = ref<string | null>(null)
  const itemError = ref<string | null>(null)
  const rows = ref<CareTplRow[]>([])
  const items = ref<CareTplItemRow[]>([])
  let tplRequestSeq = 0
  let itemsRequestSeq = 0
  
  const itemsContext = reactive({
    code: '',
    name: '',
  })
  const hasSelectedTpl = computed(() => !!itemsContext.code)
  
  const tplSelectOptions = computed<SelectOption[]>(() =>
    rows.value.map((t) => ({ label: `${t.name}（${t.code}）`, value: t.code })),
  )
  
  const execTypeOptions: SelectOption[] = [
    { label: '巡视 patrol', value: 'patrol' },
    { label: '文书 sheet', value: 'sheet' },
    { label: '风险标 risk_tag', value: 'risk_tag' },
  ]
  
  const freqModeOptions: SelectOption[] = [
    { label: '单次执行 ST', value: 'ST' },
    { label: '间隔执行', value: 'INTERVAL' },
  ]
  
  /** 仅间隔措施；default=-1，once=1，custom=N≥1 */
  const execLimitModeOptions: SelectOption[] = [
    { label: '不限次数（-1）', value: 'default' },
    { label: '本就诊仅一次', value: 'once' },
    { label: '指定累计生成上限', value: 'custom' },
  ]
  
  const evidenceKindOptions = [
    { label: '说明', value: 'note' },
    { label: '拍照', value: 'photo' },
    { label: '视频', value: 'video' },
    { label: '附件', value: 'file' },
  ]
  
  /** 措施完成前置扫码（与 TaskExecSpec pat.* 对齐） */
  const scanStepOptions = [
    { label: '床号', value: 'pat.bedNo', stepLabel: '床号' },
    { label: '腕带', value: 'pat.cureNo', stepLabel: '腕带' },
  ]
  
  const riskActionOptions: SelectOption[] = [
    { label: '打标 set', value: 'set' },
    { label: '清标 clear', value: 'clear' },
  ]
  
  const sheetActionOptions: SelectOption[] = [
    { label: '普通文书任务', value: '' },
    { label: '皮试结果 his_skin_result', value: 'his_skin_result' },
  ]
  
  const showTpl = ref(false)
  const savingTpl = ref(false)
  const editingTpl = ref<string | null>(null)
  const tplFormRef = ref<FormInst | null>(null)
  const tplForm = reactive({
    code: '',
    name: '',
    memo: '',
    wardScope: '*',
    sortNo: 0,
    enabled: 1,
  })
  const tplRules: FormRules = {
    code: { required: true, message: '请填写模板编码', trigger: ['blur', 'input'] },
    name: { required: true, message: '请填写名称', trigger: ['blur', 'input'] },
  }
  
  const showItem = ref(false)
  const savingItem = ref(false)
  const editingItemId = ref<string | null>(null)
  const itemFormRef = ref<FormInst | null>(null)
  const itemForm = reactive({
    itemCode: '',
    itemName: '',
    execType: 'patrol',
    execRef: '',
    execAction: '',
    autoExec: false,
    freqMode: 'INTERVAL',
    freq: 'q2h',
    execLimitMode: 'default' as 'default' | 'once' | 'custom',
    execLimitCustom: 2,
    evidenceKinds: [] as string[],
    evidenceName: '落实说明',
    scanExpects: [] as string[],
    sortNo: 0,
    enabled: 1,
  })
  const itemRules: FormRules = {
    itemCode: { required: true, message: '请填写措施编码', trigger: ['blur', 'input'] },
    itemName: { required: true, message: '请填写措施名称', trigger: ['blur', 'input'] },
    execType: { required: true, message: '请选择执行类型', trigger: ['blur', 'change'] },
  }
  
  function freqModeOf(freq: string | null | undefined) {
    const v = (freq ?? '').trim().toUpperCase()
    if (v === 'ST') return 'ST'
    return 'INTERVAL'
  }
  
  function freqLabel(freq: string | null | undefined) {
    const mode = freqModeOf(freq)
    if (mode === 'ST') return '单次 ST'
    return dash(freq)
  }
  
  function dash(v: string | null | undefined) {
    const t = (v ?? '').trim()
    return t || '—'
  }
  
  function execLimitLabel(row: CareTplItemRow) {
    if ((row.execType || 'patrol') !== 'patrol' || freqModeOf(row.freq) === 'ST') return '不适用'
    const n = row.execLimit
    if (n == null || n === -1) return '不限'
    return `累计 ${n} 次`
  }
  
  function evidenceLabel(row: CareTplItemRow) {
    const reqs = row.evidenceReqs || []
    if (!reqs.length) return '—'
    const r = reqs[0]
    const parts: string[] = []
    if (r.requireNote) parts.push('说明')
    if (r.requirePhoto) parts.push('拍照')
    if (r.requireVideo) parts.push('视频')
    if (r.requireFile) parts.push('附件')
    return parts.length ? parts.join('/') : '—'
  }
  
  function beforeCompleteLabel(row: CareTplItemRow) {
    const steps = row.beforeComplete || []
    if (!steps.length) return '—'
    return steps.map((s) => (s.label || '').trim() || s.expect).filter(Boolean).join('/') || '—'
  }
  
  function blankItemForm() {
    return {
      itemCode: '',
      itemName: '',
      execType: 'patrol',
      execRef: '',
      execAction: '',
      autoExec: false,
      freqMode: 'INTERVAL',
      freq: 'q2h',
      execLimitMode: 'default' as const,
      execLimitCustom: 2,
      evidenceKinds: [] as string[],
      evidenceName: '落实说明',
      scanExpects: [] as string[],
      sortNo: 0,
      enabled: 1,
    }
  }
  
  async function loadRiskTagOptions() {
    try {
      const rows = await listMetadataLookups('RISK_TAG')
      riskTagOptions.value = rows.map((r) => ({
        label: `${r.name}（${r.code}）`,
        value: r.code,
      }))
    } catch {
      riskTagOptions.value = []
    }
  }
  
  async function loadTpls() {
    const requestSeq = ++tplRequestSeq
    loading.value = true
    tplError.value = null
    try {
      const next = await listCareTpls()
      if (requestSeq !== tplRequestSeq) return
      rows.value = next
      if (itemsContext.code && !rows.value.some((r) => r.code === itemsContext.code)) {
        itemsContext.code = ''
        itemsContext.name = ''
        void loadItems()
      } else if (itemsContext.code) {
        const hit = rows.value.find((r) => r.code === itemsContext.code)
        if (hit) itemsContext.name = hit.name
      }
    } catch (e) {
      if (requestSeq !== tplRequestSeq) return
      tplError.value = e instanceof Error && e.message.trim()
        ? e.message
        : '加载模板失败，请重试'
    } finally {
      if (requestSeq === tplRequestSeq) loading.value = false
    }
  }
  
  async function loadItems() {
    const requestSeq = ++itemsRequestSeq
    const requestCode = itemsContext.code
    itemError.value = null
    if (!requestCode) {
      items.value = []
      itemLoading.value = false
      return
    }
    itemLoading.value = true
    try {
      const next = await listCareTplItems(requestCode)
      if (requestSeq !== itemsRequestSeq || itemsContext.code !== requestCode) return
      items.value = next
    } catch (e) {
      if (requestSeq !== itemsRequestSeq || itemsContext.code !== requestCode) return
      itemError.value = e instanceof Error && e.message.trim()
        ? e.message
        : '加载措施失败，请重试'
    } finally {
      if (requestSeq === itemsRequestSeq) itemLoading.value = false
    }
  }
  
  function goManageItems(row: CareTplRow) {
    itemsContext.code = row.code
    itemsContext.name = row.name
    activeTab.value = 'items'
    void loadItems()
  }
  
  function onTplSelectChange(code: string | null) {
    if (!code) {
      itemsContext.code = ''
      itemsContext.name = ''
      void loadItems()
      return
    }
    const hit = rows.value.find((r) => r.code === code)
    itemsContext.code = code
    itemsContext.name = hit?.name ?? code
    void loadItems()
  }
  
  async function onTabChange(name: string | number) {
    if (name === 'items' && itemsContext.code) await loadItems()
    if (name === 'tpl') await loadTpls()
  }
  
  function openCreateTpl() {
    editingTpl.value = null
    Object.assign(tplForm, {
      code: '',
      name: '',
      memo: '',
      wardScope: '*',
      sortNo: 0,
      enabled: 1,
    })
    showTpl.value = true
  }
  
  function openEditTpl(row: CareTplRow) {
    editingTpl.value = row.code
    Object.assign(tplForm, {
      code: row.code,
      name: row.name,
      memo: row.memo ?? '',
      wardScope: row.wardScope || '*',
      sortNo: row.sortNo,
      enabled: row.enabled,
    })
    showTpl.value = true
  }
  
  async function saveTpl() {
    try {
      await tplFormRef.value?.validate()
    } catch {
      return false
    }
    savingTpl.value = true
    try {
      const payload = {
        name: tplForm.name.trim(),
        memo: tplForm.memo.trim() || null,
        wardScope: tplForm.wardScope.trim() || '*',
        sortNo: tplForm.sortNo,
        enabled: tplForm.enabled,
      }
      if (editingTpl.value) {
        await updateCareTpl(editingTpl.value, payload)
        if (itemsContext.code === editingTpl.value) itemsContext.name = payload.name
        message.success('已更新')
      } else {
        const code = tplForm.code.trim()
        await createCareTpl({ ...payload, code })
        message.success('已创建')
      }
      showTpl.value = false
      await loadTpls()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '保存失败')
      return false
    } finally {
      savingTpl.value = false
    }
    return false
  }
  
  async function toggleTpl(row: CareTplRow) {
    try {
      await updateCareTplStatus(row.code, row.enabled === 1 ? 0 : 1)
      await loadTpls()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '更新失败')
    }
  }
  
  async function removeTpl(row: CareTplRow) {
    try {
      await deleteCareTpl(row.code)
      if (itemsContext.code === row.code) {
        itemsContext.code = ''
        itemsContext.name = ''
        void loadItems()
      }
      message.success('已删除')
      await loadTpls()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '删除失败')
    }
  }
  
  function openCreateItem() {
    if (!itemsContext.code) return
    editingItemId.value = null
    Object.assign(itemForm, blankItemForm())
    showItem.value = true
  }
  
  function openEditItem(row: CareTplItemRow) {
    editingItemId.value = row.id
    const mode = freqModeOf(row.freq)
    const execType = (row.execType || 'patrol').trim() || 'patrol'
    const lim = row.execLimit
    let execLimitMode: 'default' | 'once' | 'custom' = 'default'
    let execLimitCustom = 2
    if (lim == null || lim === -1) execLimitMode = 'default'
    else if (lim === 1) execLimitMode = 'once'
    else {
      execLimitMode = 'custom'
      execLimitCustom = lim
    }
    const req = (row.evidenceReqs || [])[0]
    const evidenceKinds: string[] = []
    if (req?.requireNote) evidenceKinds.push('note')
    if (req?.requirePhoto) evidenceKinds.push('photo')
    if (req?.requireVideo) evidenceKinds.push('video')
    if (req?.requireFile) evidenceKinds.push('file')
    const knownExpects = new Set(scanStepOptions.map((o) => o.value))
    const scanExpects = (row.beforeComplete || [])
      .map((s) => (s.expect || '').trim())
      .filter((e) => knownExpects.has(e))
    Object.assign(itemForm, {
      itemCode: row.itemCode,
      itemName: row.itemName,
      execType,
      execRef: row.execRef ?? '',
      execAction: row.execAction ?? (execType === 'risk_tag' ? 'set' : ''),
      autoExec: row.autoExec === 1,
      freqMode: mode,
      freq: mode === 'INTERVAL' ? (row.freq ?? '') : 'q2h',
      execLimitMode,
      execLimitCustom,
      evidenceKinds,
      evidenceName: (req?.name || '').trim() || '落实说明',
      scanExpects,
      sortNo: row.sortNo,
      enabled: row.enabled,
    })
    showItem.value = true
  }
  
  async function saveItem() {
    if (!itemsContext.code) return false
    try {
      await itemFormRef.value?.validate()
    } catch {
      return false
    }
    savingItem.value = true
    try {
      const execType = itemForm.execType.trim() || 'patrol'
      let execLimit: number | null = null
      if (execType === 'patrol' && itemForm.freqMode === 'INTERVAL') {
        if (itemForm.execLimitMode === 'default') {
          execLimit = -1
        } else if (itemForm.execLimitMode === 'once') {
          execLimit = 1
        } else {
          const custom = Number(itemForm.execLimitCustom)
          if (!Number.isInteger(custom) || custom < 1) {
            throw new Error('生成次数须为 -1 或大于等于 1 的整数')
          }
          execLimit = custom
        }
      }
      const kinds = itemForm.evidenceKinds
      const evidenceReqs =
        kinds.length === 0
          ? []
          : [
              {
                name: itemForm.evidenceName.trim() || '落实说明',
                requireNote: kinds.includes('note'),
                requirePhoto: kinds.includes('photo'),
                requireVideo: kinds.includes('video'),
                requireFile: kinds.includes('file'),
              },
            ]
      const beforeComplete =
        execType === 'patrol'
          ? itemForm.scanExpects
              .map((expect) => {
                const opt = scanStepOptions.find((o) => o.value === expect)
                if (!opt) return null
                return {
                  op: 'scan',
                  label: opt.stepLabel,
                  expect: opt.value,
                  scope: 'patient',
                }
              })
              .filter((s): s is NonNullable<typeof s> => !!s)
          : []
      const payload = {
        itemCode: itemForm.itemCode.trim(),
        itemName: itemForm.itemName.trim(),
        execType,
        execRef: itemForm.execRef.trim() || null,
        execAction:
          execType === 'risk_tag'
            ? itemForm.execAction.trim() || 'set'
            : execType === 'sheet'
              ? itemForm.execAction.trim() || null
              : null,
        autoExec: itemForm.autoExec ? 1 : 0,
        freq:
          execType === 'patrol'
            ? itemForm.freqMode === 'INTERVAL'
              ? itemForm.freq.trim()
              : itemForm.freqMode
            : null,
        execLimit,
        evidenceReqs,
        beforeComplete,
        sortNo: itemForm.sortNo,
        enabled: itemForm.enabled,
      }
      if (editingItemId.value) {
        await updateCareTplItem(itemsContext.code, editingItemId.value, payload)
      } else {
        await createCareTplItem(itemsContext.code, payload)
      }
      showItem.value = false
      message.success('已保存')
      await loadItems()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '保存失败')
      return false
    } finally {
      savingItem.value = false
    }
    return false
  }
  
  async function removeItem(row: CareTplItemRow) {
    if (!itemsContext.code) return
    try {
      await deleteCareTplItem(itemsContext.code, row.id)
      message.success('已删除')
      await loadItems()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '删除失败')
    }
  }
  
  const tplColumns = computed<DataTableColumns<CareTplRow>>(() => [
    { title: '编码', key: 'code', width: 140 },
    { title: '名称', key: 'name', minWidth: 140 },
    { title: '备注', key: 'memo', minWidth: 120, render: (row) => dash(row.memo) },
    {
      title: '状态',
      key: 'enabled',
      width: 80,
      render: (row) =>
        h(
          NTag,
          { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
          () => (row.enabled === 1 ? '启用' : '停用'),
        ),
    },
    { title: '排序', key: 'sortNo', width: 70 },
    {
      title: '操作',
      key: 'actions',
      width: 280,
      render: (row) =>
        h(NSpace, { size: 8 }, () => [
          h(
            NButton,
            {
              size: 'small',
              quaternary: true,
              type: 'primary',
              onClick: () => goManageItems(row),
            },
            () => '管理措施',
          ),
          h(
            NButton,
            { size: 'small', quaternary: true, type: 'primary', onClick: () => openEditTpl(row) },
            () => '编辑',
          ),
          row.enabled === 1
            ? h(
                NPopconfirm,
                { onPositiveClick: () => toggleTpl(row) },
                {
                  trigger: () =>
                    h(NButton, { size: 'small', quaternary: true, type: 'warning' }, () => '停用'),
                  default: () => `确认停用「${row.name}」？`,
                },
              )
            : h(
                NButton,
                {
                  size: 'small',
                  quaternary: true,
                  type: 'success',
                  onClick: () => toggleTpl(row),
                },
                () => '启用',
              ),
          h(ConfirmDeleteButton, {
            content: `确认删除模板「${row.name}」？`,
            onConfirm: () => removeTpl(row),
          }),
        ]),
    },
  ])
  
  const itemColumns = computed<DataTableColumns<CareTplItemRow>>(() => [
    { title: '措施编码', key: 'itemCode', width: 140 },
    { title: '名称', key: 'itemName', minWidth: 140 },
    {
      title: '类型',
      key: 'execType',
      width: 100,
      render: (row) => row.execType || 'patrol',
    },
    {
      title: '参数',
      key: 'execRef',
      width: 140,
      render: (row) => {
        const ref = (row.execRef || '').trim()
        const act = (row.execAction || '').trim()
        if (!ref && !act) return '—'
        return act ? `${ref || '—'} / ${act}` : ref
      },
    },
    {
      title: '频次',
      key: 'freq',
      width: 100,
      render: (row) => (row.execType === 'patrol' || !row.execType ? freqLabel(row.freq) : '—'),
    },
    {
      title: '默认执行',
      key: 'autoExec',
      width: 90,
      render: (row) =>
        h(
          NTag,
          { size: 'small', type: row.autoExec === 1 ? 'info' : 'default', bordered: false },
          () => (row.autoExec === 1 ? '是' : '否'),
        ),
    },
    {
      title: '次数上限',
      key: 'execLimit',
      width: 100,
      render: (row) => execLimitLabel(row),
    },
    {
      title: '证据',
      key: 'evidenceReqs',
      width: 110,
      render: (row) => evidenceLabel(row),
    },
    {
      title: '前置扫码',
      key: 'beforeComplete',
      width: 110,
      render: (row) => beforeCompleteLabel(row),
    },
    {
      title: '状态',
      key: 'enabled',
      width: 80,
      render: (row) =>
        h(
          NTag,
          { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
          () => (row.enabled === 1 ? '启用' : '停用'),
        ),
    },
    { title: '排序', key: 'sortNo', width: 70 },
    {
      title: '操作',
      key: 'actions',
      width: 140,
      render: (row) =>
        h(NSpace, { size: 8 }, () => [
          h(
            NButton,
            { size: 'small', quaternary: true, type: 'primary', onClick: () => openEditItem(row) },
            () => '编辑',
          ),
          h(ConfirmDeleteButton, {
            content: `确认删除措施「${row.itemName}」？`,
            onConfirm: () => removeItem(row),
          }),
        ]),
    },
  ])
  
  onMounted(() => {
    void loadTpls()
    void loadRiskTagOptions()
  })

  return {
    activeTab,
    uiNotice: message,
    loading,
    itemLoading,
    tplError,
    itemError,
    rows,
    items,
    itemsContext,
    hasSelectedTpl,
    tplSelectOptions,
    execTypeOptions,
    freqModeOptions,
    execLimitModeOptions,
    evidenceKindOptions,
    scanStepOptions,
    riskActionOptions,
    sheetActionOptions,
    riskTagOptions,
    showTpl,
    savingTpl,
    editingTpl,
    tplFormRef,
    tplForm,
    tplRules,
    showItem,
    savingItem,
    editingItemId,
    itemFormRef,
    itemForm,
    itemRules,
    tplColumns,
    itemColumns,
    loadTpls,
    loadItems,
    onTabChange,
    onTplSelectChange,
    openCreateTpl,
    openCreateItem,
    saveTpl,
    saveItem,
  }
}

