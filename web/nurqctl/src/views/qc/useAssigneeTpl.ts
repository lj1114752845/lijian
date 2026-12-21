/**
 * 执行人模板（业务：给一批病区预设同一组检查人，开计划时一键套用）。
 * 这里只管模板清单与「保存/管理」弹窗的开关状态；套用逻辑在计划表单里。
 */
import { computed, ref } from 'vue'
import type { SelectOption } from 'naive-ui'
import { listCheckAssigneeTpls } from '../../api/check'
import type { QcCheckAssigneeTpl } from '../../api/check'

export function useAssigneeTpl() {
  const tpls = ref<QcCheckAssigneeTpl[]>([])
  /** 计划表单当前套用的模板 id */
  const applyTplId = ref<number | null>(null)
  const saveTplModal = ref(false)
  const saveTplName = ref('')
  const saveTplRemark = ref('')
  const savingTpl = ref(false)
  const manageTplModal = ref(false)

  const tplOptions = computed<SelectOption[]>(() =>
    tpls.value.map((t) => ({
      label: `${t.name}（${t.itemCount} 个病区）`,
      value: t.id,
    })),
  )

  async function loadTpls() {
    try {
      tpls.value = await listCheckAssigneeTpls()
    } catch {
      tpls.value = []
    }
  }

  return {
    tpls,
    applyTplId,
    saveTplModal,
    saveTplName,
    saveTplRemark,
    savingTpl,
    manageTplModal,
    tplOptions,
    loadTpls,
  }
}
