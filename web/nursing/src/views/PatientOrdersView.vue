<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import {
  NButton,
  NEmpty,
  NInput,
  NModal,
  NPagination,
  NScrollbar,
  NSelect,
  NSpin,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { listOrders, reviewOrder, type HisOrderItem } from '../api/orders'
import NurseLoading from '../components/NurseLoading.vue'
import OrderGroupCard from '../components/orders/OrderGroupCard.vue'
import { buildOrderGroups, groupMatchesLongTemp, type OrderGroup } from '../utils/orderDisplay'

const props = withDefaults(
  defineProps<{
    /** 主菜单嵌入时传入；临床页仍读 query.cureNo */
    cureNo?: string | null
    emptyHint?: string
    embedded?: boolean
  }>(),
  {
    cureNo: undefined,
    emptyHint: '请先选择病人',
    embedded: false,
  },
)
/** 病区医嘱页与外壳工具栏双向绑定；临床页仅本地用 */
const longTempFilter = defineModel<string>('longTempFilter', { default: '' })

const route = useRoute()
const message = useMessage()
const dialog = useDialog()
const cureNo = computed(() => {
  const fromProp = (props.cureNo ?? '').trim()
  if (fromProp) return fromProp
  return String(route.query.cureNo ?? '').trim()
})
const loading = ref(false)
const rows = ref<HisOrderItem[]>([])
const actingKey = ref<string | null>(null)

const rejectShow = ref(false)
const rejectTarget = ref<OrderGroup | null>(null)
const rejectRemark = ref('')
const rejecting = ref(false)

const LONG_TEMP_OPTIONS: SelectOption[] = [
  { label: '全部', value: '' },
  { label: '长期', value: 'LONG' },
  { label: '临时', value: 'TEMP' },
]

const allGroups = computed<OrderGroup[]>(() => buildOrderGroups(rows.value))

const groups = computed<OrderGroup[]>(() =>
  allGroups.value.filter((g) => groupMatchesLongTemp(g, longTempFilter.value)),
)

/** 客户端分页：限制同时挂载的成组卡片数 */
const page = ref(1)
const pageSize = 20
const pagedGroups = computed(() => {
  const start = (page.value - 1) * pageSize
  return groups.value.slice(start, start + pageSize)
})

async function load() {
  if (!cureNo.value) {
    rows.value = []
    page.value = 1
    return
  }
  loading.value = true
  try {
    rows.value = await listOrders(cureNo.value)
    page.value = 1
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function onApprove(g: OrderGroup) {
  const row = g.lines[0]
  if (!row) return
  const names = g.lines.map((l) => l.itemName || l.hisOrderId).join(' + ')
  const reReview = g.lines.some((r) => r.reviewChanged)
  const multi = g.lines.length > 1
  dialog.warning({
    title: reReview ? '确认重新审核' : '确认审核通过',
    content: multi ? `确认整组通过？\n${names}` : `确认通过？\n${names}`,
    positiveText: reReview ? '确认重新审核' : '确认通过',
    negativeText: '取消',
    onPositiveClick: async () => {
      actingKey.value = g.key
      try {
        await reviewOrder(row.hisOrderId, { result: 'APPROVED' })
        message.success(multi ? '整组审核已通过' : '审核已通过')
        await load()
      } catch (e) {
        message.error(e instanceof Error ? e.message : '审核失败')
        await load()
        return false
      } finally {
        actingKey.value = null
      }
    },
  })
}

function openReject(g: OrderGroup) {
  rejectTarget.value = g
  rejectRemark.value = ''
  rejectShow.value = true
}

async function submitReject() {
  const g = rejectTarget.value
  if (!g) return false
  const remark = rejectRemark.value.trim()
  if (!remark) {
    message.warning('请填写退回原因')
    return false
  }
  const row = g.lines[0]
  if (!row) return false
  rejecting.value = true
  actingKey.value = g.key
  try {
    await reviewOrder(row.hisOrderId, { result: 'REJECTED', remark })
    message.success(g.lines.length > 1 ? '已整组退回' : '已退回')
    rejectShow.value = false
    await load()
    return true
  } catch (e) {
    message.error(e instanceof Error ? e.message : '退回失败')
    await load()
    return false
  } finally {
    rejecting.value = false
    actingKey.value = null
  }
}

onMounted(() => void load())
watch(cureNo, () => {
  longTempFilter.value = ''
  void load()
})
watch(longTempFilter, () => {
  page.value = 1
})
useRealtimeReload(load, {
  types: ['PATIENT_CHANGED', 'TASK_CHANGED'],
  cureNo,
  ops: ['ORDER', 'DISPENSE'],
})
</script>

<template>
  <div class="page" :class="{ embedded }">
    <div v-if="!cureNo" class="empty"><NEmpty :description="emptyHint" /></div>
    <NSpin v-else :show="loading" class="orders-spin" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <div
        v-if="rows.some((r) => r.reviewChanged) || !embedded"
        class="toolbar"
      >
        <p v-if="rows.some((r) => r.reviewChanged)" class="change-tip">
          医生已改开立内容，红标「待重审」须按现项目重新审核，不能沿用上次通过。
        </p>
        <span v-else class="toolbar-spacer" />
        <div v-if="!embedded" class="toolbar-right">
          <NSelect
            v-model:value="longTempFilter"
            :options="LONG_TEMP_OPTIONS"
            size="small"
            style="width: 100px"
          />
          <NButton size="small" @click="load">刷新</NButton>
        </div>
      </div>
      <div v-if="!groups.length" class="empty">
        <NEmpty :description="allGroups.length ? '无符合筛选的医嘱' : '暂无医嘱'" />
      </div>
      <template v-else>
        <NScrollbar class="list-scroll">
          <div class="sheet">
            <OrderGroupCard
              v-for="g in pagedGroups"
              :key="g.key"
              :group="g"
              :acting-key="actingKey"
              @approve="onApprove"
              @reject="openReject"
            />
          </div>
        </NScrollbar>
        <div v-if="groups.length > pageSize" class="pager">
          <NPagination
            v-model:page="page"
            :page-size="pageSize"
            :item-count="groups.length"
            size="small"
          />
        </div>
      </template>
    </NSpin>

    <NModal
      v-model:show="rejectShow"
      preset="dialog"
      title="退回医嘱"
      positive-text="确认退回"
      negative-text="取消"
      :loading="rejecting"
      @positive-click="submitReject"
    >
      <p class="reject-tip">
        {{ rejectTarget?.lines.map((l) => l.itemName || l.hisOrderId).join(' + ') }}
      </p>
      <NInput
        v-model:value="rejectRemark"
        type="textarea"
        :rows="3"
        placeholder="请填写退回原因（必填）"
      />
    </NModal>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  padding: 12px 16px;
  box-sizing: border-box;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
}
.page.embedded {
  border: none;
  border-radius: 0;
  background: transparent;
  padding: 12px 16px;
}
.orders-spin {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.orders-spin :deep(.n-spin-container),
.orders-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100% !important;
  display: flex;
  flex-direction: column;
}
.list-scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
}
.list-scroll :deep(.n-scrollbar-container) {
  max-height: 100%;
}
.pager {
  flex-shrink: 0;
  display: flex;
  justify-content: flex-end;
  padding: 12px 0 4px;
}
.toolbar {
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
.toolbar-spacer {
  flex: 1;
}
.toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.change-tip {
  margin: 0;
  flex: 1;
  font-size: 13px;
  color: var(--color-error);
}
.empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px;
  min-height: 0;
}
.reject-tip {
  margin: 0 0 10px;
  color: var(--color-text-secondary);
}
.sheet {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-bottom: 8px;
}
</style>
