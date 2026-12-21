/**
 * 文书模板的新建 / 编辑 / 启停 / 删除：表单状态、extProperties 读写与提交校验。
 * 列表刷新由 deps.reload 负责；删除后如需联动 Tab2（当前选中项）由 deps.onDeleted 处理。
 */
import { reactive, ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import {
  createSheet,
  deleteSheet,
  getSheetConfig,
  updateSheet,
  updateSheetStatus,
} from '../../api/sheet'
import type { CreateSheetPayload, SheetSummary, UpdateSheetPayload } from '../../api/sheet'
import { flagOn, parseExtJson } from './sheetExt'

export interface SheetFormDeps {
  /** 表单实例（模板 ref 绑定在页面，validate 由本模块调用） */
  formRef: Ref<FormInst | null>
  /** 保存/删除成功后刷新列表 */
  reload: () => void
  /** 删除成功后联动其他 Tab（如当前选中的文书被删） */
  onDeleted?: (code: string) => void | Promise<void>
}

export function useSheetForm(deps: SheetFormDeps) {
  const message = useMessage()

  const showSheetForm = ref(false)
  const sheetSaving = ref(false)
  const editingSheet = ref<{ code: string } | null>(null)

  const sheetForm = reactive({
    code: '',
    name: '',
    category: '',
    sortOrder: 0,
    tags: '',
    /**
     * 写入 sheet.extProperties.HideUnderlineInPreview；
     * 默认 true（隐藏）。仅当为 false 时落库 0。
     */
    hideUnderlineInPreview: true,
    /** 记录可见：勾选后护理记录页才可查询该文书 */
    recordVisible: false,
    /** 评估隐藏：勾选后评估目录与评估历史不展示 */
    assessHidden: false,
  })

  const sheetRules: FormRules = {
    code: { required: true, message: '请输入文书编码', trigger: ['blur', 'input'] },
    name: { required: true, message: '请输入文书名称', trigger: ['blur', 'input'] },
    category: { required: true, message: '请选择文书分类', trigger: ['blur', 'change'] },
  }

  function readSheetExt(raw: string): void {
    const ext = parseExtJson(raw)
    // 与 core toFlag(..., 1) 一致：缺省 true；显式 0/false/'0' 为关
    const hideUl = ext.HideUnderlineInPreview
    if (hideUl === undefined || hideUl === null || hideUl === '') {
      sheetForm.hideUnderlineInPreview = true
    } else {
      sheetForm.hideUnderlineInPreview = flagOn(hideUl)
    }
  }

  function openCreateSheet() {
    editingSheet.value = null
    sheetForm.code = ''
    sheetForm.name = ''
    sheetForm.category = ''
    sheetForm.sortOrder = 0
    sheetForm.tags = ''
    sheetForm.hideUnderlineInPreview = true
    sheetForm.recordVisible = false
    sheetForm.assessHidden = false
    showSheetForm.value = true
  }

  async function openEditSheet(row: SheetSummary) {
    try {
      const cfg = await getSheetConfig(row.code)
      editingSheet.value = { code: row.code }
      sheetForm.code = row.code
      sheetForm.name = row.name
      sheetForm.category = row.category || ''
      sheetForm.sortOrder = row.sortOrder
      sheetForm.tags = row.tags || ''
      sheetForm.recordVisible = cfg.recordVisible === 1
      sheetForm.assessHidden = cfg.assessHidden === 1
      readSheetExt(JSON.stringify(cfg.extProperties ?? {}))
      showSheetForm.value = true
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载失败')
    }
  }

  function buildSheetMeta(): UpdateSheetPayload {
    const ext: Record<string, unknown> = {}
    // 默认 true 不落库；仅关闭时写 0
    if (!sheetForm.hideUnderlineInPreview) ext.HideUnderlineInPreview = 0
    const extKeys = Object.keys(ext)
    return {
      name: sheetForm.name.trim(),
      category: (sheetForm.category || '').trim() || null, // 后端必填；表单 rules 已拦空
      sortOrder: sheetForm.sortOrder ?? 0,
      tags: sheetForm.tags.trim() || null,
      recordVisible: sheetForm.recordVisible ? 1 : 0,
      assessHidden: sheetForm.assessHidden ? 1 : 0,
      extProperties: extKeys.length > 0 ? JSON.stringify(ext) : null,
    }
  }

  async function submitSheet(): Promise<boolean> {
    try {
      await deps.formRef.value?.validate()
    } catch {
      message.warning('请完善表单后再保存')
      return false
    }
    sheetSaving.value = true
    try {
      if (editingSheet.value == null) {
        const payload: CreateSheetPayload = {
          code: sheetForm.code.trim(),
          ...buildSheetMeta(),
        }
        await createSheet(payload)
        message.success('文书已创建')
      } else {
        await updateSheet(editingSheet.value.code, buildSheetMeta())
        message.success('文书已更新')
      }
      showSheetForm.value = false
      deps.reload()
      return true
    } catch (error) {
      message.error(error instanceof Error ? error.message : '保存失败')
      return false
    } finally {
      sheetSaving.value = false
    }
  }

  async function toggleSheetStatus(row: SheetSummary) {
    const next = row.enabled === 1 ? 0 : 1
    try {
      await updateSheetStatus(row.code, next)
      message.success(next === 1 ? '已启用' : '已停用')
      deps.reload()
    } catch (error) {
      message.error(error instanceof Error ? error.message : '操作失败')
    }
  }

  async function removeSheet(row: SheetSummary) {
    try {
      await deleteSheet(row.code)
      message.success('已删除')
      deps.reload()
      await deps.onDeleted?.(row.code)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '删除失败')
    }
  }

  return {
    showSheetForm,
    sheetSaving,
    editingSheet,
    sheetForm,
    sheetRules,
    openCreateSheet,
    openEditSheet,
    submitSheet,
    toggleSheetStatus,
    removeSheet,
  }
}

/** 供页面在模板/列表中复用的表单状态类型 */
export type SheetFormState = ReturnType<typeof useSheetForm>
export type SheetFormRef = Ref<FormInst | null>
