<script setup lang="ts">
/**
 * 移动端 TableSheet：内嵌父文书字段流；行内控件走 FieldRenderer（与父单同映射）。
 */
import { computed, reactive, watch } from 'vue'
import { showToast } from 'vant'
import {
  isCeBindableControlType,
  type SheetEngine,
  type TableSheetHostRuntime,
} from '@sheet/core'
import FieldRenderer from '../FieldRenderer.vue'
import type { FieldViewModel } from '../useSheetEngine'
import { fieldViewOf } from './rowFieldVm'

const props = defineProps<{
  runtime: TableSheetHostRuntime | null
  parentCode: string
  caption: string
  revision: number
  readonly?: boolean
}>()

type RowView = {
  rowId: string
  engine: SheetEngine
  fields: FieldViewModel[]
}

const local = reactive({ rows: [] as RowView[] })

function columnCodes(engine: SheetEngine): string[] {
  return engine
    .getItems()
    .filter((i) => isCeBindableControlType(i.controlType))
    .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
    .map((i) => i.code)
}

function snapRows(): RowView[] {
  const sess = props.runtime?.sessionMap[props.parentCode]
  if (!sess) return []
  return sess.rows.map((r) => {
    const fields: FieldViewModel[] = []
    for (const code of columnCodes(r.engine)) {
      const vm = fieldViewOf(r.engine, code)
      if (!vm || vm.ui.visible === 0) continue
      fields.push(vm)
    }
    return { rowId: r.rowId, engine: r.engine, fields }
  })
}

function refresh(): void {
  local.rows = snapRows()
}

watch(
  () => [props.runtime, props.revision, props.parentCode] as const,
  () => refresh(),
  { immediate: true },
)

const canEdit = computed(() => !props.readonly && !!props.runtime?.canEditRows)

async function onAdd(): Promise<void> {
  const ok = await props.runtime?.addRow(props.parentCode)
  if (!ok) showToast('加行失败')
  else refresh()
}

async function onDelete(rowId: string): Promise<void> {
  const ok = await props.runtime?.deleteRow(rowId)
  if (!ok) showToast('删除失败')
  else refresh()
}

async function onUpdate(
  row: RowView,
  code: string,
  value: string | null,
  text?: string | null,
  additionalText?: string | null,
): Promise<void> {
  await row.engine.setFieldValue(code, value, text, additionalText)
  // 脚本可能改同行列；整行重抓
  const fields: FieldViewModel[] = []
  for (const c of columnCodes(row.engine)) {
    const vm = fieldViewOf(row.engine, c)
    if (!vm || vm.ui.visible === 0) continue
    fields.push(vm)
  }
  row.fields = fields
}
</script>

<template>
  <section class="ts-inline">
    <h3 class="ts-title">{{ caption }}</h3>

    <div v-if="!local.rows.length" class="ts-empty">
      <span>暂无明细</span>
      <button v-if="canEdit" type="button" class="ts-link" @click="onAdd">添加一条</button>
    </div>

    <div v-for="(row, ri) in local.rows" :key="row.rowId" class="ts-row">
      <div class="ts-row-bar">
        <span class="ts-row-idx">{{ ri + 1 }}</span>
        <button
          v-if="canEdit"
          type="button"
          class="ts-link ts-link--danger"
          @click="onDelete(row.rowId)"
        >
          删除
        </button>
      </div>
      <FieldRenderer
        v-for="vm in row.fields"
        :key="`${row.rowId}-${vm.code}`"
        :vm="vm"
        @update="(v, t, a) => onUpdate(row, vm.code, v, t, a)"
      />
    </div>

    <div v-if="canEdit && local.rows.length" class="ts-foot">
      <button type="button" class="ts-link" @click="onAdd">+ 添加一条</button>
    </div>
  </section>
</template>

<style scoped>
.ts-inline {
  margin-bottom: 10px;
}
.ts-title {
  margin: 0;
  padding: 10px 14px 6px;
  font-size: 13px;
  font-weight: 700;
  color: #5b6b7c;
  background: #f5f7fa;
}
.ts-empty {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px;
  background: #fff;
  border-bottom: 1px solid #eef0f3;
  font-size: 14px;
  color: #8494a1;
}
.ts-row {
  background: #fff;
  border-bottom: 8px solid #f5f7fa;
}
.ts-row-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px 0;
}
.ts-row-idx {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 22px;
  padding: 0 6px;
  border-radius: 11px;
  background: #eef3f8;
  color: #5b6b7c;
  font-size: 12px;
  font-weight: 600;
}
.ts-link {
  border: 0;
  background: none;
  padding: 0;
  font-size: 13px;
  color: #1989fa;
  cursor: pointer;
}
.ts-link--danger {
  color: #ee0a24;
}
.ts-foot {
  padding: 12px 14px;
  background: #fff;
  border-bottom: 1px solid #eef0f3;
}
</style>
