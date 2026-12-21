import { missingAdditionalOptions } from '../choice/selection'
import type { SheetItem } from '../entities/meta/SheetItem'
import { isMediaControlType, isMediaValueEmpty } from '../utils/mediaUpload'
import { isCompleteNumberValue, isNumberControlType } from '../utils/numberInput'

/**
 * 字段校验（写入 item.errors）：
 * 1. 不可见字段不校验
 * 2. 必填且为空 → 必填错误
 * 3. CustomRegex：值非空且不匹配 → 格式错误
 * 按钮脚本的 validate/message 走 onMessage，不在此处。
 */

export function validateItem(item: SheetItem): string[] {
  const errors: string[] = []
  if (item.ui.visible === 0) return errors

  // TableSheet：容器项，必填表示至少有一行子记录 id
  if (item.controlType === 'TableSheet') {
    if (item.ui.required === 1 && item.data.isEmpty) {
      errors.push(`请添加${item.caption}`)
    }
    return errors
  }

  // Image / Video / File：value=url(|…)，按解析后判空
  if (isMediaControlType(item.controlType)) {
    if (item.ui.required === 1 && isMediaValueEmpty(item.data.value)) {
      errors.push(`请上传${item.caption}`)
    }
    return errors
  }

  if (item.ui.required === 1 && item.data.isEmpty) {
    errors.push(`请填写${item.caption}`)
    return errors
  }

  if (!item.data.isEmpty && isNumberControlType(item.controlType)) {
    if (!isCompleteNumberValue(String(item.data.value ?? ''))) {
      errors.push(`${item.caption}须为数字`)
    }
  }

  if (!item.data.isEmpty && item.customRegex) {
    try {
      if (!new RegExp(item.customRegex).test(String(item.data.value ?? ''))) {
        errors.push(item.customRegexMessage ?? '格式不正确')
      }
    } catch {
      errors.push('校验规则配置无效')
    }
  }

  for (const opt of missingAdditionalOptions(
    item.options,
    item.data.value,
    item.data.additionalText,
  )) {
    errors.push(`请填写「${opt.text}」的补充说明`)
  }

  return errors
}
