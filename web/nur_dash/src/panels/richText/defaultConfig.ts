import { createBasePanelConfig } from '../baseConfig'
import type { RichTextPanelConfig } from './types'

const SAMPLE_HTML = [
  '<p><span style="background-color: rgb(255, 192, 203);">三季度护理总值班：刘似箭 13245656788</span></p>',
  '<p><span style="background-color: rgb(255, 192, 203);">三季度科室二线班：庄图南 13888882363</span></p>',
  '<p><span style="background-color: rgb(255, 215, 0);">九月护理质量检查：护理文书、基础护理、患者满意度、护士职业礼仪、心理管理</span></p>',
].join('')

export function createDefaultRichTextConfig(): RichTextPanelConfig {
  return {
    ...createBasePanelConfig({ title: '护士备忘录' }),
    html: SAMPLE_HTML,
  }
}
