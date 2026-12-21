<script setup lang="ts">
import { computed, inject, ref, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NIcon, NInput, NPopover, NScrollbar, NSpin } from 'naive-ui'
import { SwapHorizontalOutline } from '@vicons/ionicons5'
import type { BedPatient } from '../../types/bed'
import { useNurseLevelColors } from '../../composables/useNurseLevelColors'
import { useRiskTagColors } from '../../composables/useRiskTagColors'
import { formatStayDuration } from '../../utils/format'
import NurseLoading from '../../components/NurseLoading.vue'

const { resolveRiskTagBg } = useRiskTagColors()
const { resolveNurseLevelBg, resolveNurseLevelFg, resolveNurseLevelName } = useNurseLevelColors()

const route = useRoute()
const router = useRouter()

const patients = inject<Ref<BedPatient[]>>('clinicalPatients')
const loadingPatients = inject<Ref<boolean>>('clinicalPatientsLoading')

const switchOpen = ref(false)
const switchKeyword = ref('')

const cureNo = computed(() => String(route.query.cureNo ?? '').trim())

const currentPatient = computed(
  () => (patients?.value ?? []).find((p) => p.cureNo === cureNo.value) ?? null,
)

const filteredPatients = computed(() => {
  const list = patients?.value ?? []
  const kw = switchKeyword.value.trim().toLowerCase()
  if (!kw) return list
  return list.filter((p) => {
    const hay = `${p.bedNo} ${p.name} ${p.cureNo}`.toLowerCase()
    return hay.includes(kw)
  })
})

const genderLabel = computed(() => {
  const g = currentPatient.value?.gender
  if (g === 'female') return '女'
  if (g === 'male') return '男'
  return ''
})

const riskList = computed(() => {
  const raw = currentPatient.value?.riskTags?.trim() ?? ''
  if (!raw) return [] as string[]
  return raw
    .split(/[,，、\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)
    .slice(0, 4)
})

const nurseName = computed(() => currentPatient.value?.nurses?.[0]?.name ?? '')
const doctorName = computed(() => currentPatient.value?.doctors?.[0]?.name ?? '')
const canSwitch = computed(() => (patients?.value?.length ?? 0) > 0)

const stayDuration = computed(() => {
  const p = currentPatient.value
  if (!p?.admitDate) return ''
  return formatStayDuration(p.admitDate)
})

function switchPatient(next: BedPatient) {
  switchOpen.value = false
  switchKeyword.value = ''
  if (next.cureNo === cureNo.value) return
  void router.replace({
    name: route.name ?? 'clinicalAssess',
    query: { cureNo: next.cureNo },
  })
}

function onSwitchShow(show: boolean) {
  switchOpen.value = show
  if (!show) switchKeyword.value = ''
}
</script>

<template>
  <div class="toolbar">
    <div v-if="currentPatient" class="patient-strip" :class="currentPatient.gender">
      <div class="bed-badge" :title="`${currentPatient.bedNo}床`">
        {{ currentPatient.bedNo }}床
      </div>

      <div class="identity">
        <div class="name-row">
          <span class="name">{{ currentPatient.name }}</span>
          <span
            v-if="currentPatient.careLevel || currentPatient.careLevelCode"
            class="care-chip"
            :style="{
              background: resolveNurseLevelBg(currentPatient.careLevelCode || currentPatient.careLevel),
              color: resolveNurseLevelFg(currentPatient.careLevelCode || currentPatient.careLevel),
            }"
          >{{ resolveNurseLevelName(currentPatient.careLevelCode, currentPatient.careLevel) }}</span>
          <span
            v-for="tag in riskList"
            :key="tag"
            class="risk-chip"
            :style="{ background: resolveRiskTagBg(tag) }"
          >{{ tag }}</span>
          <NPopover
            :show="switchOpen"
            trigger="click"
            placement="bottom-start"
            :show-arrow="false"
            display-directive="show"
            @update:show="onSwitchShow"
          >
            <template #trigger>
              <NButton
                class="switch-btn"
                size="tiny"
                quaternary
                :disabled="!canSwitch"
                :loading="loadingPatients ?? false"
                title="切换同病区病人"
              >
                <template #icon>
                  <NIcon :component="SwapHorizontalOutline" :size="14" />
                </template>
                切换
              </NButton>
            </template>
            <div class="switch-panel">
              <NInput
                v-model:value="switchKeyword"
                size="small"
                clearable
                placeholder="床号 / 姓名 / 诊疗号"
                class="switch-filter"
              />
              <NSpin :show="loadingPatients ?? false" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
                <NScrollbar style="max-height: 280px">
                  <div class="switch-list">
                    <button
                      v-for="p in filteredPatients"
                      :key="p.cureNo"
                      type="button"
                      class="switch-item"
                      :class="{ active: p.cureNo === cureNo, [p.gender]: true }"
                      @click="switchPatient(p)"
                    >
                      <span class="si-bed">{{ p.bedNo }}床</span>
                      <span class="si-name">{{ p.name }}</span>
                      <span class="si-meta">{{ p.gender === 'female' ? '女' : '男' }} · {{ p.age }}</span>
                    </button>
                    <div v-if="filteredPatients.length === 0" class="switch-empty">无匹配病人</div>
                  </div>
                </NScrollbar>
              </NSpin>
            </div>
          </NPopover>
        </div>
        <div class="meta-row">
          <span v-if="genderLabel || currentPatient.age" class="meta-item">
            {{ [genderLabel, currentPatient.age].filter(Boolean).join(' · ') }}
          </span>
          <span class="meta-item mono">{{ currentPatient.cureNo }}</span>
          <span v-if="currentPatient.admitDate" class="meta-item">入 {{ currentPatient.admitDate }}</span>
          <span v-if="stayDuration" class="meta-item stay">{{ stayDuration }}</span>
          <span v-if="doctorName" class="meta-item">医 {{ doctorName }}</span>
          <span v-if="nurseName" class="meta-item">护 {{ nurseName }}</span>
          <span v-if="currentPatient.diagnosis" class="meta-item diag" :title="currentPatient.diagnosis">
            {{ currentPatient.diagnosis }}
          </span>
        </div>
      </div>
    </div>

    <div v-else class="patient-empty">
      <span class="empty-text">未选择病人</span>
      <NPopover
        v-if="canSwitch"
        :show="switchOpen"
        trigger="click"
        placement="bottom-start"
        :show-arrow="false"
        @update:show="onSwitchShow"
      >
        <template #trigger>
          <NButton size="tiny" quaternary :loading="loadingPatients ?? false">
            <template #icon>
              <NIcon :component="SwapHorizontalOutline" :size="14" />
            </template>
            选择病人
          </NButton>
        </template>
        <div class="switch-panel">
          <NInput
            v-model:value="switchKeyword"
            size="small"
            clearable
            placeholder="床号 / 姓名 / 诊疗号"
            class="switch-filter"
          />
          <NScrollbar style="max-height: 280px">
            <div class="switch-list">
              <button
                v-for="p in filteredPatients"
                :key="p.cureNo"
                type="button"
                class="switch-item"
                :class="p.gender"
                @click="switchPatient(p)"
              >
                <span class="si-bed">{{ p.bedNo }}床</span>
                <span class="si-name">{{ p.name }}</span>
                <span class="si-meta">{{ p.gender === 'female' ? '女' : '男' }} · {{ p.age }}</span>
              </button>
              <div v-if="filteredPatients.length === 0" class="switch-empty">无匹配病人</div>
            </div>
          </NScrollbar>
        </div>
      </NPopover>
    </div>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  flex: 1;
  height: 100%;
  padding: 0 4px 0 0;
  box-sizing: border-box;
  user-select: none;
  cursor: default;
}

.patient-strip {
  display: flex;
  align-items: stretch;
  gap: 10px;
  min-width: 0;
  flex: 1;
  height: calc(var(--header-h) - 12px);
  max-height: 44px;
  box-sizing: border-box;
}

.bed-badge {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  align-self: stretch;
  width: fit-content;
  min-width: 44px;
  padding: 0 10px;
  box-sizing: border-box;
  border-radius: 8px;
  color: var(--color-on-primary);
  white-space: nowrap;
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0.02em;
  line-height: 1;
}

.patient-strip.female .bed-badge {
  background: linear-gradient(160deg, var(--card-female-from), var(--card-female-to));
}

.patient-strip.male .bed-badge {
  background: linear-gradient(160deg, var(--card-male-from), var(--card-male-to));
}

.identity {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 2px;
}

.name-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.name {
  font-size: 17px;
  font-weight: 700;
  line-height: 1.1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.patient-strip.female .name {
  color: var(--name-female);
}

.patient-strip.male .name {
  color: var(--name-male);
}

.switch-btn {
  flex-shrink: 0;
  margin-left: 2px;
  color: var(--color-primary);
}

.care-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 700;
  line-height: 1;
}

.risk-chip {
  display: inline-grid;
  place-items: center;
  box-sizing: border-box;
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  padding: 0;
  border-radius: 4px;
  background: var(--color-error);
  color: var(--color-on-primary);
  font-size: 12px;
  font-weight: 700;
  line-height: 1;
  overflow: hidden;
}

.meta-row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.meta-item {
  flex-shrink: 0;
}

.meta-item.mono {
  font-variant-numeric: tabular-nums;
  color: var(--color-text-muted);
}

.meta-item.stay {
  color: var(--color-primary);
  font-weight: 600;
}

.meta-item.diag {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  color: var(--color-text);
  font-weight: 500;
}

.patient-empty {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
}

.empty-text {
  color: var(--color-text-muted);
  font-size: 13px;
}

.switch-panel {
  width: 280px;
  padding: 10px;
  box-sizing: border-box;
}

.switch-filter {
  margin-bottom: 8px;
}

.switch-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.switch-item {
  display: grid;
  grid-template-columns: 52px minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  color: var(--color-text);
}

.switch-item:hover {
  background: var(--mix-color-primary-10-color-surface);
}

.switch-item.active {
  background: var(--mix-color-primary-14-color-surface);
}

.si-bed {
  font-size: 13px;
  font-weight: 700;
  color: var(--color-text-secondary);
}

.si-name {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.switch-item.female .si-name {
  color: var(--name-female);
}

.switch-item.male .si-name {
  color: var(--name-male);
}

.si-meta {
  font-size: 12px;
  color: var(--color-text-muted);
  white-space: nowrap;
}

.switch-empty {
  padding: 20px 8px;
  text-align: center;
  color: var(--color-text-muted);
  font-size: 13px;
}
</style>
