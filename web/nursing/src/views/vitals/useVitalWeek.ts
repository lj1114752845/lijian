/**
 * 体温单数据装配（业务：这一页体温单从哪来）：
 * 按「入院日锚定 7 天一页」加载周数据与画布版式、页码下拉与翻页、日期工具。
 * 加载完成后由页面回调做录入会话初始化（默认模式 → 选中时点 → 回填草稿），
 * 本模块不直接操作表单，避免装配逻辑与录入逻辑缠在一起。
 */
import { computed, ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { fetchVitalWeek, type TempSheetWeekDto } from '../../api/vitals'
import { fetchUiLayout } from '../../api/bedCardLayout'
import {
  createDefaultLayoutStructure,
  emptyChartData,
  parseLayoutStructure,
  weekApiToChartData,
  type ITemperatureChartData,
  type LayoutStructureNode,
} from '../../sheet/tempChartHost'
import type { BedPatient } from '../../types/bed'

export interface VitalWeekDeps {
  cureNo: Ref<string>
  /** 床头卡病人：周接口未返回入院日/首次进入时的兜底 */
  clinicalPatient: Ref<BedPatient | null>
  wardCode: Ref<string>
  /** 周数据装载完成：页面据此初始化选中日期/时点并回填草稿 */
  onLoaded: (ctx: { resetDate: boolean }) => void
}

/** 有今天选今天；否则本页最近一个未到日之前的天（未来日不可选） */
export function defaultDateInWeek(days: Array<{ date: string }>): string {
  const today = businessTodayYmd()
  const hit = days.find((d) => d.date === today)
  if (hit) return hit.date
  const pastOrToday = days.filter((d) => d.date <= today)
  return (pastOrToday[pastOrToday.length - 1] ?? days[0]!).date
}

/** 业务「今天」固定东八区 */
export function businessTodayYmd(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date())
}

export function parseYmd(ymd: string): Date | null {
  const m = ymd.trim().match(/^(\d{4})-(\d{2})-(\d{2})$/)
  if (!m) return null
  return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
}

export function addDaysYmd(ymd: string, days: number): string {
  const d = parseYmd(ymd)
  if (!d) return ymd
  d.setDate(d.getDate() + days)
  const y = d.getFullYear()
  const mo = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${mo}-${day}`
}

export function formatMmDdYmd(ymd: string): string {
  const m = ymd.trim().match(/^\d{4}-(\d{2})-(\d{2})$/)
  return m ? `${m[1]}-${m[2]}` : ymd
}

export function daysBetweenYmd(from: string, to: string): number | null {
  const a = parseYmd(from)
  const b = parseYmd(to)
  if (!a || !b) return null
  return Math.round((b.getTime() - a.getTime()) / 86_400_000)
}

export function useVitalWeek(deps: VitalWeekDeps) {
  const message = useMessage()

  const loading = ref(false)
  /** 已落库周数据（刷新/保存后更新） */
  const weekDto = ref<TempSheetWeekDto | null>(null)
  const savedChartData = ref<ITemperatureChartData>(emptyChartData())
  const layout = ref<LayoutStructureNode>(createDefaultLayoutStructure())
  const revision = ref(0)

  /**
   * 体温单页码（0=第1页）。页起点 = 入院日 + pageIndex×7。
   * 禁止按公历周任意切页。
   */
  const pageIndex = ref(0)
  /** 上次成功加载的页起点 yyyy-MM-dd */
  const lastLoadedPageStart = ref<string | null>(null)

  const weekDates = computed(() => (weekDto.value?.days ?? []).map((d) => d.date))

  /** 入院日：优先周接口，其次床头卡 */
  const admitDate = computed(() => {
    const fromApi = weekDto.value?.admitDate?.trim() || ''
    if (fromApi) return fromApi
    return deps.clinicalPatient.value?.admitDate?.trim() || ''
  })

  /** 当前可翻到的最大页（含今天的那一页）；无入院日时仅本页 */
  const maxPageIndex = computed(() => {
    const admit = admitDate.value
    if (!admit) return Math.max(0, pageIndex.value)
    const diff = daysBetweenYmd(admit, businessTodayYmd())
    if (diff == null || diff < 0) return 0
    return Math.floor(diff / 7)
  })

  const pageStart = computed(() => {
    const admit = admitDate.value
    if (!admit) return weekDto.value?.weekStart?.trim() || businessTodayYmd()
    return addDaysYmd(admit, pageIndex.value * 7)
  })

  /** 点击页码下拉：第1页…含今天的页 */
  const pageOptions = computed(() => {
    const admit = admitDate.value
    const max = maxPageIndex.value
    const opts: Array<{ label: string; value: number }> = []
    for (let i = 0; i <= max; i++) {
      const start = admit
        ? addDaysYmd(admit, i * 7)
        : addDaysYmd(pageStart.value, (i - pageIndex.value) * 7)
      const end = addDaysYmd(start, 6)
      opts.push({
        label: `第${i + 1}页 · ${formatMmDdYmd(start)}~${formatMmDdYmd(end)}`,
        value: i,
      })
    }
    return opts
  })

  const canPrevPage = computed(() => pageIndex.value > 0)
  const canNextPage = computed(() => pageIndex.value < maxPageIndex.value)

  /** 按入院日把「今天」落到对应页 */
  function pageIndexForToday(admit: string): number {
    const diff = daysBetweenYmd(admit, businessTodayYmd())
    if (diff == null || diff < 0) return 0
    return Math.floor(diff / 7)
  }


  function goPrevPage() {
    if (!canPrevPage.value) return
    pageIndex.value -= 1
    void loadWeek({ resetDate: true })
  }

  function goNextPage() {
    if (!canNextPage.value) return
    pageIndex.value += 1
    void loadWeek({ resetDate: true })
  }

  function onPageSelect(v: number | null) {
    if (v == null || v === pageIndex.value) return
    if (v < 0 || v > maxPageIndex.value) return
    pageIndex.value = v
    void loadWeek({ resetDate: true })
  }

  async function loadLayout() {
    try {
      const ward = deps.wardCode.value?.trim() || null
      const dto = await fetchUiLayout('TEMP_CHART', ward, { exact: false })
      layout.value = dto?.layoutJson
        ? parseLayoutStructure(JSON.parse(dto.layoutJson))
        : createDefaultLayoutStructure()
      revision.value++
    } catch {
      layout.value = createDefaultLayoutStructure()
    }
  }

  let loadWeekSeq = 0

  async function loadWeek(opts?: { resetDate?: boolean }) {
    const seq = ++loadWeekSeq
    if (!deps.cureNo.value) {
      weekDto.value = null
      savedChartData.value = emptyChartData()
      return
    }
    // 首次进入：跳到含今天的页（有入院日时）
    if (lastLoadedPageStart.value == null) {
      const hint =
        deps.clinicalPatient.value?.admitDate?.trim() || weekDto.value?.admitDate?.trim() || ''
      if (hint) pageIndex.value = pageIndexForToday(hint)
    }
    const requestedStart = pageStart.value || businessTodayYmd()
    loading.value = true
    try {
      const pageChanged = lastLoadedPageStart.value !== requestedStart
      const dto = await fetchVitalWeek(deps.cureNo.value, requestedStart)
      // 翻页/SSE/watch 多路竞态：过期响应丢弃，避免旧周数据覆盖新页
      if (seq !== loadWeekSeq) return
      weekDto.value = dto
      savedChartData.value = weekApiToChartData(dto)

      // 页码以回写的 weekStart + 入院日推算（与后端入院锚点分页一致）
      const admit = dto.admitDate?.trim() || deps.clinicalPatient.value?.admitDate?.trim() || ''
      const echoedStart = dto.weekStart?.trim() || requestedStart
      if (admit) {
        const diff = daysBetweenYmd(admit, echoedStart)
        if (diff != null && diff >= 0) {
          pageIndex.value = Math.floor(diff / 7)
        }
      }

      lastLoadedPageStart.value = echoedStart
      deps.onLoaded({ resetDate: opts?.resetDate || pageChanged })
      revision.value++
    } catch (e) {
      if (seq !== loadWeekSeq) return
      message.error(e instanceof Error ? e.message : '加载体温单失败')
    } finally {
      if (seq === loadWeekSeq) loading.value = false
    }
  }

  return {
    loading,
    weekDto,
    savedChartData,
    layout,
    revision,
    pageIndex,
    lastLoadedPageStart,
    weekDates,
    admitDate,
    maxPageIndex,
    pageStart,
    pageOptions,
    canPrevPage,
    canNextPage,
    pageIndexForToday,
    defaultDateInWeek,
    goPrevPage,
    goNextPage,
    onPageSelect,
    loadLayout,
    loadWeek,
  }
}
