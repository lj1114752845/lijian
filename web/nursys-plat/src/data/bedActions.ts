import type { Component } from 'vue'
import {
  CheckboxOutline,
  ClipboardOutline,
  DocumentTextOutline,
  FlaskOutline,
  HeartOutline,
  ListOutline,
  MedicalOutline,
} from '@vicons/ionicons5'

/** 与 ClinicalSidebar /clinical/* 子路径一致 */
export type ClinicalTabPath =
  | 'assess'
  | 'records'
  | 'tasks'
  | 'orders'
  | 'allergies'
  | 'reports'
  | 'vitals'

export interface BedAction {
  key: string
  label: string
  color: string
  icon: Component
  /** 打开 /clinical/{path}?cureNo= */
  path: ClinicalTabPath
}

/** 能力池：布局里只能从这里勾选，顺序由 hoverActions 决定；与临床现有模块对齐 */
export const bedActions: BedAction[] = [
  { key: 'assess', label: '评估', color: '#3ecf8e', icon: ClipboardOutline, path: 'assess' },
  { key: 'records', label: '记录', color: '#7b8cff', icon: DocumentTextOutline, path: 'records' },
  { key: 'tasks', label: '任务', color: '#f0b429', icon: CheckboxOutline, path: 'tasks' },
  { key: 'vitals', label: '体温单', color: '#5bc0de', icon: HeartOutline, path: 'vitals' },
  { key: 'orders', label: '医嘱', color: '#3db6ea', icon: ListOutline, path: 'orders' },
  { key: 'allergies', label: '过敏史', color: '#e85d75', icon: MedicalOutline, path: 'allergies' },
  { key: 'reports', label: '检查检验', color: '#9b6bff', icon: FlaskOutline, path: 'reports' },
]

export const defaultHoverActionKeys: string[] = bedActions.map((a) => a.key)

const actionByKey = new Map(bedActions.map((a) => [a.key, a]))

function canonicalActionKey(raw: string): string | null {
  const key = raw.trim()
  return actionByKey.has(key) ? key : null
}

/** 按配置键解析为动作列表；未知键丢弃；空/缺省回退全量默认顺序 */
export function resolveHoverActions(keys: string[] | null | undefined): BedAction[] {
  if (!keys || keys.length === 0) {
    return [...bedActions]
  }
  const seen = new Set<string>()
  const list: BedAction[] = []
  for (const raw of keys) {
    const key = canonicalActionKey(String(raw ?? '').trim())
    if (!key || seen.has(key)) continue
    const action = actionByKey.get(key)
    if (!action) continue
    seen.add(key)
    list.push(action)
  }
  return list.length > 0 ? list : [...bedActions]
}

export function normalizeHoverActionKeys(keys: unknown): string[] {
  if (!Array.isArray(keys)) return [...defaultHoverActionKeys]
  const seen = new Set<string>()
  const out: string[] = []
  for (const raw of keys) {
    const key = canonicalActionKey(String(raw ?? '').trim())
    if (!key || seen.has(key)) continue
    seen.add(key)
    out.push(key)
  }
  return out.length > 0 ? out : [...defaultHoverActionKeys]
}

/** 新开页打开护理端临床模块（跨应用：/nursing/ history） */
export function openPatientClinical(cureNo: string, path: ClinicalTabPath): void {
  const q = new URLSearchParams({ cureNo: cureNo.trim() })
  const url = new URL(`/nursing/clinical/${path}?${q}`, window.location.origin).href
  window.open(url, '_blank')
}
