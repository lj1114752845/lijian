import type { ControlType } from '../types/config'

/** 隐藏存储项：落库、跑脚本，不进界面 */
export function isHiddenControlType(controlType: ControlType | string): boolean {
  return controlType === 'Hidden'
}

/**
 * 不进 CE / DOM 展示列的类型。
 * - DataSource：不落库，写 $Data
 * - Hidden：落库，写字段值
 * - TableSheet：表容器
 */
export function isPresentationOmittedControlType(
  controlType: ControlType | string,
): boolean {
  return (
    controlType === 'DataSource' ||
    controlType === 'Hidden' ||
    controlType === 'TableSheet'
  )
}
