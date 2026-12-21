/**
 * 文书项的「静态选项」抽屉：列表 + 新增/编辑弹窗 + 删除。
 * 所属文书由页面通过 sheetCode() 提供；增删后回调 reloadItems 让项列表刷新选项数。
 */
import { computed, h, reactive, ref, type Ref } from 'vue'
import {
  NButton,
  NPopconfirm,
  NSpace,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules } from 'naive-ui'
import {
  createSheetOption,
  deleteSheetOption,
  listSheetOptions,
  updateSheetOption,
} from '../../api/sheet'
import type { SheetItem, SheetItemOption, UpsertOptionPayload } from '../../api/sheet'
import { formatPersonName } from '../../utils/format'

export interface SheetItemOptionsDeps {
  /** 选项表单实例（模板 ref 绑定在页面） */
  formRef: Ref<FormInst | null>
  /** 当前选中文书编码 */
  sheetCode: () => string
  /** 选项增删后刷新文书项列表（选项数列） */
  reloadItems: () => void
}

export function useSheetItemOptions(deps: SheetItemOptionsDeps) {
  const message = useMessage()

  const showOptionsDrawer = ref(false)
  const optionsLoading = ref(false)
  const options = ref<SheetItemOption[]>([])
  const optionsContext = reactive({
    itemCode: '',
    itemCaption: '',
  })

  function formatPerson(name: string | null) {
    return formatPersonName(name)
  }

  async function openOptionsDrawer(row: SheetItem) {
    if (!row.staticOptionsAllowed) {
      message.warning('该文书项不支持静态选项')
      return
    }
    optionsContext.itemCode = row.code
    optionsContext.itemCaption = row.caption
    showOptionsDrawer.value = true
    await loadOptions()
  }

  async function loadOptions() {
    optionsLoading.value = true
    try {
      options.value = await listSheetOptions(deps.sheetCode(), optionsContext.itemCode)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载选项失败')
      options.value = []
    } finally {
      optionsLoading.value = false
    }
  }

  const optionColumns = computed<DataTableColumns<SheetItemOption>>(() => [
    { title: '编码', key: 'value', width: 120 },
    { title: '显示名', key: 'text', ellipsis: { tooltip: true } },
    {
      title: '父节点',
      key: 'parent',
      width: 100,
      render: (row) => row.parent || '—',
    },
    { title: '排序', key: 'sortOrder', width: 70 },
    {
      title: '默认',
      key: 'isDefault',
      width: 70,
      render: (row) => (row.isDefault === 1 ? '是' : '—'),
    },
    {
      title: '加权分',
      key: 'weightedScore',
      width: 80,
    },
    {
      title: '创建人',
      key: 'createName',
      width: 90,
      render: (row) => formatPerson(row.createName),
    },
    {
      title: '更新人',
      key: 'updateName',
      width: 90,
      render: (row) => formatPerson(row.updateName),
    },
    {
      title: '操作',
      key: 'actions',
      width: 140,
      render(row) {
        return h(NSpace, { size: 8 }, () => [
          h(
            NButton,
            { size: 'small', quaternary: true, type: 'primary', onClick: () => openEditOption(row) },
            () => '编辑',
          ),
          h(
            NPopconfirm,
            { onPositiveClick: () => removeOption(row) },
            {
              trigger: () =>
                h(NButton, { size: 'small', quaternary: true, type: 'error' }, () => '删除'),
              default: () => `确认删除选项 ${row.text}？`,
            },
          ),
        ])
      },
    },
  ])

  async function removeOption(row: SheetItemOption) {
    try {
      await deleteSheetOption(row.id)
      message.success('选项已删除')
      await loadOptions()
      deps.reloadItems()
    } catch (error) {
      message.error(error instanceof Error ? error.message : '删除失败')
    }
  }

  const showOptionForm = ref(false)
  const optionSaving = ref(false)
  const editingOptionId = ref<number | null>(null)
  const optionForm = reactive({
    value: '',
    text: '',
    parent: '',
    sortOrder: 0,
    isDefault: false,
    weightedScore: 0,
    allowAdditional: false,
  })

  const optionRules: FormRules = {
    value: { required: true, message: '请输入选项编码', trigger: ['blur', 'input'] },
    text: { required: true, message: '请输入显示名', trigger: ['blur', 'input'] },
  }

  function openCreateOption() {
    editingOptionId.value = null
    optionForm.value = ''
    optionForm.text = ''
    optionForm.parent = ''
    optionForm.sortOrder = options.value.reduce((m, o) => Math.max(m, o.sortOrder), 0) + 10
    optionForm.isDefault = false
    optionForm.weightedScore = 0
    optionForm.allowAdditional = false
    showOptionForm.value = true
  }

  function openEditOption(row: SheetItemOption) {
    editingOptionId.value = row.id
    optionForm.value = row.value
    optionForm.text = row.text
    optionForm.parent = row.parent || ''
    optionForm.sortOrder = row.sortOrder
    optionForm.isDefault = row.isDefault === 1
    optionForm.weightedScore = Number(row.weightedScore)
    optionForm.allowAdditional = row.allowAdditional === 1
    showOptionForm.value = true
  }

  function buildOptionPayload(): UpsertOptionPayload {
    return {
      value: optionForm.value.trim(),
      text: optionForm.text.trim(),
      parent: optionForm.parent.trim() || null,
      sortOrder: optionForm.sortOrder ?? 0,
      isDefault: optionForm.isDefault ? 1 : 0,
      weightedScore: optionForm.weightedScore ?? 0,
      allowAdditional: optionForm.allowAdditional ? 1 : 0,
      extProperties: null,
    }
  }

  async function submitOption(): Promise<boolean> {
    try {
      await deps.formRef.value?.validate()
    } catch {
      message.warning('请完善表单后再保存')
      return false
    }
    optionSaving.value = true
    const payload = buildOptionPayload()
    try {
      if (editingOptionId.value == null) {
        await createSheetOption(deps.sheetCode(), optionsContext.itemCode, payload)
        message.success('选项已创建')
      } else {
        await updateSheetOption(editingOptionId.value, payload)
        message.success('选项已更新')
      }
      showOptionForm.value = false
      await loadOptions()
      deps.reloadItems()
      return true
    } catch (error) {
      message.error(error instanceof Error ? error.message : '保存失败')
      return false
    } finally {
      optionSaving.value = false
    }
  }

  return {
    showOptionsDrawer,
    optionsLoading,
    options,
    optionsContext,
    optionColumns,
    showOptionForm,
    optionSaving,
    editingOptionId,
    optionForm,
    optionRules,
    openOptionsDrawer,
    loadOptions,
    removeOption,
    openCreateOption,
    openEditOption,
    submitOption,
  }
}
