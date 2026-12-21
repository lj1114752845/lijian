/**
 * 护评文书目录与评估历史（业务：能填哪些文书、以前填过什么）。
 * 目录 = 常用 + 平台配置的分类（评估隐藏的文书由服务端排除）；历史 = 该病人的评估记录（草稿/已归档）。
 */
import { computed, ref, watch, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import {
  listFrequentSheets,
  listMetadataLookups,
  listSheetLookups,
} from '../../api/lookup'
import type { MetadataLookup, SheetFrequentLookup, SheetLookup } from '../../api/lookup'
import { listSheetAssessments } from '../../api/sheetAssessments'
import type { SheetAssessmentSummary } from '../../api/sheetAssessments'
import { filterAssessHistory } from '../../utils/assessHistoryFilter'
import type { AssessCatalogGroup } from './types'

const FREQUENT_GROUP_KEY = '__frequent__'

export function useAssessCatalog(deps: { cureNo: Ref<string> }) {
  const message = useMessage()

  const treeLoading = ref(false)
  const catalogGroups = ref<AssessCatalogGroup[]>([])
  const expandedCats = ref<string[]>([])
  const catalogKeyword = ref('')

  const filteredCatalogGroups = computed(() => {
    const kw = catalogKeyword.value.trim().toLowerCase()
    if (!kw) return catalogGroups.value
    return catalogGroups.value
      .map((g) => ({
        ...g,
        sheets: g.sheets.filter(
          (s) =>
            s.name.toLowerCase().includes(kw) ||
            s.code.toLowerCase().includes(kw) ||
            g.name.toLowerCase().includes(kw),
        ),
      }))
      .filter((g) => g.sheets.length > 0)
  })

  watch(catalogKeyword, (kw) => {
    const q = kw.trim()
    if (!q) return
    // 搜索时展开全部命中分类，方便直接看到文书
    expandedCats.value = filteredCatalogGroups.value.map((g) => g.key)
  })

  const leftTab = ref<'catalog' | 'history'>('catalog')
  const historyList = ref<SheetAssessmentSummary[]>([])
  const historyLoading = ref(false)
  const historySelectedId = ref<string | null>(null)
  const historyKeyword = ref('')
  const filteredHistoryList = computed(() =>
    filterAssessHistory(historyList.value, historyKeyword.value),
  )
  const draftCount = computed(() => historyList.value.filter((r) => r.status === 1).length)

  function buildCatalog(
    cats: MetadataLookup[],
    sheets: SheetLookup[],
    frequent: SheetFrequentLookup[],
  ) {
    // 启用 SHEET_CATEGORY；文书可见性已由服务端按 assess_hidden 过滤
    const clinicalCats = cats
    const nameByCat = new Map(clinicalCats.map((c) => [c.code, c.name]))
    const byCat = new Map<string, SheetLookup[]>()
    for (const s of sheets) {
      const cat = (s.category || '').trim()
      if (!cat || !nameByCat.has(cat)) continue
      const list = byCat.get(cat) ?? []
      list.push(s)
      byCat.set(cat, list)
    }

    const groups: AssessCatalogGroup[] = []
    // 顶部写死「常用」；不进 SHEET_CATEGORY；无数据不渲染
    if (frequent.length) {
      groups.push({
        key: FREQUENT_GROUP_KEY,
        name: '常用',
        sheets: frequent.map((f) => ({
          code: f.code,
          name: f.name,
          category: f.category,
        })),
      })
    }
    for (const c of clinicalCats) {
      const children = byCat.get(c.code)
      if (!children?.length) continue
      groups.push({ key: c.code, name: c.name, sheets: children })
    }
    catalogGroups.value = groups
    if (!expandedCats.value.length && groups.length) {
      expandedCats.value = [groups[0]!.key]
    }
  }

  async function loadTree() {
    treeLoading.value = true
    try {
      const [cats, sheets, frequent] = await Promise.all([
        listMetadataLookups('SHEET_CATEGORY'),
        listSheetLookups('ASSESS'),
        listFrequentSheets(8),
      ])
      buildCatalog(cats, sheets, frequent)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载文书目录失败')
    } finally {
      treeLoading.value = false
    }
  }

  let historySeq = 0

  async function loadHistory() {
    const seq = ++historySeq
    if (!deps.cureNo.value) {
      historyList.value = []
      return
    }
    historyLoading.value = true
    try {
      const list = await listSheetAssessments({ cureNo: deps.cureNo.value, scope: 'ASSESS' })
      if (seq !== historySeq) return // 过期响应丢弃，防快速切病人/SSE并发串显
      historyList.value = list
    } catch (e) {
      if (seq !== historySeq) return
      historyList.value = []
      message.error(e instanceof Error ? e.message : '加载评估历史失败')
    } finally {
      if (seq === historySeq) historyLoading.value = false
    }
  }

  function setLeftTab(tab: 'catalog' | 'history') {
    leftTab.value = tab
    if (tab === 'history') void loadHistory()
  }

  return {
    treeLoading,
    catalogGroups,
    expandedCats,
    catalogKeyword,
    filteredCatalogGroups,
    leftTab,
    historyList,
    historyLoading,
    historySelectedId,
    historyKeyword,
    filteredHistoryList,
    draftCount,
    loadTree,
    loadHistory,
    setLeftTab,
  }
}
