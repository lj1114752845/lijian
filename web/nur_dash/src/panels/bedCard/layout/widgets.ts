import { defaultBedCardLayout } from './defaultLayout'
import type { BedCardLayout, BedCardWidget, BedCardWidgetType } from './types'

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

export function cloneLayout(layout: BedCardLayout): BedCardLayout {
  return JSON.parse(JSON.stringify(layout)) as BedCardLayout
}

function finiteNum(v: unknown): v is number {
  return typeof v === 'number' && Number.isFinite(v)
}

/** 校验单个组件形状；非法返回 null（丢弃），避免脏布局致渲染崩溃。 */
function normalizeWidget(raw: unknown): BedCardWidget | null {
  if (!raw || typeof raw !== 'object') return null
  const w = raw as Partial<BedCardWidget>
  if (typeof w.id !== 'string' || w.id.trim() === '') return null
  if (typeof w.type !== 'string' || !(w.type in widgetTypeLabels)) return null
  if (!finiteNum(w.x) || !finiteNum(w.y) || !finiteNum(w.w) || w.w <= 0) return null
  if (w.h != null && (!finiteNum(w.h) || w.h <= 0)) return null
  const style = w.style
  if (style != null) {
    if (typeof style !== 'object') return null
    if (style.rules != null && !Array.isArray(style.rules)) return null
  }
  return w as BedCardWidget
}

export function normalizeLayout(raw: unknown): BedCardLayout {
  if (!raw || typeof raw !== 'object') return cloneLayout(defaultBedCardLayout)
  const o = raw as Partial<BedCardLayout>
  if (o.version !== 1 || !Array.isArray(o.widgets)) return cloneLayout(defaultBedCardLayout)
  const seen = new Set<string>()
  const widgets: BedCardWidget[] = []
  for (const rawWidget of o.widgets) {
    const w = normalizeWidget(rawWidget)
    if (!w || seen.has(w.id)) continue
    seen.add(w.id)
    widgets.push(w)
  }
  const cardStyle =
    o.cardStyle && typeof o.cardStyle === 'object' && (o.cardStyle.rules == null || Array.isArray(o.cardStyle.rules))
      ? o.cardStyle
      : cloneLayout(defaultBedCardLayout).cardStyle
  return {
    version: 1,
    name: typeof o.name === 'string' ? o.name : defaultBedCardLayout.name,
    width: Number(o.width) > 0 ? Number(o.width) : defaultBedCardLayout.width,
    height: Number(o.height) > 0 ? Number(o.height) : defaultBedCardLayout.height,
    borderRadius:
      o.borderRadius != null && Number(o.borderRadius) >= 0
        ? Number(o.borderRadius)
        : defaultBedCardLayout.borderRadius,
    cardStyle,
    widgets,
  }
}

export function createWidget(
  type: BedCardWidgetType,
  partial: Partial<BedCardWidget> = {},
): BedCardWidget {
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
