<script setup lang="ts">
/**
 * 配置态排版条：naive-ui 控件 + CE command。
 * 根节点挂 EDITOR_COMPONENT=MENU；弹层 to 挂回本容器，避免 teleport 到 body 导致 CE 失焦。
 * mousedown.prevent：点工具栏时阻止编辑器失焦（富文本工具栏常规做法）。
 */
import { computed, ref } from 'vue'
import {
  NButton,
  NButtonGroup,
  NColorPicker,
  NDivider,
  NInput,
  NPopover,
  NSelect,
  NSpace,
  NText,
} from 'naive-ui'
import {
  EDITOR_COMPONENT,
  EditorComponent,
  ListStyle,
  ListType,
  TitleLevel,
} from '@hufe921/canvas-editor'
import type { CanvasEditorInstance } from '../adapter/createCanvasEditorHandle'

const props = defineProps<{
  editor: CanvasEditorInstance | null
  disabled?: boolean
  /** 显示「页眉 / 正文」区切换；仅文书版式需要，床位卡等布局不传 */
  showZoneSwitch?: boolean
  /**
   * 由宿主接管区切换。页眉区为空时需先补一个可编辑段落
   * （空页眉高度为 0，CE 点不出光标），故把动作交给拿到 handle 的宿主做。
   */
  requestZone?: (zone: 'header' | 'main') => void
}>()

const fmtRoot = ref<HTMLElement | null>(null)
const menuBind = { [EDITOR_COMPONENT]: EditorComponent.MENU }

const FONT_SIZES = [10, 12, 14, 16, 18, 20, 22, 24, 28, 32]
const GRID = Array.from({ length: 8 }, (_, i) => i + 1)

const sizeValue = ref<number | null>(null)
const titleValue = ref<string | null>('body')
const colorValue = ref('#000000')
const watermarkText = ref('内部资料')
const tableHover = ref({ row: 0, col: 0 })

const sizeOptions = FONT_SIZES.map((s) => ({ label: String(s), value: s }))
const titleOptions = [
  { label: '正文', value: 'body' },
  { label: '标题 1', value: TitleLevel.FIRST },
  { label: '标题 2', value: TitleLevel.SECOND },
  { label: '标题 3', value: TitleLevel.THIRD },
  { label: '标题 4', value: TitleLevel.FOURTH },
  { label: '标题 5', value: TitleLevel.FIFTH },
  { label: '标题 6', value: TitleLevel.SIXTH },
]

const dis = computed(() => !!props.disabled || !props.editor)

/** 弹层挂到带 MENU 标记的根上；未挂载时 false=不 teleport */
const popTo = computed(() => fmtRoot.value ?? false)

function cmd() {
  return props.editor?.command
}

function run(fn: (() => void) | undefined) {
  if (dis.value || !fn) return
  fn()
}

function onSize(v: number | null) {
  if (dis.value || v == null) return
  sizeValue.value = v
  cmd()?.executeSize?.(v)
}

function onTitle(v: string | null) {
  if (dis.value) return
  titleValue.value = v
  if (!v || v === 'body') cmd()?.executeTitle?.(null)
  else cmd()?.executeTitle?.(v)
}

function onColor(v: string) {
  if (dis.value) return
  colorValue.value = v
  cmd()?.executeColor?.(v)
}

function onAlign(flex: 'left' | 'center' | 'right' | 'alignment') {
  cmd()?.executeRowFlex?.(flex)
}

function onOrderedList() {
  cmd()?.executeList?.(ListType.OL, ListStyle.DECIMAL)
}

function onSeparator() {
  cmd()?.executeSeparator?.([0])
}

function onPageBreak() {
  cmd()?.executePageBreak?.()
}

/**
 * 切换编辑区：页眉（每页重复）/ 正文。
 * 空页眉高度为 0，CE 的 Zone.setZone 只校验 editable/disabled、不校验高度，
 * 可直接跳入；但空页眉没有行，点不出光标，故「先补齐页眉区」交给宿主统一处理
 * （传了 requestZone 时走宿主，未传时退回裸命令，仅用于无页眉需求的场景）。
 */
function focusZone(zone: 'header' | 'main') {
  if (dis.value) return
  if (props.requestZone) {
    props.requestZone(zone)
    return
  }
  const c = cmd() as unknown as { executeSetZone?: (z: string) => void } | undefined
  if (typeof c?.executeSetZone === 'function') c.executeSetZone(zone)
}

function applyWatermark() {
  const data = watermarkText.value.trim()
  if (!data) return
  cmd()?.executeAddWatermark?.({
    data,
    color: '#c0c0c0',
    opacity: 0.3,
    size: 120,
    font: 'Microsoft YaHei',
  })
}

function clearWatermark() {
  cmd()?.executeDeleteWatermark?.()
}

function insertTable(row: number, col: number) {
  if (dis.value || row < 1 || col < 1) return
  cmd()?.executeInsertTable?.(row, col)
  tableHover.value = { row: 0, col: 0 }
}

function cellCls(r: number, c: number) {
  return r <= tableHover.value.row && c <= tableHover.value.col ? 'ce-fmt__cell--hi' : ''
}

/** 挡 CE 失焦，但不挡 input/textarea 聚焦（水印文案等） */
function onFmtMouseDown(e: MouseEvent) {
  const el = e.target as HTMLElement | null
  if (el?.closest?.('input, textarea, select, [contenteditable="true"]')) return
  e.preventDefault()
}
</script>

<template>
  <div ref="fmtRoot" class="ce-fmt" v-bind="menuBind" @mousedown="onFmtMouseDown">
    <NSpace :size="8" align="center" :wrap="true">
      <NButtonGroup size="tiny">
        <NButton quaternary :disabled="dis" title="撤销" @click="run(cmd()?.executeUndo)">↶</NButton>
        <NButton quaternary :disabled="dis" title="重做" @click="run(cmd()?.executeRedo)">↷</NButton>
      </NButtonGroup>

      <template v-if="showZoneSwitch">
        <NDivider vertical />

        <NButtonGroup size="tiny">
          <NButton
            quaternary
            :disabled="dis"
            title="编辑页眉（每页重复）；尚未配置页眉时点击会插入标准页眉"
            @click="focusZone('header')"
          >
            页眉
          </NButton>
          <NButton quaternary :disabled="dis" title="回到正文" @click="focusZone('main')">
            正文
          </NButton>
        </NButtonGroup>
      </template>

      <NDivider vertical />

      <NSelect
        v-model:value="sizeValue"
        size="tiny"
        :options="sizeOptions"
        :disabled="dis"
        :to="popTo"
        placeholder="字号"
        clearable
        style="width: 88px"
        @update:value="onSize"
      />
      <NButtonGroup size="tiny">
        <NButton quaternary :disabled="dis" title="增大字号" @click="run(cmd()?.executeSizeAdd)">A+</NButton>
        <NButton quaternary :disabled="dis" title="减小字号" @click="run(cmd()?.executeSizeMinus)">A-</NButton>
      </NButtonGroup>

      <NDivider vertical />

      <NButtonGroup size="tiny">
        <NButton class="ce-fmt__b" quaternary :disabled="dis" title="加粗" @click="run(cmd()?.executeBold)">
          B
        </NButton>
        <NButton class="ce-fmt__i" quaternary :disabled="dis" title="斜体" @click="run(cmd()?.executeItalic)">
          I
        </NButton>
        <NButton class="ce-fmt__u" quaternary :disabled="dis" title="下划线" @click="run(cmd()?.executeUnderline)">
          U
        </NButton>
        <NButton class="ce-fmt__s" quaternary :disabled="dis" title="删除线" @click="run(cmd()?.executeStrikeout)">
          S
        </NButton>
        <NButton quaternary :disabled="dis" title="上标" @click="run(cmd()?.executeSuperscript)">X²</NButton>
        <NButton quaternary :disabled="dis" title="下标" @click="run(cmd()?.executeSubscript)">X₂</NButton>
      </NButtonGroup>

      <NPopover trigger="click" placement="bottom" :disabled="dis" :to="popTo">
        <template #trigger>
          <NButton size="tiny" quaternary :disabled="dis" title="字体颜色">
            <span class="ce-fmt__color-swatch" :style="{ background: colorValue }" />
            颜色
          </NButton>
        </template>
        <div class="ce-fmt__color-pop" @mousedown="onFmtMouseDown">
          <NColorPicker
            v-model:value="colorValue"
            :modes="['hex']"
            :show-alpha="false"
            :disabled="dis"
            :to="popTo"
            @update:value="onColor"
          />
        </div>
      </NPopover>

      <NSelect
        v-model:value="titleValue"
        size="tiny"
        :options="titleOptions"
        :disabled="dis"
        :to="popTo"
        placeholder="标题"
        style="width: 100px"
        @update:value="onTitle"
      />

      <NDivider vertical />

      <NButtonGroup size="tiny">
        <NButton quaternary :disabled="dis" title="左对齐" @click="onAlign('left')">左</NButton>
        <NButton quaternary :disabled="dis" title="居中" @click="onAlign('center')">中</NButton>
        <NButton quaternary :disabled="dis" title="右对齐" @click="onAlign('right')">右</NButton>
        <NButton quaternary :disabled="dis" title="两端对齐" @click="onAlign('alignment')">齐</NButton>
      </NButtonGroup>

      <NButton size="tiny" quaternary :disabled="dis" title="有序列表" @click="onOrderedList">1.</NButton>

      <NDivider vertical />

      <NPopover trigger="click" placement="bottom-start" :disabled="dis" :to="popTo">
        <template #trigger>
          <NButton size="tiny" quaternary :disabled="dis" title="插入表格">表格</NButton>
        </template>
        <div class="ce-fmt__table-pop" @mousedown="onFmtMouseDown">
          <div class="ce-fmt__table-grid">
            <template v-for="r in GRID" :key="'row' + r">
              <button
                v-for="c in GRID"
                :key="r + '-' + c"
                type="button"
                class="ce-fmt__cell"
                :class="cellCls(r, c)"
                @mouseenter="tableHover = { row: r, col: c }"
                @click="insertTable(r, c)"
              />
            </template>
          </div>
          <NText depth="3" style="display: block; text-align: center; margin-top: 6px; font-size: 12px">
            {{ tableHover.row && tableHover.col ? `${tableHover.row} × ${tableHover.col}` : '选择行列' }}
          </NText>
          <NSpace justify="center" :size="4" style="margin-top: 6px">
            <NButton size="tiny" @click="insertTable(2, 2)">2×2</NButton>
            <NButton size="tiny" @click="insertTable(3, 3)">3×3</NButton>
            <NButton size="tiny" @click="insertTable(4, 4)">4×4</NButton>
          </NSpace>
        </div>
      </NPopover>

      <NButton size="tiny" quaternary :disabled="dis" title="分割线" @click="onSeparator">―</NButton>
      <NButton size="tiny" quaternary :disabled="dis" title="分页符" @click="onPageBreak">分页</NButton>

      <NPopover trigger="click" placement="bottom" :disabled="dis" :to="popTo">
        <template #trigger>
          <NButton size="tiny" quaternary :disabled="dis" title="水印">水印</NButton>
        </template>
        <div class="ce-fmt__wm" @mousedown="onFmtMouseDown">
          <NInput v-model:value="watermarkText" size="small" placeholder="水印文字" />
          <NSpace style="margin-top: 8px" :size="8">
            <NButton size="tiny" type="primary" @click="applyWatermark">应用</NButton>
            <NButton size="tiny" @click="clearWatermark">清除</NButton>
          </NSpace>
        </div>
      </NPopover>
    </NSpace>
  </div>
</template>

<style scoped>
.ce-fmt {
  position: relative;
  z-index: 5;
  padding: 6px 10px;
  border-bottom: 1px solid var(--color-border, var(--n-border-color, #e5e7eb));
  background: var(--color-surface, var(--n-color, #fafafa));
  user-select: none;
}
.ce-fmt__b {
  font-weight: 700;
}
.ce-fmt__i {
  font-style: italic;
}
.ce-fmt__u {
  text-decoration: underline;
}
.ce-fmt__s {
  text-decoration: line-through;
}
.ce-fmt__color-swatch {
  display: inline-block;
  width: 12px;
  height: 12px;
  margin-right: 4px;
  border: 1px solid #cbd5e1;
  border-radius: 2px;
  vertical-align: -1px;
}
.ce-fmt__color-pop {
  width: 220px;
}
.ce-fmt__wm {
  width: 220px;
}
.ce-fmt__table-pop {
  padding: 2px;
}
.ce-fmt__table-grid {
  display: grid;
  grid-template-columns: repeat(8, 16px);
  gap: 2px;
}
.ce-fmt__cell {
  width: 16px;
  height: 16px;
  padding: 0;
  border: 1px solid #d1d5db;
  border-radius: 2px;
  background: #fff;
  cursor: pointer;
}
.ce-fmt__cell--hi {
  background: #c7d2fe;
  border-color: #6366f1;
}
</style>
