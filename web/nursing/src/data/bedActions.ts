import type { Component } from 'vue'
import {
  HealthAllergies,
  HealthClinicalDoc,
  HealthClinicalRecord,
  HealthLab,
  HealthPda,
  HealthPrescription,
  HealthTask,
  HealthThermometer,
} from './healthIcons'
import router from '../router'

/** 与 ClinicalSidebar /clinical/* 子路径一致 */
export type ClinicalTabPath =
  | 'assess'
  | 'records'
  | 'tasks'
  | 'bedside'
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
  /** 与侧栏 / 病人页同码 */
  permission: string
}

/** 能力池：布局里只能从这里勾选，顺序由 hoverActions 决定；与临床现有模块对齐 */
export const bedActions: BedAction[] = [
  {
    key: 'assess',
    label: '评估',
    color: '#3ecf8e',
    icon: HealthClinicalDoc,
    path: 'assess',
    permission: 'clinical:assess',
  },
  {
    key: 'records',
    label: '记录',
    color: '#7b8cff',
    icon: HealthClinicalRecord,
    path: 'records',
    permission: 'clinical:records',
  },
  {
    key: 'tasks',
    label: '任务',
    color: '#f0b429',
    icon: HealthTask,
    path: 'tasks',
    permission: 'clinical:tasks',
  },
  {
    key: 'bedside',
    label: '床旁执行',
    color: '#20c997',
    icon: HealthPda,
    path: 'bedside',
    permission: 'clinical:bedside',
  },
  {
    key: 'vitals',
    label: '体温单',
    color: '#5bc0de',
    icon: HealthThermometer,
    path: 'vitals',
    permission: 'clinical:vitals',
  },
  {
    key: 'orders',
    label: '医嘱',
    color: '#3db6ea',
    icon: HealthPrescription,
    path: 'orders',
    permission: 'clinical:orders',
  },
  {
    key: 'allergies',
    label: '过敏史',
    color: '#e85d75',
    icon: HealthAllergies,
    path: 'allergies',
    permission: 'clinical:allergy',
  },
  {
    key: 'reports',
    label: '检查检验',
    color: '#9b6bff',
    icon: HealthLab,
    path: 'reports',
    permission: 'clinical:reports',
  },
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

/** 布局动作再按账号权限过滤 */
export function filterHoverActionsByPermission(
  actions: BedAction[],
  permissions: string[] | undefined,
  reserved?: boolean,
): BedAction[] {
  if (reserved) return actions
  return actions.filter((a) => Boolean(permissions?.includes(a.permission)))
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

/** 新开页打开该病人的临床模块（history 路由，须走 router.resolve 带上 base） */
export function openPatientClinical(cureNo: string, path: ClinicalTabPath): void {
  const resolved = router.resolve({
    path: `/clinical/${path}`,
    query: { cureNo: cureNo.trim() },
  })
  const url = new URL(resolved.href, window.location.href).href
  window.open(url, '_blank')
}
