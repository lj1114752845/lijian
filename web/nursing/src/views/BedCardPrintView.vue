<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NEmpty,
  NInput,
  NSpace,
  NText,
  useMessage,
} from 'naive-ui'
import LabelCanvas from '../components/label/LabelCanvas.vue'
import WardPicker from '../components/WardPicker.vue'
import { loadBedCardLabelLayout } from '../composables/useLabelLayout'
import { useWorkingWard } from '../composables/useWorkingWard'
import {
  A4_HEIGHT_MM,
  A4_WIDTH_MM,
  bedNosToRows,
  calcA4Grid,
  paginateRows,
  parseBedNos,
} from '../label/a4Sheet'
import { printLabelLayoutsOnA4 } from '../label/printLabel'
import type { LabelLayout } from '../types/labelLayout'

const message = useMessage()
const { wardCode, loadWards } = useWorkingWard()

const printing = ref(false)
/** 多床号：一行一个，或逗号/顿号/空格分隔 */
const bedNosRaw = ref('')
const layout = ref<LabelLayout | null>(null)
const layoutHint = ref('')

const bedNos = computed(() => parseBedNos(bedNosRaw.value))
const previewRows = computed(() => bedNosToRows(bedNos.value))

const grid = computed(() =>
  layout.value
    ? calcA4Grid(layout.value)
    : { cols: 1, rows: 1, perPage: 1, marginMm: 5, gapMm: 4 },
)

const pages = computed(() => paginateRows(previewRows.value, grid.value.perPage))

async function loadLayout() {
  const r = await loadBedCardLabelLayout(wardCode.value || null)
  layout.value = r.layout
  layoutHint.value = r.fromServer
    ? r.scope === 'WARD'
      ? `病区模板（${r.wardCode}）`
      : '全院默认模板'
    : '系统内置模板（尚未保存过）'
}

watch(wardCode, () => {
  void loadLayout()
})

onMounted(async () => {
  await loadWards()
  await loadLayout()
})

async function onPrint() {
  if (!bedNos.value.length) {
    message.warning('请输入至少一个床号')
    return
  }
  if (!layout.value) {
    message.warning('布局未加载')
    return
  }
  printing.value = true
  try {
    await printLabelLayoutsOnA4(layout.value, bedNosToRows(bedNos.value))
  } catch (e) {
    message.error(e instanceof Error ? e.message : '打印失败')
  } finally {
    printing.value = false
  }
}
</script>

<template>
  <div class="page page-fill print-page">
    <NCard :bordered="false" title="床位卡打印" class="head">
      <template #header-extra>
        <NSpace align="center">
          <WardPicker />
          <NButton
            type="primary"
            :disabled="!bedNos.length"
            :loading="printing"
            @click="onPrint"
          >
            打印到 A4
          </NButton>
        </NSpace>
      </template>
      <div class="toolbar">
        <NInput
          v-model:value="bedNosRaw"
          type="textarea"
          :rows="3"
          clearable
          placeholder="输入床号，一行一个；也可用逗号、顿号或空格分隔"
          class="beds-input"
        />
        <NText depth="3" class="hint">
          A4 竖版排布后裁剪。当前卡片 {{ layout?.widthMm ?? '—' }}×{{ layout?.heightMm ?? '—' }} mm，
          每页约 {{ grid.cols }}×{{ grid.rows }}＝{{ grid.perPage }} 张
          <template v-if="bedNos.length">
            · 已输入 {{ bedNos.length }} 个 · 共 {{ pages.length }} 页
          </template>
          。布局：{{ layoutHint }}
        </NText>
      </div>
    </NCard>

    <NCard size="small" title="A4 预览" class="preview-card">
      <template v-if="layout && previewRows.length">
        <div class="a4-scroller">
          <div
            v-for="(pageRows, pi) in pages"
            :key="pi"
            class="a4-page"
            :style="{
              width: `${A4_WIDTH_MM}mm`,
              height: `${A4_HEIGHT_MM}mm`,
              padding: `${grid.marginMm}mm`,
            }"
          >
            <div
              class="a4-grid"
              :style="{
                gridTemplateColumns: `repeat(${grid.cols}, ${layout.widthMm}mm)`,
                gridAutoRows: `${layout.heightMm}mm`,
                gap: `${grid.gapMm}mm`,
              }"
            >
              <div
                v-for="(row, i) in pageRows"
                :key="`${pi}-${i}-${row.bedNo}`"
                class="a4-cell"
                :style="{ width: `${layout.widthMm}mm`, height: `${layout.heightMm}mm` }"
              >
                <LabelCanvas :layout="layout" :row="row" unit="mm" />
              </div>
            </div>
            <NText depth="3" class="page-no">第 {{ pi + 1 }} / {{ pages.length }} 页</NText>
          </div>
        </div>
      </template>
      <NEmpty v-else description="请输入床号以预览 A4 排布" />
    </NCard>
  </div>
</template>

<style scoped>
.print-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}
.head {
  flex: 0 0 auto;
}
.toolbar {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.beds-input {
  max-width: 520px;
}
.hint {
  display: block;
  line-height: 1.45;
}
.preview-card {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
}
.a4-scroller {
  display: flex;
  flex-direction: column;
  gap: 16px;
  align-items: flex-start;
  overflow: auto;
  padding: 8px 0;
}
.a4-page {
  position: relative;
  box-sizing: border-box;
  background: #fff;
  box-shadow: 0 1px 6px rgba(15, 40, 70, 0.12);
  flex-shrink: 0;
}
.a4-grid {
  display: grid;
  width: max-content;
  /* gap 由内联 style 按 A4_GAP_MM 设置 */
}
.a4-cell {
  box-sizing: border-box;
  overflow: hidden;
  outline: 0.2mm dashed #c5d0da;
  outline-offset: -0.1mm;
  background: #fff;
}
.page-no {
  position: absolute;
  right: 8px;
  bottom: 4px;
  font-size: 12px;
}
</style>
