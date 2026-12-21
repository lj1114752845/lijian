<script setup lang="ts">
/**
 * 布局结构侧栏：树 = 真相；开放增删改序；基础属性可改。
 */
import { computed, h, onMounted, ref, watch } from 'vue'
import type { TreeOption } from 'naive-ui'
import {
  NButton,
  NButtonGroup,
  NColorPicker,
  NDescriptions,
  NDescriptionsItem,
  NDivider,
  NDropdown,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NScrollbar,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  NText,
  NTree,
} from 'naive-ui'
import {
  LAYOUT_TYPE_LABEL,
  allowedChildTypes,
  cloneStructure,
  createDefaultLayoutStructure,
  createEmptyChild,
  editableFieldsForType,
  findStructureNode,
  findStructureParent,
  insertStructureChild,
  moveStructureNode,
  preferDefaultSelectionKey,
  readEditableValue,
  removeStructureNode,
  writeEditableValue,
  type LayoutStructureNode,
  type LayoutStructureType,
  type PropFieldSpec,
} from '@lijian/temp-chart-core'

const props = defineProps<{
  modelValue: LayoutStructureNode
}>()

const emit = defineEmits<{
  'update:modelValue': [LayoutStructureNode]
  select: [key: string]
  change: []
}>()

const draft = ref(cloneStructure(props.modelValue))
const selectedKey = ref(preferDefaultSelectionKey(draft.value))
const selectedKeys = computed(() => [selectedKey.value])
const expandedKeys = ref<Array<string | number>>([
  draft.value.id,
  ...(draft.value.children ?? []).slice(0, 3).map((c) => c.id),
])
const treeEpoch = ref(0)

watch(
  () => props.modelValue,
  (v) => {
    draft.value = cloneStructure(v)
    treeEpoch.value++
    if (!findStructureNode(draft.value, selectedKey.value)) {
      selectedKey.value = preferDefaultSelectionKey(draft.value)
    }
  },
)

const selected = computed(
  () => findStructureNode(draft.value, selectedKey.value) ?? draft.value,
)
const selectedParent = computed(() =>
  findStructureParent(draft.value, selectedKey.value),
)

function emitSelect() {
  emit('select', selectedKey.value)
}
function commitTree() {
  treeEpoch.value++
  emit('update:modelValue', cloneStructure(draft.value))
  emit('change')
}

onMounted(emitSelect)
watch(selectedKey, emitSelect)

function toTreeOption(n: LayoutStructureNode): TreeOption {
  const children = (n.children ?? []).map(toTreeOption)
  // naive-ui 运行时支持 label 为 VNode 渲染函数；类型定义偏窄
  return {
    key: n.id,
    label: (() =>
      h('span', { class: 'tc-struct__label' }, [
        h('span', n.name),
        h(
          NTag,
          {
            size: 'tiny',
            type: 'info',
            bordered: false,
            style: 'margin-left: 6px; vertical-align: middle',
          },
          { default: () => LAYOUT_TYPE_LABEL[n.type] || n.type },
        ),
      ])) as unknown as string,
    children: children.length ? children : undefined,
  }
}

const treeData = computed(() => {
  void treeEpoch.value
  return [toTreeOption(draft.value)]
})

function onSelect(keys: Array<string | number>) {
  const k = keys[0]
  if (k != null) selectedKey.value = String(k)
}
function onExpanded(keys: Array<string | number>) {
  expandedKeys.value = keys
}

const addableTypes = computed(() => allowedChildTypes(selected.value.type))
const canAddChild = computed(() => addableTypes.value.length > 0)
const canDelete = computed(
  () => selectedKey.value !== draft.value.id && !!selected.value,
)
const canMoveUp = computed(() => {
  const p = selectedParent.value
  if (!p?.children) return false
  return p.children.findIndex((c) => c.id === selectedKey.value) > 0
})
const canMoveDown = computed(() => {
  const p = selectedParent.value
  if (!p?.children) return false
  const i = p.children.findIndex((c) => c.id === selectedKey.value)
  return i >= 0 && i < p.children.length - 1
})

const addChildDropdownOptions = computed(() =>
  addableTypes.value.map((t) => ({
    label: LAYOUT_TYPE_LABEL[t] || t,
    key: t,
  })),
)

function addChild(type: LayoutStructureType) {
  const parent = selected.value
  if (!parent || !addableTypes.value.includes(type)) return
  const child = createEmptyChild(type)
  insertStructureChild(parent, child)
  if (!expandedKeys.value.includes(parent.id)) {
    expandedKeys.value = [...expandedKeys.value, parent.id]
  }
  selectedKey.value = child.id
  commitTree()
}

function onAddChildSelect(key: string | number) {
  addChild(String(key) as LayoutStructureType)
}

function deleteCurrent() {
  const id = selected.value?.id
  if (!id || id === draft.value.id) return
  const parentId = selectedParent.value?.id ?? draft.value.id
  if (removeStructureNode(draft.value, id)) {
    selectedKey.value = parentId
    commitTree()
  }
}

function moveCurrent(direction: 'up' | 'down') {
  if (moveStructureNode(draft.value, selectedKey.value, direction)) {
    commitTree()
  }
}

function resetToDefault() {
  draft.value = createDefaultLayoutStructure()
  selectedKey.value = preferDefaultSelectionKey(draft.value)
  expandedKeys.value = [
    draft.value.id,
    ...(draft.value.children ?? []).slice(0, 3).map((c) => c.id),
  ]
  commitTree()
}

const editFields = computed(() =>
  editableFieldsForType(selected.value.type, {
    isRoot: selected.value.id === draft.value.id,
  }),
)

function fieldValue(field: PropFieldSpec): string | number | boolean | null {
  void treeEpoch.value
  return readEditableValue(selected.value, field)
}

/** 颜色字段的默认值：placeholder 为合法 hex 则用之，否则空（跟随/未设） */
function colorDefaultValue(field: PropFieldSpec): string {
  const ph = String(field.placeholder ?? '').trim()
  if (/^#[0-9a-fA-F]{6}$/.test(ph)) return ph
  if (/^#[0-9a-fA-F]{8}$/.test(ph)) return ph.slice(0, 7)
  return ''
}

/** NColorPicker 需要合法 hex；空串会把触发条挤扁 */
function colorPickerValue(field: PropFieldSpec): string {
  const raw = fieldValue(field)
  const s = String(raw ?? '').trim()
  if (/^#[0-9a-fA-F]{6}$/.test(s)) return s
  if (/^#[0-9a-fA-F]{8}$/.test(s)) return s.slice(0, 7)
  const def = colorDefaultValue(field)
  return def || '#1f2328'
}

function isColorAtDefault(field: PropFieldSpec): boolean {
  const raw = String(fieldValue(field) ?? '').trim()
  const def = colorDefaultValue(field)
  if (!def) return raw === ''
  return raw.toLowerCase() === def.toLowerCase()
}

function onFieldUpdate(
  field: PropFieldSpec,
  value: string | number | boolean | null,
) {
  const node = findStructureNode(draft.value, selectedKey.value)
  if (!node) return
  writeEditableValue(node, field, value)
  commitTree()
}

function onColorUpdate(field: PropFieldSpec, value: string | null) {
  if (value == null || value === '') {
    onFieldUpdate(field, '')
    return
  }
  // 统一存 6 位 hex
  const hex = value.startsWith('#') ? value.slice(0, 7) : `#${value.slice(0, 6)}`
  onFieldUpdate(field, hex)
}

function resetColorToDefault(field: PropFieldSpec) {
  onFieldUpdate(field, colorDefaultValue(field))
}
</script>

<template>
  <div class="tc-struct">
    <div class="tc-struct__head">
      <div>
        <NText strong>布局结构</NText>
        <NText depth="3" style="font-size: 12px; margin-left: 8px">
          树=真相 · 属性可改
        </NText>
      </div>
      <NButton size="tiny" @click="resetToDefault">恢复默认示例</NButton>
    </div>
    <div class="tc-struct__body">
      <section class="tc-struct__tree">
        <div class="tc-struct__pane-title">组件树</div>
        <div class="tc-struct__scroll">
          <NScrollbar>
            <NTree
              block-line
              selectable
              :data="treeData"
              :selected-keys="selectedKeys"
              :expanded-keys="expandedKeys"
              @update:selected-keys="onSelect"
              @update:expanded-keys="onExpanded"
            />
          </NScrollbar>
        </div>
      </section>
      <section class="tc-struct__inspector">
        <div class="tc-struct__pane-title-row">
          <div class="tc-struct__pane-title">属性</div>
          <NSpace :size="6">
            <NButtonGroup size="tiny">
              <NButton :disabled="!canMoveUp" @click="moveCurrent('up')">
                上移
              </NButton>
              <NButton :disabled="!canMoveDown" @click="moveCurrent('down')">
                下移
              </NButton>
            </NButtonGroup>
            <NDropdown
              trigger="click"
              :options="addChildDropdownOptions"
              :disabled="!canAddChild"
              @select="onAddChildSelect"
            >
              <NButton
                size="tiny"
                type="primary"
                secondary
                :disabled="!canAddChild"
              >
                新增子组件
              </NButton>
            </NDropdown>
            <NButton
              size="tiny"
              type="error"
              secondary
              :disabled="!canDelete"
              @click="deleteCurrent"
            >
              删除
            </NButton>
          </NSpace>
        </div>
        <div class="tc-struct__scroll">
          <NScrollbar>
            <NDescriptions
              label-placement="left"
              :column="1"
              size="small"
              bordered
            >
              <NDescriptionsItem label="id">
                <code>{{ selected.id }}</code>
              </NDescriptionsItem>
              <NDescriptionsItem label="类型">
                {{ LAYOUT_TYPE_LABEL[selected.type] || selected.type }}
                <NText depth="3" style="margin-left: 6px; font-size: 12px">
                  ({{ selected.type }})
                </NText>
              </NDescriptionsItem>
            </NDescriptions>

            <NDivider style="margin: 12px 0 8px" title-placement="left">
              可配置
            </NDivider>
            <NForm
              v-if="editFields.length"
              label-placement="left"
              label-width="72"
              size="small"
              class="tc-struct__form"
            >
              <NFormItem
                v-for="field in editFields"
                :key="field.key"
                :label="field.label"
              >
                <NInputNumber
                  v-if="field.kind === 'number'"
                  :value="fieldValue(field) as number | null"
                  :min="field.min"
                  :max="field.max"
                  :step="field.step ?? 1"
                  :show-button="true"
                  style="width: 100%"
                  @update:value="(v: number | null) => onFieldUpdate(field, v)"
                />
                <NSelect
                  v-else-if="field.kind === 'select'"
                  :value="String(fieldValue(field) ?? '')"
                  :options="field.options ?? []"
                  :consistent-menu-width="false"
                  @update:value="(v: string | null) => onFieldUpdate(field, v == null ? '' : String(v))"
                />
                <div
                  v-else-if="field.kind === 'color'"
                  class="tc-struct__color"
                >
                  <NColorPicker
                    :value="colorPickerValue(field)"
                    :modes="['hex']"
                    :show-alpha="false"
                    :actions="
                      colorDefaultValue(field) === '' ? ['clear'] : undefined
                    "
                    size="small"
                    class="tc-struct__color-picker"
                    @update:value="(v: string | null) => onColorUpdate(field, v)"
                  />
                  <NButton
                    size="tiny"
                    quaternary
                    :disabled="isColorAtDefault(field)"
                    title="恢复该颜色的默认值"
                    @click="resetColorToDefault(field)"
                  >
                    恢复默认
                  </NButton>
                </div>
                <NSwitch
                  v-else-if="field.kind === 'boolean'"
                  :value="Boolean(fieldValue(field))"
                  @update:value="(v: boolean) => onFieldUpdate(field, v)"
                />
                <NInput
                  v-else
                  :value="String(fieldValue(field) ?? '')"
                  :placeholder="field.placeholder"
                  @update:value="(v: string) => onFieldUpdate(field, v)"
                />
              </NFormItem>
            </NForm>

            <template v-if="selected.note">
              <NDivider style="margin: 12px 0 8px" title-placement="left">
                说明
              </NDivider>
              <NText depth="3" style="font-size: 12px; line-height: 1.5">
                {{ selected.note }}
              </NText>
            </template>
          </NScrollbar>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.tc-struct {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--color-surface, #fff);
  border: 1px solid var(--color-border, #e5e7eb);
  border-radius: 6px;
  overflow: hidden;
  color: var(--color-text, #1f2328);
}
.tc-struct__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border, #e5e7eb);
  flex-shrink: 0;
}
.tc-struct__body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(200px, 1fr) minmax(200px, 1fr);
  overflow: hidden;
}
.tc-struct__tree,
.tc-struct__inspector {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 10px;
  box-sizing: border-box;
}
.tc-struct__tree {
  border-right: 1px solid var(--color-border, #e5e7eb);
}
.tc-struct__pane-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-secondary, #666);
  margin-bottom: 8px;
  flex-shrink: 0;
}
.tc-struct__pane-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.tc-struct__pane-title-row .tc-struct__pane-title {
  margin-bottom: 0;
}
.tc-struct__scroll {
  position: relative;
  flex: 1;
  height: 0;
  min-height: 0;
  overflow: hidden;
}
.tc-struct__scroll :deep(.n-scrollbar) {
  position: absolute !important;
  inset: 0;
}
.tc-struct__label {
  font-size: 13px;
}
.tc-struct__form :deep(.n-form-item) {
  margin-bottom: 10px;
}
.tc-struct__form :deep(.n-form-item-blank) {
  flex: 1;
  min-width: 0;
}
.tc-struct__color {
  flex: 1;
  min-width: 120px;
  width: 100%;
  display: flex;
  align-items: center;
  gap: 6px;
}
.tc-struct__color-picker {
  flex: 1;
  min-width: 0;
}
.tc-struct__color :deep(.n-color-picker-trigger) {
  width: 100%;
}
.tc-struct__color .n-button {
  flex-shrink: 0;
  padding: 0 4px;
  font-size: 12px;
}
code {
  font-size: 12px;
  background: var(--card-hover-bg, #f3f4f6);
  color: var(--color-text, inherit);
  padding: 1px 4px;
  border-radius: 3px;
}
</style>
