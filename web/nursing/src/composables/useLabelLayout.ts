import { toRaw } from 'vue'
import { defaultBedCardLabelLayout } from '../data/defaultBedCardLabel'
import { defaultWristLabelLayout } from '../data/defaultWristLabel'
import {
  fetchUiLayout,
  parseLabelLayoutJson,
  saveUiLayout,
  type UiLayoutType,
} from '../api/bedCardLayout'
import { clampMm } from '../label/mm'
import type { LabelLayout, LabelWidget, LabelWidgetType } from '../types/labelLayout'

export type LabelLayoutType = Extract<UiLayoutType, 'LABEL_WRIST' | 'LABEL_BED_CARD'>

export function cloneLabelLayout(layout: LabelLayout): LabelLayout {
  return JSON.parse(JSON.stringify(toRaw(layout))) as LabelLayout
}

export function normalizeLabelLayout(
  raw: unknown,
  fallback: LabelLayout = defaultWristLabelLayout,
): LabelLayout {
  if (!raw || typeof raw !== 'object') return cloneLabelLayout(fallback)
  const o = raw as Partial<LabelLayout>
  if (o.version !== 1 || !Array.isArray(o.widgets)) return cloneLabelLayout(fallback)
  const widthMm = Number(o.widthMm) > 0 ? Number(o.widthMm) : fallback.widthMm
  const heightMm = Number(o.heightMm) > 0 ? Number(o.heightMm) : fallback.heightMm
  return {
    version: 1,
    name: typeof o.name === 'string' && o.name.trim() ? o.name.trim() : fallback.name,
    widthMm: clampMm(widthMm, 10, 500),
    heightMm: clampMm(heightMm, 5, 200),
    widgets: (o.widgets as LabelWidget[]).map(normalizeWidget),
  }
}

function normalizeWidget(w: LabelWidget): LabelWidget {
  return {
    ...w,
    id: String(w.id || `w_${Math.random().toString(36).slice(2, 8)}`),
    type: w.type,
    x: Number(w.x) || 0,
    y: Number(w.y) || 0,
    w: Number(w.w) > 0 ? Number(w.w) : 20,
    h: Number(w.h) > 0 ? Number(w.h) : 8,
    showText: w.showText !== false,
  }
}

export type LoadLabelResult = {
  fromServer: boolean
  scope?: string | null
  wardCode?: string | null
}

/** 拉取标签有效布局（WARD→GLOBAL→内置） */
export async function loadLabelLayout(
  layoutType: LabelLayoutType,
  fallback: LabelLayout,
  wardCode?: string | null,
  opts?: { exact?: boolean },
): Promise<{ layout: LabelLayout } & LoadLabelResult> {
  try {
    const dto = await fetchUiLayout(layoutType, wardCode, { exact: opts?.exact })
    if (!dto?.layoutJson) {
      return { layout: cloneLabelLayout(fallback), fromServer: false }
    }
    const parsed = parseLabelLayoutJson(dto.layoutJson)
    if (!parsed) {
      return { layout: cloneLabelLayout(fallback), fromServer: false }
    }
    return {
      layout: normalizeLabelLayout(parsed, fallback),
      fromServer: true,
      scope: dto.scope,
      wardCode: dto.wardCode,
    }
  } catch {
    return { layout: cloneLabelLayout(fallback), fromServer: false }
  }
}

export async function persistLabelLayout(
  layoutType: LabelLayoutType,
  next: LabelLayout,
  fallback: LabelLayout,
  opts?: { scope?: 'GLOBAL' | 'WARD'; wardCode?: string },
): Promise<void> {
  const scope = opts?.scope ?? 'GLOBAL'
  if (scope === 'WARD' && !opts?.wardCode?.trim()) {
    throw new Error('保存病区布局须选择病区')
  }
  const normalized = normalizeLabelLayout(next, fallback)
  await saveUiLayout({
    layoutType,
    scope,
    wardCode: scope === 'WARD' ? opts?.wardCode?.trim() : undefined,
    name: normalized.name,
    layoutJson: JSON.stringify(normalized),
  })
}

/** 拉取腕带有效布局（WARD→GLOBAL→内置） */
export function loadWristLabelLayout(
  wardCode?: string | null,
  opts?: { exact?: boolean },
): Promise<{ layout: LabelLayout } & LoadLabelResult> {
  return loadLabelLayout('LABEL_WRIST', defaultWristLabelLayout, wardCode, opts)
}

export function persistWristLabelLayout(
  next: LabelLayout,
  opts?: { scope?: 'GLOBAL' | 'WARD'; wardCode?: string },
): Promise<void> {
  return persistLabelLayout('LABEL_WRIST', next, defaultWristLabelLayout, opts)
}

/** 拉取床位卡标签有效布局（WARD→GLOBAL→内置） */
export function loadBedCardLabelLayout(
  wardCode?: string | null,
  opts?: { exact?: boolean },
): Promise<{ layout: LabelLayout } & LoadLabelResult> {
  return loadLabelLayout('LABEL_BED_CARD', defaultBedCardLabelLayout, wardCode, opts)
}

export function persistBedCardLabelLayout(
  next: LabelLayout,
  opts?: { scope?: 'GLOBAL' | 'WARD'; wardCode?: string },
): Promise<void> {
  return persistLabelLayout('LABEL_BED_CARD', next, defaultBedCardLabelLayout, opts)
}

export const labelWidgetTypeLabels: Record<LabelWidgetType, string> = {
  qrcode: '二维码',
  barcode: '一维码',
  text: '文本',
  dataText: '数据文本',
}

export function createLabelWidget(
  type: LabelWidgetType,
  partial: Partial<LabelWidget> = {},
): LabelWidget {
  const id = partial.id ?? `w_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 7)}`
  const base = { id, type, x: 2, y: 2, w: 30, h: 6 }
  switch (type) {
    case 'qrcode':
      return {
        ...base,
        label: '二维码',
        w: 18,
        h: 18,
        bind: 'cureNo',
        showText: false,
        ...partial,
        id,
        type,
      }
    case 'barcode':
      return {
        ...base,
        label: '一维码',
        w: 60,
        h: 16,
        bind: 'cureNo',
        showText: true,
        style: { fontSizeMm: 2.5 },
        ...partial,
        id,
        type,
      }
    case 'text':
      return {
        ...base,
        label: '文本',
        text: '文本',
        style: { fontSizeMm: 3.5, fontWeight: 600 },
        ...partial,
        id,
        type,
      }
    case 'dataText':
      return {
        ...base,
        label: '数据文本',
        bind: 'name',
        style: { fontSizeMm: 3.5, fontWeight: 600 },
        ...partial,
        id,
        type,
      }
  }
}
