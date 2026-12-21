import type { BasePanelConfig } from '../baseConfig'

export interface RichTextPanelConfig extends BasePanelConfig {
  /** 富文本 HTML（本地配置持久化） */
  html: string
}
