import type { Component } from 'vue'
import {
  AlertCircleOutline,
  CalendarOutline,
  ClipboardOutline,
  DocumentTextOutline,
  EllipsisHorizontalOutline,
  HomeOutline,
  ListOutline,
  PeopleOutline,
  PersonOutline,
  PricetagOutline,
  PulseOutline,
  SchoolOutline,
  SettingsOutline,
  ShieldOutline,
  StatsChartOutline,
} from '@vicons/ionicons5'

/**
 * 与 nursing `src/data/menuIcons.ts` 同键同图标（同厂家视觉一致）。
 * 质控独有：home / alert / clipboard / stats / risk / calendar / document / school。
 */
const iconMap: Record<string, Component> = {
  home: HomeOutline,
  alert: AlertCircleOutline,
  clipboard: ClipboardOutline,
  stats: StatsChartOutline,
  risk: PulseOutline,
  calendar: CalendarOutline,
  document: DocumentTextOutline,
  school: SchoolOutline,
  maintain: SettingsOutline,
  settings: SettingsOutline,
  people: PeopleOutline,
  user: PersonOutline,
  role: ShieldOutline,
  perm: ListOutline,
  meta: PricetagOutline,
}

export function menuIconOf(icon: string) {
  return iconMap[icon] ?? EllipsisHorizontalOutline
}
