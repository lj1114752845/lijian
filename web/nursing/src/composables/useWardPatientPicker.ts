import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import type { SelectOption } from 'naive-ui'
import { listBedPatients } from '../api/bed'
import { onRealtimeEvent } from '../api/realtime'
import { realtimeEventMatchesWard } from './useRealtimeReload'
import { useWorkingWard } from './useWorkingWard'
import type { BedPatient } from '../types/bed'
import { formatPatientLabel } from '../utils/format'
import { createUiNotice } from '../utils/uiNotice'

/**
 * 病区页共用：选病人下拉 + 拉床 + 换病区清空 + PATIENT_CHANGED 静默刷新。
 */
export function useWardPatientPicker() {
  const uiNotice = createUiNotice()
  const { wardCode, wardMatchKeys, loadWards } = useWorkingWard()

  const loadingPatients = ref(false)
  const patients = ref<BedPatient[]>([])
  const selectedCureNo = ref<string | null>(null)

  const patientOptions = computed<SelectOption[]>(() =>
    patients.value
      .filter((p) => (p.cureNo ?? '').trim())
      .map((p) => ({
        value: p.cureNo,
        label: formatPatientLabel(p.bedNo, p.name, p.cureNo),
      }))
      .sort((a, b) => String(a.label).localeCompare(String(b.label), 'zh')),
  )

  const selectedPatient = computed(
    () => patients.value.find((p) => p.cureNo === selectedCureNo.value) ?? null,
  )

  async function loadPatients() {
    if (!wardCode.value) {
      patients.value = []
      selectedCureNo.value = null
      return
    }
    loadingPatients.value = true
    try {
      patients.value = await listBedPatients(wardCode.value)
      if (
        selectedCureNo.value &&
        !patients.value.some((p) => p.cureNo === selectedCureNo.value)
      ) {
        selectedCureNo.value = null
      }
    } catch (e) {
      patients.value = []
      uiNotice.error(e instanceof Error ? e.message : '加载病人失败')
    } finally {
      loadingPatients.value = false
    }
  }

  onMounted(async () => {
    await loadWards()
    await loadPatients()
  })

  watch(wardCode, () => {
    selectedCureNo.value = null
    void loadPatients()
  })

  const stopRealtime = onRealtimeEvent((e) => {
    if (e.type !== 'PATIENT_CHANGED') return
    if (!realtimeEventMatchesWard(e.wardCode, wardMatchKeys.value)) return
    void loadPatients()
  })
  onUnmounted(() => stopRealtime())

  return {
    wardCode,
    uiNotice,
    loadingPatients,
    patients,
    selectedCureNo,
    patientOptions,
    selectedPatient,
    loadPatients,
  }
}
