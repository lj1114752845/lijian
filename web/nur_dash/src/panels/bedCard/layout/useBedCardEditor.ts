import { computed, onBeforeUnmount, reactive, ref, watch, type Ref } from 'vue'
import { useMessage, type DropdownOption } from 'naive-ui'
import { defaultBedCardLayout, defaultPreviewRow } from './defaultLayout'
import { cloneLayout, createWidget, normalizeLayout, widgetTypeLabels } from './widgets'
import type {
  BedCardLayout,
  BedCardRow,
  BedCardWidget,
  BedCardWidgetStyle,
  BedCardWidgetType,
} from './types'

const carePreviewLabel: Record<string, string> = {
  SPECIAL: '特',
  I: 'Ⅰ',
  II: 'Ⅱ',
  III: 'Ⅲ',
}

/** 床卡布局编辑器的草稿状态与拖拽/样式编辑逻辑。 */
export function useBedCardEditor(show: Ref<boolean>, layoutModel: Ref<BedCardLayout>) {
  const message = useMessage()
  const draft = ref<BedCardLayout>(cloneLayout(layoutModel.value))
  const selectedId = ref<string | null>(draft.value.widgets[0]?.id ?? null)
  const previewRow = ref<BedCardRow>({ ...defaultPreviewRow })

  watch(show, (v) => {
    if (v) {
      draft.value = normalizeLayout(layoutModel.value)
      selectedId.value = null
      previewRow.value = { ...defaultPreviewRow }
    }
  })

  const selected = computed(() => draft.value.widgets.find((w) => w.id === selectedId.value) ?? null)

  const showGenderColors = computed(
    () => selected.value?.type === 'ageGender' || selected.value?.type === 'name',
  )
  const showCareColors = computed(() => selected.value?.type === 'careLevel')
  const showBaseColor = computed(
    () => !!selected.value && !showGenderColors.value && !showCareColors.value,
  )

  const addOptions: DropdownOption[] = (Object.keys(widgetTypeLabels) as BedCardWidgetType[]).map(
    (k) => ({ label: widgetTypeLabels[k], key: k }),
  )

  const drag = reactive({
    id: null as string | null,
    ox: 0,
    oy: 0,
    startX: 0,
    startY: 0,
  })

  function selectWidget(id: string) {
    selectedId.value = id
  }

  function patchSelected(patch: Partial<BedCardWidget>) {
    const w = selected.value
    if (!w) return
    Object.assign(w, patch)
  }

  function patchSelectedStyle(patch: Record<string, unknown>) {
    const w = selected.value
    if (!w) return
    w.style = { ...(w.style ?? {}), ...patch }
  }

  function findRuleSet(
    style: BedCardWidgetStyle | undefined,
    field: string,
    eq: string,
  ): Partial<BedCardWidgetStyle> {
    return style?.rules?.find((r) => r.when.field === field && r.when.eq === eq)?.set ?? {}
  }

  function applyRulePatch(
    style: BedCardWidgetStyle | undefined,
    field: string,
    eq: string,
    patch: Partial<BedCardWidgetStyle>,
  ): BedCardWidgetStyle {
    const nextStyle = { ...(style ?? {}) }
    const rules = [...(nextStyle.rules ?? [])]
    const i = rules.findIndex((r) => r.when.field === field && r.when.eq === eq)
    const prev = i >= 0 ? { ...rules[i].set } : {}
    const next: Partial<BedCardWidgetStyle> = { ...prev, ...patch }
    for (const key of Object.keys(patch) as (keyof BedCardWidgetStyle)[]) {
      const v = patch[key]
      if (v == null || v === '') delete next[key]
    }
    if (Object.keys(next).length === 0) {
      if (i >= 0) rules.splice(i, 1)
    } else if (i >= 0) {
      rules[i] = { when: { field, eq }, set: next }
    } else {
      rules.push({ when: { field, eq }, set: next })
    }
    nextStyle.rules = rules
    return nextStyle
  }

  function ruleSet(field: string, eq: string): Partial<BedCardWidgetStyle> {
    return findRuleSet(selected.value?.style, field, eq)
  }

  function patchRuleSet(field: string, eq: string, patch: Partial<BedCardWidgetStyle>) {
    const w = selected.value
    if (!w) return
    w.style = applyRulePatch(w.style, field, eq, patch)
  }

  /** 从 solid / linear-gradient 里抽上下色，供选择器编辑 */
  function parseBgStops(bg: string | undefined): { top: string | null; bottom: string | null } {
    if (!bg) return { top: null, bottom: null }
    const hexes = bg.match(/#(?:[0-9a-fA-F]{3,8})\b/g)
    if (hexes && hexes.length >= 2) return { top: hexes[0], bottom: hexes[1] }
    if (hexes && hexes.length === 1) return { top: hexes[0], bottom: hexes[0] }
    const t = bg.trim()
    if (/^#|^rgb/i.test(t)) return { top: t, bottom: t }
    return { top: null, bottom: null }
  }

  function composeBg(top: string, bottom: string): string {
    return top === bottom ? top : `linear-gradient(180deg, ${top} 0%, ${bottom} 100%)`
  }

  function cardBgStops(eq: 'male' | 'female') {
    return parseBgStops(findRuleSet(draft.value.cardStyle, 'gender', eq).background)
  }

  function setCardBgStop(eq: 'male' | 'female', which: 'top' | 'bottom', color: string | null) {
    const cur = cardBgStops(eq)
    const fallback = which === 'top' ? cur.bottom : cur.top
    const top = which === 'top' ? color || fallback : cur.top || color
    const bottom = which === 'bottom' ? color || fallback : cur.bottom || color
    if (!top && !bottom) {
      draft.value.cardStyle = applyRulePatch(draft.value.cardStyle, 'gender', eq, {
        background: undefined,
      })
      return
    }
    const t = top || bottom!
    const b = bottom || top!
    draft.value.cardStyle = applyRulePatch(draft.value.cardStyle, 'gender', eq, {
      background: composeBg(t, b),
    })
  }

  function onPreviewGender(v: string | null) {
    if (!v) return
    previewRow.value = { ...previewRow.value, gender: v }
  }

  function onPreviewCare(v: string | null) {
    if (!v) return
    previewRow.value = {
      ...previewRow.value,
      careLevelCode: v,
      careLevel: carePreviewLabel[v] ?? v,
    }
  }

  function addWidget(key: string | number) {
    const type = String(key) as BedCardWidgetType
    if (!widgetTypeLabels[type]) return
    const w = createWidget(type, {
      x: 16 + (draft.value.widgets.length % 5) * 8,
      y: 16 + (draft.value.widgets.length % 5) * 8,
    })
    draft.value.widgets.push(w)
    selectedId.value = w.id
    message.success(`已添加「${widgetTypeLabels[type]}」`)
  }

  function removeSelected() {
    if (!selectedId.value) return
    const i = draft.value.widgets.findIndex((w) => w.id === selectedId.value)
    if (i < 0) return
    draft.value.widgets.splice(i, 1)
    selectedId.value = draft.value.widgets[0]?.id ?? null
  }

  function onPointerMove(e: PointerEvent) {
    if (!drag.id) return
    const w = draft.value.widgets.find((x) => x.id === drag.id)
    if (!w) return
    const dx = Math.round(e.clientX - drag.startX)
    const dy = Math.round(e.clientY - drag.startY)
    w.x = Math.max(0, Math.min(draft.value.width - 8, drag.ox + dx))
    w.y = Math.max(0, Math.min(draft.value.height - 8, drag.oy + dy))
  }

  function onPointerUp() {
    if (!drag.id) return
    drag.id = null
    window.removeEventListener('pointermove', onPointerMove)
    window.removeEventListener('pointerup', onPointerUp)
  }

  onBeforeUnmount(() => {
    window.removeEventListener('pointermove', onPointerMove)
    window.removeEventListener('pointerup', onPointerUp)
    drag.id = null
  })

  function onWidgetPointerDown(e: PointerEvent) {
    const el = (e.target as HTMLElement).closest('[data-widget-id]') as HTMLElement | null
    if (!el) return
    const id = el.dataset.widgetId
    if (!id) return
    selectedId.value = id
    const w = draft.value.widgets.find((x) => x.id === id)
    if (!w) return
    drag.id = w.id
    drag.startX = e.clientX
    drag.startY = e.clientY
    drag.ox = w.x
    drag.oy = w.y
    window.addEventListener('pointermove', onPointerMove)
    window.addEventListener('pointerup', onPointerUp)
  }

  function onCanvasPointerDown(e: PointerEvent) {
    if (!(e.target as HTMLElement).closest?.('[data-widget-id]')) {
      selectedId.value = null
    }
  }

  function onReset() {
    draft.value = cloneLayout(defaultBedCardLayout)
    selectedId.value = null
    message.info('已恢复默认模板')
  }

  function onSave() {
    layoutModel.value = cloneLayout(normalizeLayout(draft.value))
    show.value = false
    message.success('床卡布局已写入面板配置')
  }

  function onCancel() {
    show.value = false
  }

  return {
    draft,
    selectedId,
    previewRow,
    selected,
    showGenderColors,
    showCareColors,
    showBaseColor,
    addOptions,
    selectWidget,
    patchSelected,
    patchSelectedStyle,
    ruleSet,
    patchRuleSet,
    cardBgStops,
    setCardBgStop,
    onPreviewGender,
    onPreviewCare,
    addWidget,
    removeSelected,
    onWidgetPointerDown,
    onCanvasPointerDown,
    onPointerUp,
    onReset,
    onSave,
    onCancel,
  }
}
