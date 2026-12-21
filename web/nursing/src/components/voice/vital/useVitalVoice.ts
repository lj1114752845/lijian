import { ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import type { VitalDayItem, VitalSignItem } from '../../../api/vitals'
import { isWavRecorderSupported } from '../../../composables/useWavRecorder'
import type { SheetVoiceField, SheetVoiceReviewRow } from '../sheetVoiceFields'
import {
  applyVitalVoiceRows,
  prepareVitalVoiceInput,
  type VitalDayVoiceDraft,
  type VitalSlotVoiceDraft,
  type VitalVoiceScope,
} from './vitalVoiceFields'

export interface VitalVoiceDeps {
  signItems: Ref<VitalSignItem[]>
  dayItems: Ref<VitalDayItem[]>
  slotForm: Ref<VitalSlotVoiceDraft>
  extraForm: Ref<Record<string, string>>
  dayForm: Ref<VitalDayVoiceDraft>
  slotEditable: Ref<boolean>
  dayEditable: Ref<boolean>
  editLockMessage: Ref<string>
  chartEnabled: (code: string) => boolean
  dayWidget: (item: VitalDayItem) => string
  setDayValue: (code: string, value: string) => void
}

/** 体温单语音会话：体征 / 日项目各自打开，复用同一录音与核对弹窗。 */
export function useVitalVoice(deps: VitalVoiceDeps) {
  const message = useMessage()
  const voiceShow = ref(false)
  const voiceFields = ref<SheetVoiceField[]>([])
  const voiceCurrentValues = ref<Record<string, string>>({})
  const voiceApplying = ref(false)
  const voiceLabel = ref('')
  const voiceScope = ref<VitalVoiceScope | null>(null)

  function clearVoice() {
    voiceShow.value = false
    voiceFields.value = []
    voiceCurrentValues.value = {}
    voiceScope.value = null
    voiceLabel.value = ''
  }

  function openVoice(scope: VitalVoiceScope) {
    const editable = scope === 'slot' ? deps.slotEditable.value : deps.dayEditable.value
    if (!editable) {
      message.warning(deps.editLockMessage.value)
      return
    }
    if (!isWavRecorderSupported()) {
      message.warning('当前访问方式不支持录音，请使用 HTTPS 或 localhost')
      return
    }
    const payload = prepareVitalVoiceInput({
      scope,
      signItems: deps.signItems.value,
      dayItems: deps.dayItems.value,
      chartEnabled: deps.chartEnabled,
      slotEditable: deps.slotEditable.value,
      dayEditable: deps.dayEditable.value,
      slotForm: deps.slotForm.value,
      extraForm: deps.extraForm.value,
      dayForm: deps.dayForm.value,
      dayWidget: deps.dayWidget,
    })
    if (!payload.fields.length) {
      message.warning(scope === 'slot' ? '当前没有可语音录入的体征项' : '当前没有可语音录入的日项目')
      return
    }
    voiceFields.value = payload.fields
    voiceCurrentValues.value = payload.currentValues
    voiceScope.value = scope
    voiceLabel.value = scope === 'slot' ? '体征' : '日项目'
    voiceShow.value = true
  }

  async function onVoiceConfirm(rows: SheetVoiceReviewRow[]) {
    const scope = voiceScope.value
    if (!scope) return
    const editable = scope === 'slot' ? deps.slotEditable.value : deps.dayEditable.value
    if (!editable) {
      message.warning(deps.editLockMessage.value)
      clearVoice()
      return
    }
    voiceApplying.value = true
    try {
      applyVitalVoiceRows(rows, {
        scope,
        slotForm: deps.slotForm.value,
        extraForm: deps.extraForm.value,
        setDayValue: deps.setDayValue,
      })
      message.success(`已回填 ${rows.length} 项`)
      clearVoice()
    } catch (error) {
      message.error(error instanceof Error ? error.message : '回填失败')
    } finally {
      voiceApplying.value = false
    }
  }

  return {
    voiceShow,
    voiceFields,
    voiceCurrentValues,
    voiceApplying,
    voiceLabel,
    openVoice,
    onVoiceConfirm,
    clearVoice,
  }
}
