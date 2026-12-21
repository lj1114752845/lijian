<script setup lang="ts">
/**
 * 配置态左侧字段列表默认 UI（宿主未提供 #item-rail 时使用）。
 * 三态：可插入 / 已插入 / 不可插入（非 CE 可绑类型，如 DataSource）。
 */
import { NAlert, NButton, NSpace, NText } from 'naive-ui'
import {
  isCeBindableControlType,
  isHiddenControlType,
  isTableSheetControlType,
  readChildSheetCode,
  type CeConceptAlignment,
  type ChildSheetSource,
  type SheetConfigData,
  type SheetItemData,
} from '@sheet/core'

const props = defineProps<{
  items: SheetItemData[]
  config?: SheetConfigData | null
  highlightedCode?: string | null
  alignment: CeConceptAlignment
  insertItem: (item: SheetItemData) => boolean | Promise<boolean>
  /** 有则可插入已配 childSheetCode 的 TableSheet（插入时按需 loadConfig） */
  childSheetSource?: ChildSheetSource | null
}>()

function railState(it: SheetItemData): 'insertable' | 'inserted' | 'unbindable' {
  if (isTableSheetControlType(it.controlType)) {
    const childCode = readChildSheetCode(it)
    if (!childCode) return 'unbindable'
    if (!props.childSheetSource) return 'unbindable'
    if (props.alignment.missingInCe.includes(it.code)) return 'insertable'
    return 'inserted'
  }
  if (!isCeBindableControlType(it.controlType)) return 'unbindable'
  if (props.alignment.missingInCe.includes(it.code)) return 'insertable'
  return 'inserted'
}

function statusText(it: SheetItemData): string {
  const s = railState(it)
  if (s === 'unbindable') {
    if (isHiddenControlType(it.controlType)) return '隐藏存储（不插版式）'
    if (isTableSheetControlType(it.controlType)) {
      if (!readChildSheetCode(it)) return '先选子文书'
      if (!props.childSheetSource) return '未接子文书源'
    }
    return '不可插入'
  }
  if (s === 'inserted') return '已插入'
  return it.controlType
}

function onInsert(it: SheetItemData) {
  void Promise.resolve(props.insertItem(it))
}
</script>

<template>
  <div class="ce-item-rail">
    <NSpace vertical :size="8">
      <div>
        <NText strong>SheetItem</NText>
        <NText v-if="config?.name" depth="3" style="margin-left: 6px">{{ config.name }}</NText>
      </div>
      <NText depth="3" style="font-size: 12px">未插入的可点选插入；已插入 / 不可绑类型不可再选</NText>
      <NAlert v-if="!items.length" type="warning" :bordered="false">
        暂无字段。请向 CeSheetDesigner 传入 config（含 items）或 items。
      </NAlert>
      <NButton
        v-for="it in items"
        :key="it.code"
        block
        secondary
        :type="highlightedCode === it.code ? 'primary' : 'default'"
        :disabled="railState(it) !== 'insertable'"
        :strong="highlightedCode === it.code"
        class="ce-item-rail__btn"
        @mousedown.prevent
        @click="onInsert(it)"
      >
        <div class="ce-item-rail__item">
          <NText code style="font-size: 11px">{{ it.code }}</NText>
          <NText>{{ it.caption }}</NText>
          <NText depth="3" style="font-size: 11px">{{ statusText(it) }}</NText>
        </div>
      </NButton>
    </NSpace>
  </div>
</template>

<style scoped>
.ce-item-rail {
  padding: 12px;
  box-sizing: border-box;
}
.ce-item-rail__btn {
  height: auto;
  padding: 8px 10px;
  justify-content: flex-start;
}
.ce-item-rail__btn :deep(.n-button__content) {
  width: 100%;
  justify-content: flex-start;
  text-align: left;
}
.ce-item-rail__item {
  display: grid;
  gap: 2px;
  width: 100%;
  text-align: left;
  justify-items: start;
}
</style>
