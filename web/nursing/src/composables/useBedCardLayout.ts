import { useLocalStorage } from '@vueuse/core'
import { toRaw, type Ref } from 'vue'
import { defaultBedCardLayout } from '../data/defaultBedCardLayout'
import { normalizeHoverActionKeys } from '../data/bedActions'
import { fetchBedCardLayout, parseLayoutJson, saveBedCardLayout } from '../api/bedCardLayout'
import type { BedCardLayout, BedCardWidget, BedCardWidgetType } from '../types/bedCardLayout'

const STORAGE_KEY = 'nursing-bed-card-layout-v1'

/** 深拷贝布局（避开 Vue reactive / Proxy；勿用 structuredClone） */
export function cloneLayout(layout: BedCardLayout): BedCardLayout {
  return JSON.parse(JSON.stringify(toRaw(layout))) as BedCardLayout
}

const DEFAULT_DUTY_NURSE_WIDGET =
  defaultBedCardLayout.widgets.find((w) => w.bind === 'dutyNurse') ??
  ({
    id: 'w-dutyNurse',
    type: 'customText',
    label: '责护',
    x: 12,
    y: 140,
    w: 240,
    h: 22,
    bind: 'dutyNurse',
    style: { fontSize: 14, fontWeight: 600, color: '#333' },
  } satisfies BedCardWidget)

/** 已存布局缺责护组件时补上（不改已有责护绑定） */
function ensureDutyNurseWidget(
  widgets: BedCardWidget[],
  cardHeight: number,
): { widgets: BedCardWidget[]; height: number } {
  if (widgets.some((w) => w.bind === 'dutyNurse' || w.bind === 'dutyNurseName')) {
    return { widgets, height: cardHeight }
  }
  const maxBottom = widgets.reduce((m, w) => Math.max(m, w.y + (w.h ?? 22)), 0)
  const y = Math.max(maxBottom + 4, DEFAULT_DUTY_NURSE_WIDGET.y)
  const h = DEFAULT_DUTY_NURSE_WIDGET.h ?? 22
  const next = [
    ...widgets,
    {
      ...DEFAULT_DUTY_NURSE_WIDGET,
      id: 'w-dutyNurse',
      y,
      w: Math.min(DEFAULT_DUTY_NURSE_WIDGET.w, 240),
    },
  ]
  return { widgets: next, height: Math.max(cardHeight, y + h + 12) }
}

function normalizeLayout(raw: unknown): BedCardLayout {
  if (!raw || typeof raw !== 'object') return cloneLayout(defaultBedCardLayout)
  const o = raw as Partial<BedCardLayout>
  if (o.version !== 1 || !Array.isArray(o.widgets)) return cloneLayout(defaultBedCardLayout)
  const baseHeight = Number(o.height) > 0 ? Number(o.height) : defaultBedCardLayout.height
  const ensured = ensureDutyNurseWidget(o.widgets as BedCardWidget[], baseHeight)
  return {
    version: 1,
    name: typeof o.name === 'string' ? o.name : defaultBedCardLayout.name,
    width: Number(o.width) > 0 ? Number(o.width) : defaultBedCardLayout.width,
    height: ensured.height,
    borderRadius:
      o.borderRadius != null && Number(o.borderRadius) >= 0
        ? Number(o.borderRadius)
        : defaultBedCardLayout.borderRadius,
    cardStyle: o.cardStyle ?? defaultBedCardLayout.cardStyle,
    widgets: ensured.widgets,
    hoverActions: normalizeHoverActionKeys(o.hoverActions),
  }
}

export type LoadLayoutResult = {
  /** 是否命中库中配置；false 表示已回落到程序内置 */
  fromServer: boolean
  scope?: string | null
  wardCode?: string | null
}

let shared: {
  layout: Ref<BedCardLayout>
  resetToDefault: () => void
  save: (next: BedCardLayout) => void
  /**
   * 从服务端拉取布局。
   * - 默认：有效布局（WARD→GLOBAL）；都没有则程序内置
   * - exact：不回退；无记录则程序内置（编辑页按病区）
   */
  loadFromServer: (
    wardCode?: string | null,
    opts?: { exact?: boolean },
  ) => Promise<LoadLayoutResult>
  /** 持久化到服务端并写本地缓存；病区布局须传 scope=WARD + wardCode */
  persistToServer: (next: BedCardLayout, opts?: { scope?: 'GLOBAL' | 'WARD'; wardCode?: string }) => Promise<void>
} | null = null

export function useBedCardLayout() {
  if (!shared) {
    const layout = useLocalStorage<BedCardLayout>(STORAGE_KEY, cloneLayout(defaultBedCardLayout), {
      mergeDefaults: false,
      serializer: {
        read: (v) => {
          try {
            return normalizeLayout(JSON.parse(v))
          } catch {
            return cloneLayout(defaultBedCardLayout)
          }
        },
        write: (v) => JSON.stringify(v),
      },
    })

    function resetToDefault() {
      layout.value = cloneLayout(defaultBedCardLayout)
    }

    function save(next: BedCardLayout) {
      layout.value = normalizeLayout(next)
    }

    async function loadFromServer(
      wardCode?: string | null,
      opts?: { exact?: boolean },
    ): Promise<LoadLayoutResult> {
      try {
        const dto = await fetchBedCardLayout(wardCode, { exact: opts?.exact })
        if (!dto?.layoutJson) {
          layout.value = cloneLayout(defaultBedCardLayout)
          return { fromServer: false }
        }
        const parsed = parseLayoutJson(dto.layoutJson)
        if (!parsed) {
          layout.value = cloneLayout(defaultBedCardLayout)
          return { fromServer: false }
        }
        layout.value = normalizeLayout(parsed)
        return { fromServer: true, scope: dto.scope, wardCode: dto.wardCode }
      } catch {
        /* 网络失败时保留本地缓存，不当作内置回退 */
        return { fromServer: false }
      }
    }

    async function persistToServer(
      next: BedCardLayout,
      opts?: { scope?: 'GLOBAL' | 'WARD'; wardCode?: string },
    ) {
      const scope = opts?.scope ?? 'GLOBAL'
      if (scope === 'WARD' && !opts?.wardCode?.trim()) {
        throw new Error('保存病区布局须选择病区')
      }
      const normalized = normalizeLayout(next)
      layout.value = normalized
      await saveBedCardLayout({
        scope,
        wardCode: scope === 'WARD' ? opts?.wardCode?.trim() : undefined,
        name: normalized.name,
        layoutJson: JSON.stringify(normalized),
      })
    }

    shared = { layout, resetToDefault, save, loadFromServer, persistToServer }
  }
  return shared
}

export const widgetTypeLabels: Record<BedCardWidgetType, string> = {
  bedNo: '床号',
  name: '姓名',
  ageGender: '年龄性别',
  careLevel: '护理等级',
  cureNo: '诊疗号',
  diagnosis: '诊断',
  admitDate: '入院日期',
  skinTest: '皮试提醒',
  riskTags: '风险小标',
  customText: '自定义文本',
}

export function createWidget(type: BedCardWidgetType, partial: Partial<BedCardWidget> = {}): BedCardWidget {
  const id = partial.id ?? `w_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 7)}`
  const base = { id, type, x: 8, y: 8, w: 120, h: 24, label: widgetTypeLabels[type], ...partial }
  switch (type) {
    case 'bedNo':
      return { ...base, bind: 'bedNo', w: 72, style: { fontSize: 22, fontWeight: 700 }, ...partial, id, type }
    case 'name':
      return {
        ...base,
        bind: 'name',
        w: 100,
        style: {
          fontSize: 16,
          fontWeight: 600,
          rules: [
            { when: { field: 'gender', eq: 'male' }, set: { color: '#c45c12' } },
            { when: { field: 'gender', eq: 'female' }, set: { color: '#c45c12' } },
          ],
        },
        ...partial,
        id,
        type,
      }
    case 'ageGender':
      return {
        ...base,
        binds: { age: 'age', gender: 'gender' },
        w: 80,
        style: {
          fontSize: 14,
          fontWeight: 700,
          borderRadius: 6,
          paddingX: 8,
          paddingY: 4,
          textAlign: 'center',
          rules: [
            {
              when: { field: 'gender', eq: 'male' },
              set: { color: '#1a6fa3', background: 'rgba(255,255,255,0.75)' },
            },
            {
              when: { field: 'gender', eq: 'female' },
              set: { color: '#c23a6b', background: 'rgba(255,255,255,0.75)' },
            },
          ],
        },
        ...partial,
        id,
        type,
      }
    case 'careLevel':
      return {
        ...base,
        bind: 'careLevel',
        binds: { code: 'careLevelCode' },
        w: 64,
        style: {
          fontSize: 16,
          fontWeight: 800,
          borderRadius: 5,
          textAlign: 'center',
          paddingX: 4,
          paddingY: 2,
          rules: [
            {
              when: { field: 'careLevelCode', eq: 'SPECIAL' },
              set: { color: '#9b1c1c', background: '#f5bcbc' },
            },
            {
              when: { field: 'careLevelCode', eq: 'I' },
              set: { color: '#8b2a2a', background: '#f7d0d0' },
            },
            {
              when: { field: 'careLevelCode', eq: 'II' },
              set: { color: '#7a4a12', background: '#f5e0b8' },
            },
            {
              when: { field: 'careLevelCode', eq: 'III' },
              set: { color: '#2f5f3a', background: '#d4ebda' },
            },
          ],
        },
        ...partial,
        id,
        type,
      }
    case 'cureNo':
      return { ...base, bind: 'cureNo', w: 120, ...partial, id, type }
    case 'diagnosis':
      return { ...base, bind: 'diagnosis', w: 200, ...partial, id, type }
    case 'admitDate':
      return { ...base, bind: 'admitDate', w: 120, ...partial, id, type }
    case 'skinTest':
      return {
        ...base,
        bind: 'skinTest',
        w: 220,
        style: { fontSize: 14, fontWeight: 700, color: '#d32f2f' },
        ...partial,
        id,
        type,
      }
    case 'riskTags':
      return { ...base, bind: 'riskTags', separator: ',', w: 220, h: 26, ...partial, id, type }
    case 'customText':
      return { ...base, bind: 'insuranceType', w: 100, ...partial, id, type }
    default:
      return { ...base, id, type }
  }
}

export function isRowEmpty(v: unknown): boolean {
  return v == null || String(v).trim() === ''
}
