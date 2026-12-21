/**
 * 新建检查计划（业务：选定检查表与计划日，为一批病区各指定一名执行人，一次下发成组计划）。
 * 含执行人模板的套用/保存/管理——模板只是表单行的快捷填充，故与表单同属一条业务线。
 */
import { reactive, ref, type Ref } from 'vue'
import { useRouter } from 'vue-router'
import { useDialog, useMessage, type SelectOption } from 'naive-ui'
import {
  createCheckAssigneeTpl,
  createCheckPlan,
  deleteCheckAssigneeTpl,
  getCheckAssigneeTpl,
  type QcCheckAssigneeTpl,
} from '../../api/check'
import { ApiError } from '../../api/http'
import { listUserLookups } from '../../api/lookup'
import { buildAssigneeOptions } from '../../utils/assigneeOptions'
import { todayYmd } from '../../utils/date'
import type { useAssigneeTpl } from './useAssigneeTpl'

export interface PlanTargetRow {
  key: number
  wardCode: string | null
  assigneeEmpNo: string | null
  userOptions: SelectOption[]
}

export interface PlanFormDeps {
  checklistOptions: Ref<SelectOption[]>
  wardOptions: Ref<SelectOption[]>
  checkAssigneeRoles: Ref<string[]>
  tpl: ReturnType<typeof useAssigneeTpl>
  loadPlans: () => Promise<void> | void
}

export function usePlanForm(deps: PlanFormDeps) {
  const message = useMessage()
  const dialog = useDialog()
  const router = useRouter()

  const planModal = ref(false)
  const saving = ref(false)
  let targetKeySeq = 1
  const planForm = reactive({
    checklistId: null as number | null,
    title: '',
    plannedDate: null as string | null,
    remark: '',
    targets: [] as PlanTargetRow[],
  })

  function newTargetRow(
    wardCode: string | null = null,
    assigneeEmpNo: string | null = null,
  ): PlanTargetRow {
    return {
      key: targetKeySeq++,
      wardCode,
      assigneeEmpNo,
      userOptions: [],
    }
  }

  function openCreatePlan() {
    planForm.checklistId = deps.checklistOptions.value[0]?.value as number | null
    planForm.title = ''
    planForm.plannedDate = todayYmd()
    planForm.remark = ''
    planForm.targets = [newTargetRow()]
    deps.tpl.applyTplId.value = null
    planModal.value = true
  }

  function addTargetRow() {
    planForm.targets.push(newTargetRow())
  }

  function removeTargetRow(key: number) {
    if (planForm.targets.length <= 1) {
      message.warning('至少保留一行')
      return
    }
    planForm.targets = planForm.targets.filter((r) => r.key !== key)
  }

  async function onTargetWardChange(row: PlanTargetRow, code: string | null) {
    row.wardCode = code
    row.assigneeEmpNo = null
    await loadUsersForRow(row, code)
  }

  async function loadUsersForRow(row: PlanTargetRow, wardCode?: string | null) {
    try {
      const users = await listUserLookups(wardCode)
      row.userOptions = buildAssigneeOptions(users, deps.checkAssigneeRoles.value, {
        keepEmpNo: row.assigneeEmpNo,
        labelStyle: 'nameRole',
      })
    } catch {
      row.userOptions = []
    }
  }

  function usedWardCodes(exceptKey?: number): Set<string> {
    const set = new Set<string>()
    for (const r of planForm.targets) {
      if (exceptKey != null && r.key === exceptKey) continue
      if (r.wardCode) set.add(r.wardCode)
    }
    return set
  }

  function wardOptionsForRow(row: PlanTargetRow): SelectOption[] {
    const used = usedWardCodes(row.key)
    return deps.wardOptions.value.filter(
      (o) => !used.has(String(o.value)) || o.value === row.wardCode,
    )
  }

  function resolveTargetsPayload() {
    const out: Array<{ wardCode: string; assigneeEmpNo: string; assigneeName: string }> = []
    const seen = new Set<string>()
    for (const r of planForm.targets) {
      const ward = r.wardCode?.trim()
      const emp = r.assigneeEmpNo?.trim()
      if (!ward) {
        message.warning('请为每一行选择病区')
        return null
      }
      if (!emp) {
        message.warning('请为每个病区指定执行人')
        return null
      }
      if (seen.has(ward)) {
        message.warning(`病区重复：${ward}`)
        return null
      }
      seen.add(ward)
      const opt = r.userOptions.find((o) => o.value === emp)
      out.push({
        wardCode: ward,
        assigneeEmpNo: emp,
        assigneeName: String(
          (opt as SelectOption & { name?: string })?.name || opt?.label || emp,
        ),
      })
    }
    if (out.length === 0) {
      message.warning('请至少添加一个病区执行人')
      return null
    }
    return out
  }

  async function submitPlan() {
    if (!planForm.checklistId) {
      message.warning('请选择检查表')
      return
    }
    if (!planForm.title.trim()) {
      message.warning('请填写计划标题')
      return
    }
    if (!planForm.plannedDate) {
      message.warning('请选择计划日')
      return
    }
    const targets = resolveTargetsPayload()
    if (!targets) return
    saving.value = true
    try {
      const result = await createCheckPlan({
        checklistId: planForm.checklistId,
        title: planForm.title.trim(),
        plannedDate: planForm.plannedDate,
        targets,
        remark: planForm.remark.trim() || null,
      })
      message.success(
        result.planIds.length > 1
          ? `已下发检查组 ${result.batchNo}（${result.planIds.length} 个病区）`
          : '计划已创建',
      )
      planModal.value = false
      await deps.loadPlans()
      if (result.planIds.length === 1) {
        void router.push(`/check/plans/${result.planIds[0]}`)
      }
    } catch (e) {
      message.error(
        e instanceof ApiError ? e.message : e instanceof Error ? e.message : '创建失败',
      )
    } finally {
      saving.value = false
    }
  }

  async function onApplyTpl(id: number | null) {
    deps.tpl.applyTplId.value = id
    if (id == null) return
    try {
      const tpl = await getCheckAssigneeTpl(id)
      const items = tpl.items || []
      if (items.length === 0) {
        message.warning('该模板没有明细')
        return
      }
      const wardCodes = [
        ...new Set(
          items
            .map((item) => (item.wardCode ?? '').trim())
            .filter((code) => code.length > 0),
        ),
      ]
      const usersByWard = new Map<string, Awaited<ReturnType<typeof listUserLookups>>>()
      await Promise.all(
        wardCodes.map(async (code) => {
          try {
            usersByWard.set(code, await listUserLookups(code))
          } catch {
            usersByWard.set(code, [])
          }
        }),
      )
      const rows: PlanTargetRow[] = items.map((item) => {
        const row = newTargetRow(item.wardCode, item.assigneeEmpNo)
        const code = (item.wardCode ?? '').trim()
        const users = code ? (usersByWard.get(code) ?? []) : []
        row.userOptions = buildAssigneeOptions(users, deps.checkAssigneeRoles.value, {
          keepEmpNo: row.assigneeEmpNo,
          labelStyle: 'nameRole',
        })
        if (!row.userOptions.some((o) => o.value === item.assigneeEmpNo)) {
          row.userOptions = [
            {
              label: item.assigneeName,
              value: item.assigneeEmpNo,
              name: item.assigneeName,
            },
            ...row.userOptions,
          ]
        }
        return row
      })
      planForm.targets = rows
      message.success(`已套用「${tpl.name}」`)
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '套用模板失败')
    }
  }

  function openSaveTpl() {
    const targets = resolveTargetsPayload()
    if (!targets) return
    deps.tpl.saveTplName.value = ''
    deps.tpl.saveTplRemark.value = ''
    deps.tpl.saveTplModal.value = true
  }

  async function submitSaveTpl() {
    const name = deps.tpl.saveTplName.value.trim()
    if (!name) {
      message.warning('请填写模板名称')
      return
    }
    const targets = resolveTargetsPayload()
    if (!targets) return
    deps.tpl.savingTpl.value = true
    try {
      await createCheckAssigneeTpl({
        name,
        remark: deps.tpl.saveTplRemark.value.trim() || null,
        items: targets.map((t, i) => ({ ...t, sortOrder: (i + 1) * 10 })),
      })
      message.success('模板已保存')
      deps.tpl.saveTplModal.value = false
      await deps.tpl.loadTpls()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '保存模板失败')
    } finally {
      deps.tpl.savingTpl.value = false
    }
  }

  async function openManageTpl() {
    await deps.tpl.loadTpls()
    deps.tpl.manageTplModal.value = true
  }

  function onDeleteTpl(row: QcCheckAssigneeTpl) {
    dialog.warning({
      title: '删除模板',
      content: `确认删除「${row.name}」？`,
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: async () => {
        try {
          await deleteCheckAssigneeTpl(row.id)
          message.success('已删除')
          if (deps.tpl.applyTplId.value === row.id) deps.tpl.applyTplId.value = null
          await deps.tpl.loadTpls()
        } catch (e) {
          message.error(e instanceof ApiError ? e.message : '删除失败')
        }
      },
    })
  }

  return {
    planModal,
    saving,
    planForm,
    openCreatePlan,
    addTargetRow,
    removeTargetRow,
    onTargetWardChange,
    wardOptionsForRow,
    submitPlan,
    onApplyTpl,
    openSaveTpl,
    submitSaveTpl,
    openManageTpl,
    onDeleteTpl,
  }
}
