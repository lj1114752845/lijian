<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NDatePicker,
  NInput,
  NSelect,
  NSpace,
  NTag,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import { listLoginLogs, type LoginLogRow } from '../api/loginLogs'
import { formatDateTime } from '../utils/format'

const message = useMessage()
const loading = ref(false)
const rows = ref<LoginLogRow[]>([])
const pager = reactive({ page: 1, pageSize: 20, itemCount: 0 })

const filters = reactive({
  empNo: '',
  userName: '',
  clientChannel: null as string | null,
  deviceType: null as string | null,
  /** [fromMs, toMs] 本地时间 */
  range: null as [number, number] | null,
})

const channelOptions: SelectOption[] = [
  { label: '护理 PC (WEB)', value: 'WEB' },
  { label: '护理 App (APP)', value: 'APP' },
  { label: '质控 PC (QC)', value: 'QC' },
  { label: '质控 App (QC_APP)', value: 'QC_APP' },
  { label: '系统平台 (PLAT)', value: 'PLAT' },
  { label: '大屏 (DASH)', value: 'DASH' },
  { label: '未知 (UNKNOWN)', value: 'UNKNOWN' },
]

const deviceOptions: SelectOption[] = [
  { label: 'WEB', value: 'WEB' },
  { label: 'ANDROID', value: 'ANDROID' },
  { label: 'IOS', value: 'IOS' },
  { label: 'TABLET', value: 'TABLET' },
  { label: 'UNKNOWN', value: 'UNKNOWN' },
]

function toIso(ms: number): string {
  return new Date(ms).toISOString()
}

function channelTagType(channel: string): 'default' | 'info' | 'success' | 'warning' | 'error' {
  switch (channel) {
    case 'WEB':
    case 'APP':
      return 'info'
    case 'QC':
    case 'QC_APP':
      return 'success'
    case 'PLAT':
      return 'warning'
    case 'DASH':
      return 'default'
    default:
      return 'default'
  }
}

async function loadRows() {
  loading.value = true
  try {
    const page = await listLoginLogs({
      empNo: filters.empNo,
      userName: filters.userName,
      clientChannel: filters.clientChannel,
      deviceType: filters.deviceType,
      from: filters.range ? toIso(filters.range[0]) : null,
      to: filters.range ? toIso(filters.range[1]) : null,
      page: pager.page,
      pageSize: pager.pageSize,
    })
    rows.value = page.list
    pager.itemCount = page.total
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
    rows.value = []
    pager.itemCount = 0
  } finally {
    loading.value = false
  }
}

function onSearch() {
  pager.page = 1
  void loadRows()
}

function onReset() {
  filters.empNo = ''
  filters.userName = ''
  filters.clientChannel = null
  filters.deviceType = null
  filters.range = null
  pager.page = 1
  void loadRows()
}

const pagination = computed(() => ({
  page: pager.page,
  pageSize: pager.pageSize,
  itemCount: pager.itemCount,
  showSizePicker: true,
  pageSizes: [10, 20, 50, 100],
  prefix: ({ itemCount }: { itemCount: number | undefined }) => `共 ${itemCount ?? 0} 条`,
  onUpdatePage: (page: number) => {
    pager.page = page
    void loadRows()
  },
  onUpdatePageSize: (pageSize: number) => {
    pager.pageSize = pageSize
    pager.page = 1
    void loadRows()
  },
}))

const columns = computed<DataTableColumns<LoginLogRow>>(() => [
  {
    title: '登录时间',
    key: 'loginTime',
    width: 160,
    render: (row) => formatDateTime(row.loginTime),
  },
  { title: '工号', key: 'empNo', width: 110 },
  { title: '姓名', key: 'userName', width: 100 },
  {
    title: '渠道',
    key: 'clientChannel',
    width: 110,
    render: (row) =>
      h(
        NTag,
        { size: 'small', type: channelTagType(row.clientChannel), bordered: false },
        () => row.clientChannel || '—',
      ),
  },
  { title: '设备', key: 'deviceType', width: 90 },
  {
    title: 'IP',
    key: 'clientIp',
    width: 130,
    ellipsis: { tooltip: true },
    render: (row) => row.clientIp || '—',
  },
  {
    title: '系统 / 运行时',
    key: 'os',
    width: 160,
    ellipsis: { tooltip: true },
    render: (row) => [row.osName, row.browserName].filter(Boolean).join(' / ') || '—',
  },
  {
    title: '设备名',
    key: 'deviceName',
    width: 120,
    ellipsis: { tooltip: true },
    render: (row) => row.deviceName || '—',
  },
  {
    title: 'User-Agent',
    key: 'userAgent',
    ellipsis: { tooltip: true },
    render: (row) => row.userAgent || '—',
  },
])

onMounted(() => {
  void loadRows()
})
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="登录记录">
    <div class="filter-bar">
      <NInput
        v-model:value="filters.empNo"
        clearable
        placeholder="工号"
        style="width: 140px"
        @keyup.enter="onSearch"
      />
      <NInput
        v-model:value="filters.userName"
        clearable
        placeholder="姓名"
        style="width: 140px"
        @keyup.enter="onSearch"
      />
      <NSelect
        v-model:value="filters.clientChannel"
        :options="channelOptions"
        clearable
        placeholder="按渠道筛选"
        style="width: 180px"
      />
      <NSelect
        v-model:value="filters.deviceType"
        :options="deviceOptions"
        clearable
        placeholder="按设备筛选"
        style="width: 140px"
      />
      <NDatePicker
        v-model:value="filters.range"
        type="datetimerange"
        clearable
        style="width: 360px"
      />
      <NSpace>
        <NButton type="primary" :loading="loading" @click="onSearch">查询</NButton>
        <NButton quaternary :disabled="loading" @click="onReset">重置</NButton>
      </NSpace>
    </div>
    <p class="hint">仅成功登录；失败不记。夜间任务会清理超期记录。</p>

    <div class="table-host">
      <NDataTable
        remote
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: LoginLogRow) => row.id"
        :pagination="pagination"
        :scroll-x="1200"
        flex-height
      />
    </div>
  </NCard>
</template>

<style scoped>
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.hint {
  margin: 0 0 12px;
  color: var(--color-text-secondary);
  font-size: 13px;
}
</style>
