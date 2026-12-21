import type { Component } from 'vue'
import type { BasePanelConfig } from './baseConfig'

/**
 * 大屏面板定义（可扩展注册）。
 *
 * - `dataPanelKind`：走 @lijian/data-panel 的 ChartPanel / TablePanel
 * - `Body`：自定义面板体（床位卡 / 备忘录 / 宣教等）
 * - `Settings`：配置缺口 — 继承面板自行实现专有配置 UI；无则只显示壳层公共项
 */
export interface DashPanelDefinition<C extends BasePanelConfig = BasePanelConfig> {
  type: string
  label: string
  defaultSize: { w: number; h: number }
  /** 检查器是否展示存过 / dataArgs */
  usesDataSource?: boolean
  /** 是否参与自动滚动 / 刷新 */
  usesAutoCycle?: boolean
  /** 展示模式下 body 可交互 */
  bodyInteractiveInView?: boolean
  /** 基于 data-panel；与 Body 二选一（有 kind 时用库组件） */
  dataPanelKind?: 'chart' | 'table'
  createDefaultConfig: () => C
  normalizeConfig: (raw: unknown) => C
  /** 配置缺口 */
  Settings?: Component
  /** 自定义 body；dataPanelKind 有值时忽略 */
  Body?: Component
}

const registry = new Map<string, DashPanelDefinition>()

export function registerPanel(def: DashPanelDefinition): void {
  if (!def.type.trim()) throw new Error('panel type 不能为空')
  registry.set(def.type, def)
}

export function getPanelDef(type: string): DashPanelDefinition | undefined {
  return registry.get(type)
}

export function listPanelDefs(): DashPanelDefinition[] {
  return [...registry.values()]
}

export function panelTypeLabel(type: string): string {
  return registry.get(type)?.label ?? type
}
