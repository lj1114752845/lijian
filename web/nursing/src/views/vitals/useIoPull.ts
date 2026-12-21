/**
 * 体温单「从出入量记录回填」的完整交互：弹窗状态 + 拉取 + 勾选 + 汇总 + 确认写入草稿。
 * 只负责本区块，写入草稿与刷新预览通过 deps 回调交回页面。
 */
import { computed, ref, type Ref } from 'vue'
import { useDialog, useMessage } from 'naive-ui'
import { fetchIoFromSheet, type VitalIoLine } from '../../api/vitals'

export interface IoSum {
  intakeMl: number | null
  outputMl: number | null
  urineMl: number | null
  drainageMl: number | null
  stool: string | null
  stoolConflict: boolean
}

export interface IoPullDeps {
  cureNo: Ref<string>
  selectedDate: Ref<string | null>
  canSaveDay: Ref<boolean>
  editLockMessage: Ref<string>
  /** 把汇总写入日项目草稿 */
  applySum: (sum: IoSum) => void
  /** 草稿写入后刷新画布预览 */
  afterApply: () => void
}

function startOfLocalDay(d: Date): Date {
  const x = new Date(d)
  x.setHours(0, 0, 0, 0)
  return x
}

function endOfLocalDayExclusive(d: Date): Date {
  const x = startOfLocalDay(d)
  x.setDate(x.getDate() + 1)
  return x
}

function toIsoLocal(ms: number): string {
  const d = new Date(ms)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

export function useIoPull(deps: IoPullDeps) {
  const message = useMessage()
  const dialog = useDialog()

  const pullingIo = ref(false)
  const ioModalOpen = ref(false)
  /** [fromMs, toMs] 本地日界，对应半开区间查询 */
  const ioRangeMs = ref<[number, number] | null>(null)
  const ioLines = ref<VitalIoLine[]>([])
  const ioSelectedIds = ref<string[]>([])
  const ioSheetCode = ref('')
  const ioLoadError = ref('')

  const ioSelectedLines = computed(() => {
    const set = new Set(ioSelectedIds.value)
    return ioLines.value.filter((l) => set.has(l.recordId))
  })

  const ioSelectedSum = computed<IoSum>(() => {
    let intake = 0
    let output = 0
    let urine = 0
    let drainage = 0
    let hasIn = false
    let hasOut = false
    let hasUrine = false
    let hasDrain = false
    const stools: string[] = []
    for (const l of ioSelectedLines.value) {
      if (l.intakeMl != null && Number.isFinite(Number(l.intakeMl))) {
        intake += Number(l.intakeMl)
        hasIn = true
      }
      if (l.outputMl != null && Number.isFinite(Number(l.outputMl))) {
        output += Number(l.outputMl)
        hasOut = true
      }
      if (l.urineMl != null && Number.isFinite(Number(l.urineMl))) {
        urine += Number(l.urineMl)
        hasUrine = true
      }
      if (l.drainageMl != null && Number.isFinite(Number(l.drainageMl))) {
        drainage += Number(l.drainageMl)
        hasDrain = true
      }
      const s = (l.stool || '').trim()
      if (s) stools.push(s)
    }
    const uniqStool = [...new Set(stools)]
    return {
      intakeMl: hasIn ? intake : null,
      outputMl: hasOut ? output : null,
      urineMl: hasUrine ? urine : null,
      drainageMl: hasDrain ? drainage : null,
      stool: uniqStool.length ? uniqStool[uniqStool.length - 1] : null,
      stoolConflict: uniqStool.length > 1,
    }
  })

  async function loadIoList() {
    if (!deps.cureNo.value || !ioRangeMs.value) return
    pullingIo.value = true
    ioLoadError.value = ''
    try {
      const [fromMs, toMs] = ioRangeMs.value
      const list = await fetchIoFromSheet({
        cureNo: deps.cureNo.value,
        from: toIsoLocal(fromMs),
        to: toIsoLocal(toMs),
      })
      ioSheetCode.value = list.sheetCode
      ioLines.value = list.lines || []
      ioSelectedIds.value = ioLines.value.filter((l) => l.defaultSelected !== false).map((l) => l.recordId)
    } catch (e) {
      ioLines.value = []
      ioSelectedIds.value = []
      ioLoadError.value = e instanceof Error ? e.message : '加载出入量失败'
    } finally {
      pullingIo.value = false
    }
  }

  function openIoPullModal() {
    if (!deps.cureNo.value || !deps.selectedDate.value) {
      message.warning('请先选择日期')
      return
    }
    if (!deps.canSaveDay.value) {
      message.warning(deps.editLockMessage.value)
      return
    }
    const day = new Date(`${deps.selectedDate.value}T00:00:00`)
    ioRangeMs.value = [startOfLocalDay(day).getTime(), endOfLocalDayExclusive(day).getTime()]
    ioModalOpen.value = true
    void loadIoList()
  }

  function onIoRangeChange(v: [number, number] | null) {
    ioRangeMs.value = v
    if (v) void loadIoList()
  }

  function toggleIoLine(id: string, checked: boolean) {
    const set = new Set(ioSelectedIds.value)
    if (checked) set.add(id)
    else set.delete(id)
    ioSelectedIds.value = [...set]
  }

  function selectAllIo() {
    ioSelectedIds.value = ioLines.value.map((l) => l.recordId)
  }

  /** 清空勾选（模板用方法而非直接赋 ref，避免解构后赋值语义不确定） */
  function clearIoSelection() {
    ioSelectedIds.value = []
  }

  function closeIoModal() {
    ioModalOpen.value = false
  }

  async function confirmIoPull() {
    if (!ioSelectedIds.value.length) {
      message.warning('请至少勾选一条')
      return
    }
    const sum = ioSelectedSum.value
    if (sum.stoolConflict) {
      const ok = await new Promise<boolean>((resolve) => {
        dialog.warning({
          title: '大便不一致',
          content: '勾选记录的大便文案不同，将采用最后一条。仍继续？',
          positiveText: '继续写入',
          negativeText: '返回勾选',
          onPositiveClick: () => {
            resolve(true)
            return true
          },
          onNegativeClick: () => {
            resolve(false)
            return true
          },
          onClose: () => resolve(false),
        })
      })
      if (!ok) return
    }
    deps.applySum(sum)
    deps.afterApply()
    ioModalOpen.value = false
    message.success('已填入日项目，请保存')
  }

  return {
    pullingIo,
    ioModalOpen,
    ioRangeMs,
    ioLines,
    ioSelectedIds,
    ioSheetCode,
    ioLoadError,
    ioSelectedLines,
    ioSelectedSum,
    loadIoList,
    openIoPullModal,
    onIoRangeChange,
    toggleIoLine,
    selectAllIo,
    clearIoSelection,
    closeIoModal,
    confirmIoPull,
  }
}
