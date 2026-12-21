/**
 * 病区床旁 PC 列表行映射（与 mobile bedside_list_mapper 语义对齐：按类别拼行 + 桶内逾期优先排序）。
 */
import type { InfusionWorkItem } from '../api/infusionWorks'
import type { LabWorkItem } from '../api/labWorks'
import type { MedWorkItem } from '../api/medWorks'
import type { SkinWorkItem } from '../api/skinWorks'
import {
  bedsideOverdueLabel,
  bedsideStatusBucket,
  currentActionLabel,
  currentActionOf,
  infusionWorkStatusLabel,
  labWorkStatusLabel,
  bedsideCategoryLabel,
  medWorkStatusLabel,
  type BedsideStatusBucket,
} from './bedsideWorkLabels'

export type BedsideCategory = 'MED' | 'INFUSION' | 'SKIN' | 'SPECIMEN' | 'CARE_OP' | 'CARE_OP_SCAN'
export type StatusFilter = 'pending' | 'done' | 'cancelled' | 'all'

export interface BedsideRow {
  key: string
  /** 后端床旁作业 id（详情只读接口 /bedside/works/{id}） */
  workId: string
  category: BedsideCategory
  categoryLabel: string
  title: string
  statusLabel: string
  /** 逾期文案（空=未逾期），只读展示，不改后端状态 */
  overdue: string
  cureNo: string
  bedNo: string
  meta: string
  /** 未执行可操作 */
  pending: boolean
  bucket: BedsideStatusBucket
}

export const STATUS_TABS: Array<{ key: StatusFilter; label: string }> = [
  { key: 'all', label: '全部' },
  { key: 'pending', label: '未执行' },
  { key: 'done', label: '已执行' },
  { key: 'cancelled', label: '已取消/作废' },
]

export const TYPE_OPTIONS: Array<{ label: string; value: '' | BedsideCategory }> = [
  { label: '全部类别', value: '' },
  { label: '用药', value: 'MED' },
  { label: '输液', value: 'INFUSION' },
  { label: '皮试', value: 'SKIN' },
  { label: '标本采集', value: 'SPECIMEN' },
  { label: '护理治疗', value: 'CARE_OP' },
  { label: '护理治疗·器具', value: 'CARE_OP_SCAN' },
]

export function parseTypeQuery(raw: unknown): '' | BedsideCategory {
  const t = String(raw ?? '')
    .trim()
    .toUpperCase()
  if (
    t === 'MED' ||
    t === 'INFUSION' ||
    t === 'SKIN' ||
    t === 'SPECIMEN' ||
    t === 'CARE_OP' ||
    t === 'CARE_OP_SCAN'
  ) {
    return t
  }
  return ''
}

export function parseStatusQuery(raw: unknown): StatusFilter {
  const s = String(raw ?? '').trim().toLowerCase()
  if (s === 'done') return 'done'
  if (s === 'cancelled' || s === 'cancel') return 'cancelled'
  if (s === 'all') return 'all'
  return 'pending'
}

const MED_CATEGORIES = new Set(['MED_ORAL', 'MED_INJECT'])

const CAT_ORDER: Record<BedsideCategory, number> = {
  MED: 1,
  INFUSION: 2,
  SKIN: 3,
  SPECIMEN: 4,
  CARE_OP: 5,
  CARE_OP_SCAN: 6,
}

function bucketRank(bucket: BedsideStatusBucket): number {
  if (bucket === 'pending') return 0
  if (bucket === 'done') return 1
  return 2
}

/** 未执行置顶 → 逾期优先 → 床号 → 类别 → 标题 */
export function sortBedsideRows(list: BedsideRow[]): BedsideRow[] {
  return [...list].sort((a, b) => {
    const br = bucketRank(a.bucket) - bucketRank(b.bucket)
    if (br !== 0) return br
    const ao = a.overdue ? 0 : 1
    const bo = b.overdue ? 0 : 1
    if (ao !== bo) return ao - bo
    const bed = a.bedNo.localeCompare(b.bedNo, 'zh')
    if (bed !== 0) return bed
    const cat = CAT_ORDER[a.category] - CAT_ORDER[b.category]
    if (cat !== 0) return cat
    return a.title.localeCompare(b.title, 'zh')
  })
}

export function buildBedsideRows(opts: {
  meds: MedWorkItem[]
  infusions: InfusionWorkItem[]
  skins: SkinWorkItem[]
  labs: LabWorkItem[]
  /** 护理治疗与标本同形列表项 */
  careOps: LabWorkItem[]
  beds: Map<string, { bedNo?: string; name?: string }>
  bucket: BedsideStatusBucket
  patientLabel: (cureNo: string) => string
}): BedsideRow[] {
  const { meds, infusions, skins, labs, careOps, beds, bucket, patientLabel } = opts
  const out: BedsideRow[] = []
  const pending = bucket === 'pending'
  const cancelled = bucket === 'cancelled'

  for (const w of meds) {
    const category = w.category.trim().toUpperCase()
    const status = w.status
    if (!MED_CATEGORIES.has(category)) continue
    if (bedsideStatusBucket(status) !== bucket) continue
    const cureNo = (w.cureNo ?? '').trim()
    const bedNo = (beds.get(cureNo)?.bedNo ?? '').trim()
    out.push({
      key: `med:${w.id}`,
      workId: w.id,
      category: 'MED',
      categoryLabel: '用药',
      title: (w.title || '用药').trim(),
      statusLabel: pending ? bedsideCategoryLabel(w.category) : cancelled ? medWorkStatusLabel(w.status) : '已执行',
      overdue: pending ? bedsideOverdueLabel(w) : '',
      cureNo,
      bedNo,
      pending,
      bucket,
      meta: [bedsideCategoryLabel(w.category), w.barcode, patientLabel(cureNo)]
        .filter((x) => (x ?? '').toString().trim())
        .join(' · '),
    })
  }

  for (const w of infusions) {
    const status = w.status
    if (bedsideStatusBucket(status) !== bucket) continue
    const cureNo = (w.cureNo ?? '').trim()
    const bedNo = (beds.get(cureNo)?.bedNo ?? '').trim()
    const members = Array.isArray(w.payload?.comboMembers)
      ? (w.payload!.comboMembers as Array<{ itemName?: string }>)
          .map((m) => (m.itemName ?? '').trim())
          .filter(Boolean)
      : []
    const memberText = members.length > 1 ? `组内 ${members.join('、')}` : ''
    out.push({
      key: `infusion:${w.id}`,
      workId: w.id,
      category: 'INFUSION',
      categoryLabel: members.length > 1 ? '成组输液' : '输液',
      title: (w.title || '输液').trim(),
      statusLabel: infusionWorkStatusLabel(w),
      overdue: pending ? bedsideOverdueLabel(w) : '',
      cureNo,
      bedNo,
      pending,
      bucket,
      meta: [memberText, w.barcode ? `袋码 ${w.barcode}` : '', patientLabel(cureNo)]
        .filter((x) => (x ?? '').toString().trim())
        .join(' · '),
    })
  }

  for (const w of skins) {
    const status = w.status
    if (bedsideStatusBucket(status) !== bucket) continue
    const cureNo = (w.cureNo ?? '').trim()
    const bedNo = (beds.get(cureNo)?.bedNo ?? '').trim()
    out.push({
      key: `skin:${w.id}`,
      workId: w.id,
      category: 'SKIN',
      categoryLabel: '皮试',
      title: (w.title || '皮试').trim(),
      statusLabel: pending
        ? currentActionLabel(currentActionOf(w), w)
        : cancelled
          ? medWorkStatusLabel(w.status)
          : '已执行',
      overdue: pending ? bedsideOverdueLabel(w) : '',
      cureNo,
      bedNo,
      pending,
      bucket,
      meta: [w.barcode, patientLabel(cureNo)].filter((x) => (x ?? '').toString().trim()).join(' · '),
    })
  }

  for (const w of labs) {
    const status = w.status
    if (bedsideStatusBucket(status) !== bucket) continue
    const cureNo = (w.cureNo ?? '').trim()
    const bedNo = (beds.get(cureNo)?.bedNo ?? '').trim()
    out.push({
      key: `specimen:${w.id}`,
      workId: w.id,
      category: 'SPECIMEN',
      categoryLabel: '标本采集',
      title: (w.title || '标本采集').trim(),
      statusLabel: labWorkStatusLabel(w.status),
      overdue: pending ? bedsideOverdueLabel(w) : '',
      cureNo,
      bedNo,
      pending,
      bucket,
      meta: [w.barcode, patientLabel(cureNo)].filter((x) => (x ?? '').toString().trim()).join(' · '),
    })
  }

  for (const w of careOps) {
    const status = w.status
    if (bedsideStatusBucket(status) !== bucket) continue
    const kind = (w.category ?? '').trim().toUpperCase()
    const isScan = kind === 'CARE_OP_SCAN'
    const cureNo = (w.cureNo ?? '').trim()
    const bedNo = (beds.get(cureNo)?.bedNo ?? '').trim()
    out.push({
      key: `careop:${w.id}`,
      workId: w.id,
      category: isScan ? 'CARE_OP_SCAN' : 'CARE_OP',
      categoryLabel: isScan ? '护理治疗·器具' : '护理治疗',
      title: (w.title || '护理治疗').trim(),
      statusLabel: labWorkStatusLabel(w.status),
      overdue: pending ? bedsideOverdueLabel(w) : '',
      cureNo,
      bedNo,
      pending,
      bucket,
      meta: [w.barcode, patientLabel(cureNo)].filter((x) => (x ?? '').toString().trim()).join(' · '),
    })
  }

  return sortBedsideRows(out)
}
