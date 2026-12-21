<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { NModal, useMessage } from 'naive-ui'
import { resetUserPassword } from '../../api/user'
import type { UserRow } from '../../api/user'

const props = defineProps<{
  user: UserRow | null
}>()

const show = defineModel<boolean>('show', { default: false })

const message = useMessage()
const resetting = ref(false)
const resetReady = ref(false)
const resetRemain = ref(3)
let resetTimer: ReturnType<typeof setInterval> | null = null

function clearResetTimer() {
  if (resetTimer != null) {
    clearInterval(resetTimer)
    resetTimer = null
  }
}

function armResetConfirm() {
  clearResetTimer()
  resetReady.value = false
  resetRemain.value = 3
  resetTimer = setInterval(() => {
    resetRemain.value -= 1
    if (resetRemain.value <= 0) {
      resetReady.value = true
      clearResetTimer()
    }
  }, 1000)
}

const positiveText = computed(() =>
  resetReady.value ? '确定重置' : `确定重置（${resetRemain.value}s）`,
)

watch(show, (open) => {
  if (open) armResetConfirm()
  else clearResetTimer()
})

onBeforeUnmount(clearResetTimer)

async function submit(): Promise<boolean> {
  const target = props.user
  if (!target || !resetReady.value) return false
  resetting.value = true
  try {
    await resetUserPassword(target.id)
    message.success(`已重置 ${target.empNo} 的密码，该账号需重新登录`)
    show.value = false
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
    v-model:show="show"
    preset="dialog"
    :title="props.user ? `重置密码 · ${props.user.empNo}` : '重置密码'"
    :positive-text="positiveText"
    :positive-button-props="{ disabled: !resetReady }"
    negative-text="取消"
    :loading="resetting"
    @positive-click="submit"
  >
    <p v-if="props.user" class="reset-confirm">
      确认重置账号 {{ props.user.empNo }} 的密码？
    </p>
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
