<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  NButton,
  NForm,
  NFormItem,
  NModal,
  NRadio,
  NRadioGroup,
  NSelect,
  NSpin,
  useDialog,
  useMessage,
} from 'naive-ui'
import { listDashLayouts, saveDashLayout } from '../api/dashLayout'
import { ApiError } from '../api/http'
import type { UserScopeOption } from '../api/types'
import { useDashStore } from '../composables/useDashStore'
import { injectSession } from '../composables/useSession'

const show = defineModel<boolean>('show', { default: false })
const props = defineProps<{
  currentWardCode?: string
}>()

const store = useDashStore()
const { session } = injectSession()
const message = useMessage()
const dialog = useDialog()
const saving = ref(false)
const probing = ref(false)
const scope = ref<'GLOBAL' | 'WARD'>('GLOBAL')
const wardCode = ref('')
/** 已落库的 scope 标记：GLOBAL 或 WARD:code */
const configured = ref<Set<string>>(new Set())

const wardList = computed(() => {
  const scopes = session.value?.user.scopes ?? []
  const wards = scopes.filter((s) => s.type.toUpperCase() === 'WARD')
  return (wards.length ? wards : scopes) as UserScopeOption[]
})

function markOf(scopeKind: 'GLOBAL' | 'WARD', code = ''): string {
  return scopeKind === 'GLOBAL' ? 'GLOBAL' : `WARD:${code}`
}

function configuredText(ok: boolean): string {
  return ok ? '已配置' : '未配置'
}

const globalRadioLabel = computed(
  () => `全院默认（${configuredText(configured.value.has(markOf('GLOBAL')))}）`,
)

const wardOptions = computed(() =>
  wardList.value.map((s) => ({
    label: `${s.name}（${configuredText(configured.value.has(markOf('WARD', s.code)))}）`,
    value: s.code,
  })),
)

async function probeExisting() {
  probing.value = true
  try {
    const rows = await listDashLayouts()
    const next = new Set<string>()
    for (const row of rows) {
      if (!row.layoutJson) continue
      const sc = (row.scope || '').toUpperCase()
      if (sc === 'GLOBAL') next.add(markOf('GLOBAL'))
      else if (sc === 'WARD' && row.wardCode) next.add(markOf('WARD', row.wardCode.trim()))
    }
    configured.value = next
  } catch (e) {
    configured.value = new Set()
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '查询已有配置失败')
  } finally {
    probing.value = false
  }
}

watch(show, (open) => {
  if (!open) return
  const current = props.currentWardCode?.trim() || ''
  const hasCurrent = wardList.value.some((s) => s.code === current)
  if (hasCurrent) {
    scope.value = 'WARD'
    wardCode.value = current
  } else {
    scope.value = 'GLOBAL'
    wardCode.value = wardList.value[0]?.code ?? ''
  }
  void probeExisting()
})

async function persist() {
  const ward = scope.value === 'WARD' ? wardCode.value.trim() : ''
  if (scope.value === 'WARD' && !ward) {
    message.warning('请选择病区')
    return
  }
  saving.value = true
  try {
    const existed = configured.value.has(
      scope.value === 'GLOBAL' ? markOf('GLOBAL') : markOf('WARD', ward),
    )
    if (existed) {
      const where = scope.value === 'GLOBAL' ? '全院默认' : `病区 ${ward}`
      const ok = await new Promise<boolean>((resolve) => {
        dialog.warning({
          title: '覆盖已有布局',
          content: `已有「${where}」布局，覆盖后不可恢复。是否继续？`,
          positiveText: '覆盖',
          negativeText: '取消',
          onPositiveClick: () => resolve(true),
          onNegativeClick: () => resolve(false),
          onClose: () => resolve(false),
        })
      })
      if (!ok) return
    }
    await saveDashLayout({
      scope: scope.value,
      wardCode: scope.value === 'WARD' ? ward : '',
      name: store.app.value.common.title || '护理大屏',
      layoutJson: JSON.stringify(store.app.value),
    })
    message.success(scope.value === 'GLOBAL' ? '已保存为全院默认' : '已保存到指定病区')
    show.value = false
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="保存布局"
    style="width: 420px"
    :mask-closable="!saving"
    :closable="!saving"
  >
    <NSpin :show="probing">
      <NForm label-placement="left" label-width="72" size="medium">
        <NFormItem label="保存到" :show-feedback="false">
          <NRadioGroup v-model:value="scope" class="scope-group">
            <NRadio value="GLOBAL">{{ globalRadioLabel }}</NRadio>
            <NRadio value="WARD" :disabled="!wardOptions.length">病区</NRadio>
          </NRadioGroup>
        </NFormItem>
        <NFormItem v-if="scope === 'WARD'" label=" " :show-feedback="false">
          <NSelect
            v-model:value="wardCode"
            :options="wardOptions"
            placeholder="选择病区"
            filterable
          />
        </NFormItem>
      </NForm>
    </NSpin>
    <template #footer>
      <div class="actions">
        <NButton :disabled="saving" @click="show = false">取消</NButton>
        <NButton type="primary" :loading="saving" :disabled="probing" @click="persist">保存</NButton>
      </div>
    </template>
  </NModal>
</template>

<style scoped>
.scope-group {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
