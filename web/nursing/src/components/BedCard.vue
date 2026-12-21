<script setup lang="ts">
import { computed } from 'vue'
import { NIcon, useMessage } from 'naive-ui'
import type { BedPatient } from '../types/bed'
import {
  filterHoverActionsByPermission,
  openPatientClinical,
  resolveHoverActions,
} from '../data/bedActions'
import { patientToRow } from '../bedCard/row'
import { useBedCardLayout } from '../composables/useBedCardLayout'
import BedCardCanvas from './bedCard/BedCardCanvas.vue'
import { injectSession } from '../composables/useSession'

const props = defineProps<{
  patient: BedPatient
}>()

const message = useMessage()
const { layout } = useBedCardLayout()
const { session } = injectSession()
const row = computed(() => patientToRow(props.patient))
const actions = computed(() =>
  filterHoverActionsByPermission(
    resolveHoverActions(layout.value.hoverActions),
    session.value?.user.permissions,
    session.value?.user.reserved,
  ),
)

function runAction(key: string) {
  const action = actions.value.find((a) => a.key === key)
  if (!action) {
    message.warning('没有该操作权限')
    return
  }
  const cureNo = props.patient.cureNo?.trim()
  if (!cureNo) {
    message.warning('该病人缺少诊疗号，无法打开')
    return
  }
  openPatientClinical(cureNo, action.path)
}
</script>

<template>
  <article class="bed-card-wrap">
    <BedCardCanvas :layout="layout" :row="row" class="info-face">
      <div class="actions" @click.stop>
        <div class="actions-top">
          <span class="bed-no">{{ patient.bedNo }}</span>
          <span class="hover-name" :class="patient.gender">{{ patient.name }}</span>
        </div>
        <div class="action-grid">
          <button
            v-for="item in actions"
            :key="item.key"
            type="button"
            class="action"
            @click="runAction(item.key)"
          >
            <span class="action-icon" :style="{ color: item.color }">
              <NIcon :component="item.icon" />
            </span>
            <span class="action-label">{{ item.label }}</span>
          </button>
        </div>
      </div>
    </BedCardCanvas>
  </article>
</template>

<style scoped>
.bed-card-wrap {
  position: relative;
  display: inline-block;
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease;
}

.bed-card-wrap:hover {
  z-index: 3;
  transform: translateY(var(--hover-lift));
  box-shadow: 0 10px 22px var(--card-shadow);
}

.actions {
  position: absolute;
  inset: 0;
  padding: 10px 12px;
  background: var(--card-hover-bg);
  opacity: 0;
  pointer-events: none;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  transition: opacity 0.15s ease;
  border-radius: inherit;
}

.bed-card-wrap:hover .actions {
  opacity: 1;
  pointer-events: auto;
}

.actions-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.bed-no {
  font-size: 22px;
  font-weight: 900;
  color: var(--color-text);
}

.hover-name {
  font-size: 18px;
  font-weight: 800;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hover-name.female {
  color: var(--name-female);
}

.hover-name.male {
  color: var(--name-male);
}

.action-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  flex: 1;
  min-height: 0;
  margin-top: 4px;
  gap: 2px;
  align-content: center;
}

.action {
  min-width: 0;
  min-height: 0;
  padding: 0;
  border: 0;
  background: transparent;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
}

.action-icon {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  background: var(--card-action-bg);
}

.action-icon :deep(.n-icon) {
  font-size: 1.2em;
}

.action-label {
  font-size: 12px;
  line-height: 1.1;
  color: var(--color-text-secondary);
  font-weight: 600;
  white-space: nowrap;
}
</style>
