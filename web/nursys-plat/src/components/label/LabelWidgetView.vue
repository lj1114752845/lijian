<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import JsBarcode from 'jsbarcode'
import QRCode from 'qrcode'
import { mmToPx } from '../../label/mm'
import { isRowEmpty, rowValue } from '../../label/row'
import { labelScanPayload } from '../../label/scanPayload'
import type { LabelRow, LabelWidget } from '../../types/labelLayout'

const props = defineProps<{
  widget: LabelWidget
  row: LabelRow
  design?: boolean
  selected?: boolean
  /** 打印态用 mm；设计/预览用 px */
  unit?: 'px' | 'mm'
}>()

defineEmits<{ select: [] }>()

const qrSrc = ref('')
const barcodeSvg = ref<SVGSVGElement | null>(null)

const payload = computed(() => {
  if (props.widget.type === 'text') return (props.widget.text ?? '').trim()
  return rowValue(props.row, props.widget.bind)
})

const showHumanText = computed(() => props.widget.showText !== false)

const boxStyle = computed(() => {
  const w = props.widget
  const u = props.unit === 'mm' ? 'mm' : 'px'
  const x = u === 'mm' ? w.x : mmToPx(w.x)
  const y = u === 'mm' ? w.y : mmToPx(w.y)
  const width = u === 'mm' ? w.w : mmToPx(w.w)
  const height = u === 'mm' ? w.h : mmToPx(w.h)
  const fontMm = w.style?.fontSizeMm ?? 3.5
  return {
    left: `${x}${u}`,
    top: `${y}${u}`,
    width: `${width}${u}`,
    height: `${height}${u}`,
    fontSize: u === 'mm' ? `${fontMm}mm` : `${mmToPx(fontMm)}px`,
    fontWeight: w.style?.fontWeight ?? 500,
    color: w.style?.color ?? '#111',
    textAlign: w.style?.textAlign ?? 'left',
    WebkitLineClamp: w.style?.lineClamp && w.style.lineClamp > 0 ? w.style.lineClamp : undefined,
  } as Record<string, string | number | undefined>
})

const visible = computed(() => {
  if (props.design) return true
  if (props.widget.type === 'text') return !isRowEmpty(payload.value)
  return !isRowEmpty(payload.value)
})

const placeholder = computed(() => {
  if (!props.design) return ''
  return payload.value || props.widget.label || props.widget.bind || props.widget.type
})

async function renderQr() {
  if (props.widget.type !== 'qrcode') {
    qrSrc.value = ''
    return
  }
  const text = labelScanPayload(payload.value || (props.design ? 'PREVIEW' : ''))
  if (!text) {
    qrSrc.value = ''
    return
  }
  try {
    qrSrc.value = await QRCode.toDataURL(text, {
      margin: 0,
      errorCorrectionLevel: 'M',
      width: 256,
      color: { dark: '#000000', light: '#ffffff' },
    })
  } catch {
    qrSrc.value = ''
  }
}

function renderBarcode() {
  if (props.widget.type !== 'barcode' || !barcodeSvg.value) return
  const text = labelScanPayload(payload.value || (props.design ? '000000' : ''))
  barcodeSvg.value.innerHTML = ''
  if (!text) return
  try {
    JsBarcode(barcodeSvg.value, text, {
      format: 'CODE128',
      displayValue: false,
      margin: 0,
      width: 1.5,
      height: 40,
      background: 'transparent',
    })
  } catch {
    barcodeSvg.value.innerHTML = ''
  }
}

watch(() => [props.widget.type, props.widget.bind, props.widget.text, payload.value], () => {
  void renderQr()
  renderBarcode()
}, { immediate: true })

onMounted(() => {
  void renderQr()
  renderBarcode()
})

watch(barcodeSvg, () => renderBarcode())
</script>

<template>
  <div
    v-if="visible"
    class="lw"
    :data-widget-id="widget.id"
    :class="[`type-${widget.type}`, { selected, design, clamp: !!widget.style?.lineClamp }]"
    :style="boxStyle"
    @pointerdown.stop="$emit('select')"
  >
    <template v-if="widget.type === 'qrcode'">
      <div class="code-stack">
        <img v-if="qrSrc" class="qr" :src="qrSrc" alt="" />
        <span v-else class="ph">{{ placeholder }}</span>
        <span v-if="showHumanText" class="human">{{ payload || placeholder }}</span>
      </div>
    </template>

    <template v-else-if="widget.type === 'barcode'">
      <div class="code-stack">
        <svg ref="barcodeSvg" class="bar" />
        <span v-if="showHumanText" class="human">{{ payload || placeholder }}</span>
      </div>
    </template>

    <template v-else>
      <span class="text">{{ payload || placeholder }}</span>
    </template>
  </div>
</template>

<style scoped>
.lw {
  position: absolute;
  overflow: hidden;
  box-sizing: border-box;
  cursor: default;
  user-select: none;
  line-height: 1.15;
}

.lw.design {
  outline: 1px dashed rgba(30, 80, 160, 0.4);
  cursor: move;
}

.lw.selected {
  outline: 1.5px solid var(--color-primary);
}

.lw.clamp .text {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  overflow: hidden;
  white-space: normal;
}

.text {
  display: block;
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
  width: 100%;
  height: 100%;
}

.code-stack {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  gap: 0.15em;
}

.qr {
  flex: 1 1 auto;
  min-height: 0;
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
}

.bar {
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  max-height: 100%;
}

.human {
  flex: 0 0 auto;
  font-size: 0.85em;
  line-height: 1.1;
  text-align: center;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.ph {
  opacity: 0.45;
  font-size: 0.75em;
}
</style>
