/**
 * Health Icons 按需入口（@healthicons/vue，sideEffects:false）。
 * 只 named-import 业务菜单用到的图标；通用箭头/关闭仍用 @vicons。
 * size 默认 1em，适配 NIcon。
 */
import { defineComponent, h, type Component } from 'vue'
import {
  AlertCircle as AlertCircleRaw,
  AlertTriangle as AlertTriangleRaw,
  Allergies as AllergiesRaw,
  Book as BookRaw,
  ClinicalF as ClinicalDocRaw,
  ClinicalFe as ClinicalRecordRaw,
  GroupDiscussionMeeting as HandoverRaw,
  Health as HealthShieldRaw,
  HealthWorkerForm as TaskFormRaw,
  Heartbeat as HeartbeatRaw,
  Hospitalized as HospitalBedRaw,
  IDocumentsAccepted as DocAcceptedRaw,
  IGroupsPerspectiveCrowd as PeopleGroupRaw,
  INoteAction as NoteActionRaw,
  Mobile as PdaRaw,
  Nurse as NurseRaw,
  PatientBand as PatientBandRaw,
  PrescriptionDocument as PrescriptionRaw,
  TestTubes as TestTubesRaw,
  ThermometerDigital as ThermometerRaw,
  UiSettings as SettingsRaw,
} from '@healthicons/vue'

function forMenu(Raw: Component, name: string): Component {
  return defineComponent({
    name,
    inheritAttrs: false,
    setup(_, { attrs }) {
      return () =>
        h(Raw, {
          ...attrs,
          size: (attrs.size as string | number | undefined) ?? '1em',
          variant: 'outline',
        })
    },
  })
}

/** 床位卡 */
export const HealthHospitalBed = forMenu(HospitalBedRaw, 'HealthHospitalBed')
/** 床旁执行：手持 PDA / 移动护理端 */
export const HealthPda = forMenu(PdaRaw, 'HealthPda')
/** 腕带打印等 */
export const HealthPatientBand = forMenu(PatientBandRaw, 'HealthPatientBand')
/** 质控任务 */
export const HealthShield = forMenu(HealthShieldRaw, 'HealthShield')
/** 护理任务 */
export const HealthTask = forMenu(TaskFormRaw, 'HealthTask')
/** 护理记录 */
export const HealthClinicalRecord = forMenu(ClinicalRecordRaw, 'HealthClinicalRecord')
/** 评估 / 质控记录分组 */
export const HealthClinicalDoc = forMenu(ClinicalDocRaw, 'HealthClinicalDoc')
/** 体温单 */
export const HealthThermometer = forMenu(ThermometerRaw, 'HealthThermometer')
/** 护理交班 */
export const HealthHandover = forMenu(HandoverRaw, 'HealthHandover')
/** 医嘱 */
export const HealthPrescription = forMenu(PrescriptionRaw, 'HealthPrescription')
/** 检查检验 */
export const HealthLab = forMenu(TestTubesRaw, 'HealthLab')
/** 过敏史 */
export const HealthAllergies = forMenu(AllergiesRaw, 'HealthAllergies')
/** 上报 / 高危 */
export const HealthAlert = forMenu(AlertTriangleRaw, 'HealthAlert')
export const HealthAlertCircle = forMenu(AlertCircleRaw, 'HealthAlertCircle')
/** 指标关注 */
export const HealthHeartbeat = forMenu(HeartbeatRaw, 'HealthHeartbeat')
/** 检查整改 */
export const HealthDocAccepted = forMenu(DocAcceptedRaw, 'HealthDocAccepted')
/** 宣教资源 */
export const HealthBook = forMenu(BookRaw, 'HealthBook')
/** 病区维护 */
export const HealthSettings = forMenu(SettingsRaw, 'HealthSettings')
/** 医疗组 */
export const HealthPeople = forMenu(PeopleGroupRaw, 'HealthPeople')
/** 护理人员 */
export const HealthNurse = forMenu(NurseRaw, 'HealthNurse')
/** 待办备注类 */
export const HealthNote = forMenu(NoteActionRaw, 'HealthNote')
