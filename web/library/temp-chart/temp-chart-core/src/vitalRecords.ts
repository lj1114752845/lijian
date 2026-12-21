import { TIME_SLOTS } from './constant'
import type { IVitalRecord } from './types'

/**
 * 时间序键：有真实时刻按分钟，否则回落格中心标签。
 * 用于去重/排序/状态夹缝判断；不同分钟不会被合并。
 */
export function chronologicalKey(
  r: Pick<IVitalRecord, 'dayIndex' | 'slot' | 'timeOfDay'>,
): number {
  const minutes =
    r.timeOfDay != null && Number.isFinite(r.timeOfDay)
      ? Math.round(r.timeOfDay * 60)
      : (TIME_SLOTS[r.slot] ?? 0) * 60
  return r.dayIndex * 1440 + minutes
}

function recordKey(r: IVitalRecord): number {
  return chronologicalKey(r)
}

/**
 * 同一分钟（dayIndex + 真实时刻）去重合并。
 *
 * **先到优先（first-write-wins）**：先出现记录的标量字段保留；后到仅补齐前者缺省字段。
 * `temperature2` 任一侧有值则保留。宿主若用「追加草稿覆盖同档」需自行合并后再传入，
 * 勿依赖本函数做 last-write-wins。
 */
export function dedupeVitalRecords(records: IVitalRecord[]): IVitalRecord[] {
  const order: number[] = []
  const map = new Map<number, IVitalRecord>()
  for (const r of records) {
    const k = recordKey(r)
    const prev = map.get(k)
    if (!prev) {
      map.set(k, { ...r })
      order.push(k)
      continue
    }
    map.set(k, mergeVitalRecord(prev, r))
  }
  return order.map((k) => map.get(k)!)
}

function mergeVitalRecord(a: IVitalRecord, b: IVitalRecord): IVitalRecord {
  const out: IVitalRecord = { ...a }
  const keys = Object.keys(b) as Array<keyof IVitalRecord>
  for (const key of keys) {
    if (key === 'dayIndex' || key === 'slot' || key === 'timeOfDay') continue
    const bv = b[key]
    if (bv === undefined || bv === null || bv === '') continue
    if (key === 'temperature2') {
      out.temperature2 = a.temperature2 ?? b.temperature2
      continue
    }
    if (out[key] === undefined || out[key] === null || out[key] === '') {
      ;(out as unknown as Record<string, unknown>)[key] = bv
    }
  }
  return out
}
