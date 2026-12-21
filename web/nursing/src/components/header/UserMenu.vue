<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { NAvatar, NDropdown, useDialog, useMessage } from 'naive-ui'
import { enablePixie, pixiePrefs } from '../../composables/pixiePrefs'
import { injectSession } from '../../composables/useSession'
import { avatarSrc as toAvatarSrc } from '../../utils/avatar'
import * as sessionStore from '../../api/sessionStore'

const router = useRouter()
const message = useMessage()
const dialog = useDialog()
const { session, signOut, avatarNonce } = injectSession()

const displayName = computed(() => session.value?.user.name || '未登录')
const avatarSrc = computed(() => toAvatarSrc(session.value?.user.avatar, avatarNonce.value))
const avatarText = computed(() => (displayName.value || '护').slice(0, 1))
const userMenus = computed(() => {
  const items: { label: string; key: string; props: Record<string, string> }[] = [
    { label: '个人资料', key: 'profile', props: { 'data-test': 'user-menu-profile' } },
  ]
  if (!session.value?.user?.reserved) {
    items.push({
      label: '修改密码',
      key: 'changePassword',
      props: { 'data-test': 'user-menu-change-password' },
    })
  }
  if (pixiePrefs.value.hidden) {
    items.push({
      label: '启用精灵',
      key: 'enablePixie',
      props: { 'data-test': 'user-menu-enable-pixie' },
    })
  }
  items.push({
    label: '退出登录',
    key: 'logout',
    props: { 'data-test': 'user-menu-logout' },
  })
  return items
})

async function onUserCommand(key: string | number) {
  if (key === 'profile') {
    await router.push({ name: 'profile' })
    return
  }
  if (key === 'changePassword') {
    await router.push({ name: 'changePassword' })
    return
  }
  if (key === 'enablePixie') {
    enablePixie()
    message.success('已启用精灵')
    return
  }
  if (key !== 'logout') return
  const ok = await new Promise<boolean>((resolve) => {
    dialog.warning({
      title: '退出登录',
      content: '确定退出吗？已打开的其它标签页（如病人操作页）也会一并关闭。',
      positiveText: '退出',
      negativeText: '取消',
      onPositiveClick: () => resolve(true),
      onNegativeClick: () => resolve(false),
      onClose: () => resolve(false),
    })
  })
  if (!ok) return
  await signOut()
  // 本页保留并进登录；其它 tab 靠 BroadcastChannel 同步
  await router.replace({ name: 'login', query: { reason: 'logout' } })
  sessionStore.endIntentionalLogout()
}
</script>

<template>
  <NDropdown :options="userMenus" trigger="click" @select="onUserCommand">
    <button type="button" class="user-trigger">
      <NAvatar
        v-if="avatarSrc"
        :key="`img-${avatarNonce}`"
        round
        :size="28"
        :src="avatarSrc"
        class="user-avatar"
      />
      <NAvatar
        v-else
        :key="`text-${avatarNonce}`"
        round
        :size="28"
        color="var(--age-color)"
        class="user-avatar"
      >
        {{ avatarText }}
      </NAvatar>
      <span class="user-name">{{ displayName }}</span>
    </button>
  </NDropdown>
</template>

<style scoped>
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  border: 0;
  background: transparent;
  color: inherit;
  cursor: pointer;
  padding: 2px 4px;
  border-radius: 8px;
}

.user-trigger:hover {
  background: rgba(var(--color-text-rgb), 0.06);
}

.user-avatar {
  color: var(--color-on-primary) !important;
  font-weight: 700;
  flex-shrink: 0;
}

.user-name {
  font-size: inherit;
  max-width: 7em;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
