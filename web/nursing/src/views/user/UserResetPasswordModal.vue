<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { NModal, useMessage } from 'naive-ui'
import { resetUserPassword } from '../../api/user'
import type { UserRow } from '../../api/user'

const props = defineProps<{
  show: boolean
  target: UserRow | null
}>()

const emit = defineEmits<{
  'update:show': [value: boolean]
  done: []
}>()

const message = useMessage()

const resetting = ref(false)
const ready = ref(false)
const remain = ref(3)
let timer: ReturnType<typeof setInterval> | null = null

function clearTimer() {
  if (timer != null) {
    clearInterval(timer)
    timer = null
  }
}

function armConfirm() {
  clearTimer()
  ready.value = false
  remain.value = 3
  timer = setInterval(() => {
    remain.value -= 1
    if (remain.value <= 0) {
      ready.value = true
      clearTimer()
    }
  }, 1000)
}

const positiveText = computed(() => (ready.value ? '确定重置' : `确定重置（${remain.value}s）`))

watch(
  () => props.show,
  (open) => {
    if (open) armConfirm()
    else clearTimer()
  },
)

onBeforeUnmount(clearTimer)

async function submit(): Promise<boolean> {
  if (!props.target || !ready.value) return false
  const empNo = props.target.empNo
  resetting.value = true
  try {
    await resetUserPassword(props.target.id)
    message.success(`已重置 ${empNo} 的密码，该账号需重新登录`)
    emit('done')
    emit('update:show', false)
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '重置失败')
    return false
  } finally {
    resetting.value = false
  }
}
</script>

<template>
  <NModal
    :show="show"
    preset="dialog"
    :title="target ? `重置密码 · ${target.empNo}` : '重置密码'"
    :positive-text="positiveText"
    :positive-button-props="{ disabled: !ready }"
    negative-text="取消"
    :loading="resetting"
    @update:show="emit('update:show', $event)"
    @positive-click="submit"
  >
    <p v-if="target" class="reset-confirm">确认重置账号 {{ target.empNo }} 的密码？</p>
    <div class="profile-hint">重置后按系统规则生成新初始密码，该账号其它端需重新登录。</div>
  </NModal>
</template>

<style scoped>
.reset-confirm {
  margin: 0;
  line-height: 1.5;
}

.profile-hint {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--color-text-muted);
}
</style>
