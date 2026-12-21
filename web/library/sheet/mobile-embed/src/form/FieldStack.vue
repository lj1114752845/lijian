<script setup lang="ts">
import { computed } from 'vue'
import {
  isPresentationOmittedControlType,
  type TableSheetHostRuntime,
} from '@sheet/core'
import { useSheetEngine, type FieldViewModel } from './useSheetEngine'
import FieldRenderer from './FieldRenderer.vue'
import MobileTableSheets from './tableSheet/MobileTableSheets.vue'

defineProps<{
  tableRuntime?: TableSheetHostRuntime | null
  tableRevision?: number
  readonly?: boolean
}>()

const sheet = useSheetEngine()

type Segment =
  | { kind: 'group'; name: string; fields: FieldViewModel[] }
  | { kind: 'table'; code: string; caption: string }

/**
 * 按父文书 fieldOrder 穿插普通项与 TableSheet，保证明细落在项目顺序位置，
 * 与父字段同一视觉流。
 */
const segments = computed((): Segment[] => {
  const out: Segment[] = []
  let buf: FieldViewModel[] = []
  let bufName = ''

  const flush = () => {
    if (!buf.length) return
    out.push({ kind: 'group', name: bufName, fields: buf })
    buf = []
    bufName = ''
  }

  for (const code of sheet.state.fieldOrder) {
    const vm = sheet.state.fields[code]
    if (!vm) continue
    if (vm.ui.visible === 0) continue
    const ct = vm.item.controlType
    if (ct === 'TableSheet') {
      flush()
      out.push({
        kind: 'table',
        code: vm.code,
        caption: vm.item.caption || vm.code,
      })
      continue
    }
    if (isPresentationOmittedControlType(ct)) continue
    const name = (vm.item.groupName ?? '').trim()
    if (buf.length && name !== bufName) flush()
    if (!buf.length) bufName = name
    buf.push(vm)
  }
  flush()
  return out
})

async function onUpdate(
  code: string,
  value: string | null,
  text?: string | null,
  additionalText?: string | null,
): Promise<void> {
  await sheet.setValue(code, value, text, additionalText)
}
</script>

<template>
  <div class="field-stack">
    <template v-for="(seg, si) in segments" :key="`${seg.kind}-${si}-${seg.kind === 'table' ? seg.code : seg.name}`">
      <section v-if="seg.kind === 'group'" class="group">
        <h3 v-if="seg.name" class="group-title">{{ seg.name }}</h3>
        <FieldRenderer
          v-for="vm in seg.fields"
          :key="vm.code"
          :vm="vm"
          @update="(v, t, a) => onUpdate(vm.code, v, t, a)"
        />
      </section>
      <MobileTableSheets
        v-else-if="seg.kind === 'table'"
        :runtime="tableRuntime ?? null"
        :parent-code="seg.code"
        :caption="seg.caption"
        :revision="tableRevision ?? 0"
        :readonly="readonly"
      />
    </template>
  </div>
</template>

<style scoped>
.field-stack {
  padding: 12px 12px 28px;
}
.group {
  margin-bottom: 12px;
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.05);
}
.group-title {
  margin: 0;
  padding: 14px 14px 2px;
  font-size: 15px;
  font-weight: 700;
  color: #101828;
  background: transparent;
}
</style>
