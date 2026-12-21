/**
 * 检查表抽屉（业务：新建/编辑一份检查表）。
 * null 关闭；'new' 新建；数字为编辑已有检查表 id。保存后关闭并刷新列表。
 */
import { computed, ref, type Ref } from 'vue'

export interface ChecklistDrawerDeps {
  tab: Ref<'plans' | 'checklists'>
  loadChecklists: () => Promise<void> | void
}

export function useChecklistDrawer(deps: ChecklistDrawerDeps) {
  const checklistDrawer = ref<null | 'new' | number>(null)

  const checklistDrawerTitle = computed(() =>
    checklistDrawer.value === 'new' || checklistDrawer.value == null
      ? '新建检查表'
      : '编辑检查表',
  )

  const checklistEditId = computed(() =>
    typeof checklistDrawer.value === 'number' ? checklistDrawer.value : null,
  )

  function openChecklistCreate() {
    deps.tab.value = 'checklists'
    checklistDrawer.value = 'new'
  }

  function openChecklistEdit(id: number) {
    deps.tab.value = 'checklists'
    checklistDrawer.value = id
  }

  function closeChecklistDrawer() {
    checklistDrawer.value = null
  }

  async function onChecklistSaved() {
    closeChecklistDrawer()
    await deps.loadChecklists()
  }

  return {
    checklistDrawer,
    checklistDrawerTitle,
    checklistEditId,
    openChecklistCreate,
    openChecklistEdit,
    closeChecklistDrawer,
    onChecklistSaved,
  }
}
