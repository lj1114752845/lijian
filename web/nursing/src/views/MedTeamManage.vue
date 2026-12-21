<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSpace,
  NSwitch,
  NTag,
  NTransfer,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules, TransferOption } from 'naive-ui'
import { listUserLookups } from '../api/lookup'
import {
  createMedTeam,
  deleteMedTeam,
  listMedTeamMembers,
  listMedTeams,
  replaceMedTeamMembers,
  updateMedTeam,
  updateMedTeamStatus,
  type MedTeam,
  type MedTeamMember,
} from '../api/medTeam'
import { ApiError } from '../api/http'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import MaintainWardPicker from '../components/MaintainWardPicker.vue'
import { useMaintainWard } from '../composables/useMaintainWard'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const loading = ref(false)
const saving = ref(false)
const rows = ref<MedTeam[]>([])
const membersByTeam = ref<Record<number, MedTeamMember[]>>({})
const { wardCode, wardName } = useMaintainWard()

const showEdit = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInst | null>(null)
const form = reactive({
  code: '',
  name: '',
  remark: '',
  enabled: true,
})

const formRules: FormRules = {
  code: { required: true, message: '请输入编码', trigger: 'blur' },
  name: { required: true, message: '请输入名称', trigger: 'blur' },
}

const showMembers = ref(false)
const memberTeam = ref<MedTeam | null>(null)
const memberUserIds = ref<number[]>([])
const userOptions = ref<TransferOption[]>([])
const membersSaving = ref(false)

async function loadTeams() {
  if (!wardCode.value) {
    rows.value = []
    membersByTeam.value = {}
    return
  }
  loading.value = true
  try {
    const list = await listMedTeams(wardCode.value)
    rows.value = list
    const pairs = await Promise.all(
      list.map(async (t) => {
        try {
          const members = await listMedTeamMembers(t.id)
          return [t.id, members] as const
        } catch {
          return [t.id, [] as MedTeamMember[]] as const
        }
      }),
    )
    membersByTeam.value = Object.fromEntries(pairs)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载医疗组失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  if (!wardCode.value) {
    message.warning('请先选择病区')
    return
  }
  editingId.value = null
  form.code = ''
  form.name = ''
  form.remark = ''
  form.enabled = true
  showEdit.value = true
}

function openEdit(row: MedTeam) {
  editingId.value = row.id
  form.code = row.code
  form.name = row.name
  form.remark = row.remark || ''
  form.enabled = row.enabled === 1
  showEdit.value = true
}

async function submitEdit() {
  await formRef.value?.validate()
  if (!wardCode.value && editingId.value == null) return
  saving.value = true
  try {
    if (editingId.value == null) {
      await createMedTeam({
        code: form.code.trim(),
        name: form.name.trim(),
        wardCode: wardCode.value!,
        remark: form.remark.trim() || null,
        enabled: form.enabled ? 1 : 0,
      })
      message.success('已创建')
    } else {
      await updateMedTeam(editingId.value, {
        name: form.name.trim(),
        remark: form.remark.trim() || null,
      })
      message.success('已更新')
    }
    showEdit.value = false
    await loadTeams()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function onToggleEnabled(row: MedTeam, enabled: boolean) {
  try {
    await updateMedTeamStatus(row.id, enabled ? 1 : 0)
    row.enabled = enabled ? 1 : 0
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '更新状态失败')
  }
}

async function onDelete(row: MedTeam) {
  try {
    await deleteMedTeam(row.id)
    message.success('已删除')
    await loadTeams()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

async function openMembers(row: MedTeam) {
  memberTeam.value = row
  membersSaving.value = false
  try {
    if (!userOptions.value.length) {
      const users = await listUserLookups()
      userOptions.value = users.map((u) => ({
        label: `${u.empNo} ${u.name}`,
        value: u.id,
      }))
    }
    const members = membersByTeam.value[row.id] ?? (await listMedTeamMembers(row.id))
    memberUserIds.value = members.map((m) => m.userId)
    showMembers.value = true
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载成员失败')
  }
}

async function submitMembers() {
  if (!memberTeam.value) return
  membersSaving.value = true
  try {
    await replaceMedTeamMembers(memberTeam.value.id, memberUserIds.value)
    message.success('成员已保存')
    showMembers.value = false
    await loadTeams()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存成员失败')
  } finally {
    membersSaving.value = false
  }
}

const columns = computed<DataTableColumns<MedTeam>>(() => [
  { title: '编码', key: 'code', width: 120 },
  { title: '名称', key: 'name', width: 140 },
  {
    title: '病区',
    key: 'wardName',
    width: 120,
    render: (r) => r.wardName || r.wardCode,
  },
  {
    title: '成员',
    key: 'members',
    minWidth: 220,
    render: (r) => {
      const list = membersByTeam.value[r.id] ?? []
      if (!list.length) return h('span', { class: 'muted' }, '暂无成员')
      return h(
        NSpace,
        { size: 6, wrap: true },
        {
          default: () =>
            list.map((m) =>
              h(NTag, { size: 'small', bordered: false }, { default: () => `${m.name}（${m.empNo}）` }),
            ),
        },
      )
    },
  },
  {
    title: '状态',
    key: 'enabled',
    width: 90,
    render: (r) =>
      h(NSwitch, {
        value: r.enabled === 1,
        onUpdateValue: (v: boolean) => onToggleEnabled(r, v),
      }),
  },
  {
    title: '操作',
    key: 'actions',
    width: 200,
    render: (r) =>
      h(
        NSpace,
        { size: 8 },
        {
          default: () => [
            h(NButton, { size: 'small', onClick: () => openMembers(r) }, { default: () => '编辑成员' }),
            h(NButton, { size: 'small', onClick: () => openEdit(r) }, { default: () => '编辑' }),
            h(ConfirmDeleteButton, {
              content: `确认删除医疗组「${r.name}」？删除后不可恢复。`,
              text: true,
              onConfirm: () => onDelete(r),
            }),
          ],
        },
      ),
  },
])

watch(wardCode, () => {
  void loadTeams()
})
</script>

<template>
  <div class="page">
    <NCard :bordered="false" title="医疗组维护">
      <template #header-extra>
        <NSpace>
          <MaintainWardPicker :width="280" />
          <NButton type="primary" :disabled="!wardCode" @click="openCreate">新建医疗组</NButton>
        </NSpace>
      </template>

      <NEmpty v-if="!wardCode" description="请先选择要维护的病区" />
      <NDataTable
        v-else
        :loading="loading"
        :columns="columns"
        :data="rows"
        :bordered="false"
        :single-line="false"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </NCard>

    <NModal
      v-model:show="showEdit"
      preset="dialog"
      :title="editingId ? '编辑医疗组' : '新建医疗组'"
      positive-text="保存"
      negative-text="取消"
      :loading="saving"
      @positive-click="submitEdit"
    >
      <NForm ref="formRef" :model="form" :rules="formRules" label-placement="left" label-width="80">
        <NFormItem label="编码" path="code">
          <NInput v-model:value="form.code" :disabled="editingId != null" placeholder="组编码" />
        </NFormItem>
        <NFormItem label="名称" path="name">
          <NInput v-model:value="form.name" placeholder="组名称" />
        </NFormItem>
        <NFormItem v-if="editingId == null" label="启用">
          <NSwitch v-model:value="form.enabled" />
        </NFormItem>
        <NFormItem label="备注">
          <NInput v-model:value="form.remark" type="textarea" :rows="2" />
        </NFormItem>
        <NTag v-if="wardCode && editingId == null" size="small" :bordered="false">
          所属病区：{{ wardName || wardCode }}
        </NTag>
      </NForm>
    </NModal>

    <NModal
      v-model:show="showMembers"
      preset="dialog"
      :title="`成员 · ${memberTeam?.name || ''}`"
      positive-text="保存"
      negative-text="取消"
      style="width: 720px"
      :loading="membersSaving"
      @positive-click="submitMembers"
    >
      <p class="hint">左侧可选账号，右侧为已选成员；仅可加入数据范围覆盖本病区的账号。</p>
      <NTransfer
        v-model:value="memberUserIds"
        :options="userOptions"
        source-filterable
        target-filterable
        source-title="可选账号"
        target-title="已选成员"
        :filter="(pattern, option) => option.label.toLowerCase().includes(pattern.toLowerCase())"
      />
    </NModal>
  </div>
</template>

<style scoped>
.page {
  height: 100%;
  min-height: 0;
}
.hint {
  margin: 0 0 12px;
  color: var(--n-text-color-3);
  font-size: 13px;
}
.muted {
  color: var(--n-text-color-3);
  font-size: 13px;
}
</style>
