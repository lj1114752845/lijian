<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AdverseMyReportsPanel from '../components/adverse/AdverseMyReportsPanel.vue'
import AdverseWardReportsPanel from '../components/adverse/AdverseWardReportsPanel.vue'
import { injectSession } from '../composables/useSession'
import { hasPermission } from '../data/menus'

const { session } = injectSession()

/** 我的上报 */
const canMine = computed(() =>
  hasPermission(
    session.value?.user?.permissions,
    'clinical:qc-adverse',
    session.value?.user?.reserved,
  ),
)

/** 本病区全病区查看（子权限） */
const canWard = computed(() =>
  hasPermission(
    session.value?.user?.permissions,
    'clinical:qc-adverse-ward',
    session.value?.user?.reserved,
  ),
)

const canPage = computed(() => canMine.value || canWard.value)
const showTabs = computed(() => canMine.value && canWard.value)

const tab = ref<'mine' | 'ward'>('mine')

watch(
  [canMine, canWard],
  () => {
    if (canMine.value && !canWard.value) tab.value = 'mine'
    else if (!canMine.value && canWard.value) tab.value = 'ward'
    else if (canMine.value && canWard.value && tab.value !== 'mine' && tab.value !== 'ward') {
      tab.value = 'mine'
    }
  },
  { immediate: true },
)
</script>

<template>
  <div class="page">
    <div class="head">
      <div class="title">上报记录</div>
      <div v-if="showTabs" class="seg" role="tablist" aria-label="上报记录切换">
        <button
          type="button"
          role="tab"
          class="seg-btn"
          :aria-selected="tab === 'mine'"
          :class="{ active: tab === 'mine' }"
          @click="tab = 'mine'"
        >
          我的上报
        </button>
        <button
          type="button"
          role="tab"
          class="seg-btn"
          :aria-selected="tab === 'ward'"
          :class="{ active: tab === 'ward' }"
          @click="tab = 'ward'"
        >
          本病区
        </button>
      </div>
    </div>
    <div v-if="canPage" class="body">
      <AdverseMyReportsPanel v-if="tab === 'mine' && canMine" />
      <AdverseWardReportsPanel v-else-if="tab === 'ward' && canWard" />
    </div>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  height: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  border-bottom: 1px solid var(--color-border);
}

.title {
  font-size: 15px;
  font-weight: 700;
}

.seg {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mix-color-text-6-color-surface);
}

.seg-btn {
  border: 0;
  background: transparent;
  padding: 4px 12px;
  border-radius: 6px;
  font-size: 12px;
  cursor: pointer;
  color: var(--color-text-muted);
}

.seg-btn.active {
  background: var(--color-surface);
  color: var(--color-text);
  font-weight: 600;
  box-shadow: 0 0 0 1px var(--color-border);
}

.body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
</style>
