/**
 * 计划分组分页（业务：批次变多后按页展示，筛选变化自动回第一页）。
 */
import { computed, ref, watch, type Ref } from 'vue'
import type { PlanGroup } from './planGroups'

export function usePlanPaging(groups: Ref<PlanGroup[]>) {
  const planGroupPage = ref(1)
  const planGroupPageSize = ref(10)

  const pagedPlanGroups = computed(() => {
    const start = (planGroupPage.value - 1) * planGroupPageSize.value
    return groups.value.slice(start, start + planGroupPageSize.value)
  })

  watch(groups, () => {
    planGroupPage.value = 1
  })

  return { planGroupPage, planGroupPageSize, pagedPlanGroups }
}
