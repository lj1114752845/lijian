<script setup lang="ts">
/**
 * 配置态右侧控件属性默认 UI（宿主未提供 #item-panel 时使用）。
 * 普通控件：版式属性；TableSheet：标题 / 必填 / 子文书（远程搜索）/ 宽度。
 */
import { computed, ref, watch } from 'vue'
import {
  NCheckbox,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NSelect,
  NSpace,
  NText,
} from 'naive-ui'
import {
  readChildSheetCode,
  readTableSheetWidth,
  toFlag,
  type CeConceptAlignment,
  type CeControlLayoutProps,
  type CeControlSnapshot,
  type ChildSheetInfo,
  type ChildSheetSource,
  type ItemExtPropertiesData,
  type SheetConfigData,
  type SheetItemData,
} from '@sheet/core'

const props = defineProps<{
  conceptId: string | null
  control: CeControlSnapshot | null
  boundItem: SheetItemData | null
  config?: SheetConfigData | null
  items?: SheetItemData[]
  alignment?: CeConceptAlignment | null
  childSheetSource?: ChildSheetSource | null
  isTableSheet?: boolean
  bindItem?: (code: string) => boolean
  unbind?: () => boolean
  setLayoutProps: (props: CeControlLayoutProps) => boolean
  patchItem?: (
    code: string,
    patch: { caption?: string; extProperties?: Partial<ItemExtPropertiesData> },
  ) => boolean | Promise<boolean>
}>()

const flexOptions = [
  { label: '横向', value: 'row' },
  { label: '纵向', value: 'column' },
]

const childOptions = ref<Array<{ label: string; value: string }>>([])
const childSearching = ref(false)
const childLoading = ref(false)
let searchSeq = 0

const tableRequired = computed(() => toFlag(props.boundItem?.extProperties?.Required) === 1)
const tableChildCode = computed(() =>
  props.boundItem ? readChildSheetCode(props.boundItem) ?? '' : '',
)
const tableWidth = computed(() =>
  props.boundItem ? readTableSheetWidth(props.boundItem) : null,
)

function set(partial: CeControlLayoutProps) {
  props.setLayoutProps(partial)
}

async function patchTable(partial: {
  caption?: string
  extProperties?: Partial<ItemExtPropertiesData>
}) {
  const code = props.boundItem?.code ?? props.conceptId
  if (!code || !props.patchItem) return
  await props.patchItem(code, partial)
}

function toOption(info: ChildSheetInfo): { label: string; value: string } {
  const name = info.name?.trim()
  return {
    label: name ? `${name}（${info.code}）` : info.code,
    value: info.code,
  }
}

function ensureSelectedOption(code: string, nameHint?: string) {
  if (!code) return
  if (childOptions.value.some((o) => o.value === code)) return
  childOptions.value = [
    {
      label: nameHint ? `${nameHint}（${code}）` : code,
      value: code,
    },
    ...childOptions.value,
  ]
}

async function searchChildSheets(keyword: string) {
  const src = props.childSheetSource
  if (!src) {
    childOptions.value = []
    return
  }
  const seq = ++searchSeq
  childSearching.value = true
  try {
    const list = await Promise.resolve(src.search(keyword ?? ''))
    if (seq !== searchSeq) return
    const opts = (list ?? []).map(toOption)
    const cur = tableChildCode.value
    if (cur && !opts.some((o) => o.value === cur)) {
      opts.unshift({ label: cur, value: cur })
    }
    childOptions.value = opts
  } catch (e) {
    console.warn('[CeDesignerItemPanel] childSheetSource.search failed', e)
    if (seq === searchSeq) childOptions.value = []
  } finally {
    if (seq === searchSeq) childSearching.value = false
  }
}

async function onChildSheetUpdate(v: string | null) {
  const code = String(v ?? '').trim()
  if (code) ensureSelectedOption(code)
  childLoading.value = true
  try {
    // 只写 childSheetCode；完整配置由设计器 resolveChildConfig 按需加载并重建表头
    await patchTable({ extProperties: { childSheetCode: code || null } })
  } finally {
    childLoading.value = false
  }
}

watch(
  () => [props.isTableSheet, props.boundItem?.code, tableChildCode.value, !!props.childSheetSource] as const,
  ([isTs, , childCode, hasSrc]) => {
    if (!isTs || !hasSrc) return
    if (childCode) ensureSelectedOption(childCode)
    void searchChildSheets(childCode || '')
  },
  { immediate: true },
)
</script>

<template>
  <div class="ce-item-panel">
    <NSpace vertical :size="4">
      <div>
        <NText strong>控件属性</NText>
        <NText v-if="config?.name" depth="3" style="margin-left: 6px">{{ config.name }}</NText>
      </div>

      <!-- TableSheet：选中表格时编辑 SheetItem -->
      <template v-if="isTableSheet && boundItem">
        <NText depth="2">
          字段码：<NText code>{{ boundItem.code }}</NText>
        </NText>
        <NText depth="2">类型：TableSheet（子文书表）</NText>
        <NForm label-placement="top" size="small" :show-feedback="false">
          <NFormItem label="标题">
            <NInput
              :value="boundItem.caption"
              placeholder="显示标题"
              @update:value="(v) => patchTable({ caption: v })"
            />
          </NFormItem>
          <NFormItem label="子文书">
            <NSelect
              :value="tableChildCode || null"
              :options="childOptions"
              :disabled="!childSheetSource"
              :loading="childSearching || childLoading"
              filterable
              remote
              clearable
              placeholder="输入编码或名称搜索"
              :reset-menu-on-options-change="false"
              @search="searchChildSheets"
              @update:value="onChildSheetUpdate"
            />
          </NFormItem>
          <NFormItem label="宽度（px）">
            <NInputNumber
              :value="tableWidth"
              :min="80"
              :step="10"
              clearable
              placeholder="空=铺满表单"
              style="width: 100%"
              @update:value="
                (v) =>
                  patchTable({
                    extProperties: { tableWidth: v == null || !Number.isFinite(v) ? null : Number(v) },
                  })
              "
            />
          </NFormItem>
          <NFormItem label="必填">
            <NCheckbox
              :checked="tableRequired"
              @update:checked="(v) => patchTable({ extProperties: { Required: v ? 1 : 0 } })"
            >
              至少一行
            </NCheckbox>
          </NFormItem>
        </NForm>
        <NText depth="3" style="font-size: 12px">
          子文书按编码/名称搜索，选中后再加载完整配置；宽度空=铺满表单。
        </NText>
      </template>

      <!-- 普通控件：版式 -->
      <template v-else-if="conceptId || control">
        <NText v-if="conceptId" depth="2">
          字段码：<NText code>{{ conceptId }}</NText>
        </NText>
        <NText v-if="boundItem" depth="2">
          字段：{{ boundItem.caption }}（{{ boundItem.controlType }}）
        </NText>
        <NText v-else-if="conceptId" type="warning">尚未对应到 SheetItem</NText>

        <NForm label-placement="top" size="small" :show-feedback="false">
          <NFormItem label="最小宽度（px，空=自适应）">
            <NInputNumber
              :value="control?.minWidth ?? null"
              :min="0"
              :step="10"
              clearable
              placeholder="自适应"
              style="width: 100%"
              @update:value="(v) => set({ minWidth: v == null ? null : Number(v) })"
            />
          </NFormItem>
          <NFormItem label="版式开关">
            <NSpace>
              <NCheckbox
                :checked="control?.underline !== false"
                @update:checked="(v) => set({ underline: !!v })"
              >
                下划线
              </NCheckbox>
              <NCheckbox :checked="!!control?.border" @update:checked="(v) => set({ border: !!v })">
                边框
              </NCheckbox>
              <NCheckbox :checked="!!control?.bold" @update:checked="(v) => set({ bold: !!v })">
                加粗
              </NCheckbox>
              <NCheckbox :checked="!!control?.italic" @update:checked="(v) => set({ italic: !!v })">
                斜体
              </NCheckbox>
            </NSpace>
          </NFormItem>
          <NFormItem v-if="control?.type === 'radio' || control?.type === 'checkbox'" label="排列方向">
            <NSelect
              :value="control?.flexDirection ?? 'row'"
              :options="flexOptions"
              @update:value="(v) => set({ flexDirection: v as 'row' | 'column' })"
            />
          </NFormItem>
          <NFormItem v-if="control?.type === 'date'" label="日期格式">
            <NInput
              :value="control?.dateFormat ?? ''"
              placeholder="yyyy-MM-dd / yyyy-MM-dd HH:mm:ss / HH:mm:ss"
              @update:value="(v) => set({ dateFormat: v })"
            />
          </NFormItem>
          <NFormItem label="字体">
            <NInput
              :value="control?.font ?? ''"
              placeholder="例如 Microsoft YaHei"
              @update:value="(v) => set({ font: v })"
            />
          </NFormItem>
          <NFormItem label="字号">
            <NInputNumber
              :value="control?.size ?? null"
              :min="8"
              :step="1"
              clearable
              placeholder="默认"
              style="width: 100%"
              @update:value="(v) => set({ size: v == null ? null : Number(v) })"
            />
          </NFormItem>
          <NFormItem label="高亮色">
            <NInput
              :value="control?.highlight ?? ''"
              placeholder="#fff3cd"
              @update:value="(v) => set({ highlight: v })"
            />
          </NFormItem>
        </NForm>
      </template>
      <NText v-else depth="3">选中一个控件或 TableSheet 表格后，可在此调整属性</NText>
    </NSpace>
  </div>
</template>

<style scoped>
.ce-item-panel {
  padding: 12px;
  box-sizing: border-box;
}
</style>
