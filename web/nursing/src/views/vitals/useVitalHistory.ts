/**
 * 体征/日项目录入历史弹窗 + 当前选中档位的「最后更新」审计。
 */
import { computed, ref, watch, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { fetchVitalGroups, type VitalGroup, type VitalGroupKind } from '../../api/vitals'
import { formatLastUpdateTime } from './format'

export function useVitalHistory(opts: {
  cureNo: Ref<string>
  selectedDate: Ref<string | null>
  selectedHour: Ref<number | null>
  entryTab: Ref<'vitals' | 'day'>
  slotGroupCount: Ref<number>
  dayGroupCount: Ref<number>
}) {
  const message = useMessage()
  const historyOpen = ref(false)
  const historyKind = ref<VitalGroupKind>('SLOT')
  const historyGroups = ref<VitalGroup[]>([])
  const historyLoading = ref(false)
  /** 打开弹窗时锁定的查询日，避免切换日期后标题对不上列表 */
  const historyQueryDate = ref('')

  const historyTitle = computed(() => {
    const d = historyQueryDate.value || opts.selectedDate.value
    if (!d) return '录入记录'
    if (historyKind.value === 'DAY') return `日项目录入 · ${d}`
    return `体征录入 · ${d}（全天各时点）`
  })

  const historyEmptyText = computed(() => {
    const d = historyQueryDate.value || opts.selectedDate.value
    if (!d) return '暂无录入记录'
    if (historyKind.value === 'DAY') return `${d} 暂无日项目录入`
    return `${d} 暂无体征录入`
  })

  /** 当前选中时点/日的最近写入（非整周；无数据则空） */
  const selectionAudit = ref<{ name: string; time: string } | null>(null)
  let selectionAuditSeq = 0

  const lastUpdateHint = computed(() => {
    const a = selectionAudit.value
    if (!a) return ''
    const name = a.name.trim()
    const time = formatLastUpdateTime(a.time)
    if (!name && !time) return ''
    if (name && time) return `最后更新：${name} · ${time}`
    if (name) return `最后更新：${name}`
    return `最后更新：${time}`
  })

  async function refreshSelectionAudit() {
    const seq = ++selectionAuditSeq
    selectionAudit.value = null
    if (!opts.cureNo.value || !opts.selectedDate.value) return

    const dayTab = opts.entryTab.value === 'day'
    if (dayTab) {
      if (opts.dayGroupCount.value < 1) return
    } else {
      if (opts.selectedHour.value == null || opts.slotGroupCount.value < 1) return
    }

    try {
      const groups = await fetchVitalGroups({
        cureNo: opts.cureNo.value,
        kind: dayTab ? 'DAY' : 'SLOT',
        date: opts.selectedDate.value,
        hour: dayTab ? null : opts.selectedHour.value,
      })
      if (seq !== selectionAuditSeq) return
      const latest = groups.find((g) => g.latest) ?? groups[0]
      if (!latest) return
      selectionAudit.value = {
        name: (latest.createName ?? '').trim(),
        time: (latest.recordTime || '').trim(),
      }
    } catch {
      if (seq === selectionAuditSeq) selectionAudit.value = null
    }
  }

  async function openHistory(kind: VitalGroupKind) {
    if (!opts.cureNo.value || !opts.selectedDate.value) {
      message.warning('请先选择日期')
      return
    }
    historyKind.value = kind
    historyQueryDate.value = opts.selectedDate.value
    historyOpen.value = true
    historyLoading.value = true
    historyGroups.value = []
    try {
      historyGroups.value = await fetchVitalGroups({
        cureNo: opts.cureNo.value,
        kind,
        date: opts.selectedDate.value,
        hour: null,
      })
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载录入记录失败')
    } finally {
      historyLoading.value = false
    }
  }

  watch(
    [
      opts.selectedDate,
      opts.selectedHour,
      opts.entryTab,
      opts.slotGroupCount,
      opts.dayGroupCount,
    ],
    () => {
      void refreshSelectionAudit()
    },
  )

  return {
    historyOpen,
    historyKind,
    historyGroups,
    historyLoading,
    historyQueryDate,
    historyTitle,
    historyEmptyText,
    lastUpdateHint,
    openHistory,
  }
}
