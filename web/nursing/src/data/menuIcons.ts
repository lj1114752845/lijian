import type { Component } from 'vue'
import { EllipsisHorizontalOutline } from '@vicons/ionicons5'
import {
  HealthAlert,
  HealthAlertCircle,
  HealthBook,
  HealthClinicalDoc,
  HealthClinicalRecord,
  HealthDocAccepted,
  HealthHandover,
  HealthHeartbeat,
  HealthHospitalBed,
  HealthLab,
  HealthNurse,
  HealthPatientBand,
  HealthPda,
  HealthPeople,
  HealthPrescription,
  HealthSettings,
  HealthShield,
  HealthTask,
  HealthThermometer,
} from './healthIcons'

/** 侧栏菜单 icon 键 → 组件；业务入口优先 Health Icons */
const iconMap: Record<string, Component> = {
  bed: HealthHospitalBed,
  task: HealthTask,
  /** 床旁：PDA */
  pda: HealthPda,
  form: HealthClinicalRecord,
  temp: HealthThermometer,
  handover: HealthHandover,
  list: HealthPrescription,
  lab: HealthLab,
  clipboard: HealthClinicalDoc,
  'shield-check': HealthShield,
  alert: HealthAlert,
  'alert-circle': HealthAlertCircle,
  pulse: HealthHeartbeat,
  heartbeat: HealthHeartbeat,
  'check-fix': HealthDocAccepted,
  /** 「质控检查」菜单用的键名（`/check-issues`）；此前漏映射，一直显示兜底省略号 */
  'check-form': HealthDocAccepted,
  wristband: HealthPatientBand,
  label: HealthPatientBand,
  media: HealthBook,
  maintain: HealthSettings,
  settings: HealthSettings,
  people: HealthPeople,
  user: HealthNurse,
}

export function menuIconOf(icon: string) {
  return iconMap[icon] ?? EllipsisHorizontalOutline
}
