import type { BasePanelConfig } from '../baseConfig'

export type EduMediaFit = 'contain' | 'cover'

export interface EduMediaItem {
  resourceId: string
  url: string
  contentType: string
  fileName: string
}

export interface EduMediaPanelConfig extends BasePanelConfig {
  /** 轮播资源（布局只存引用，不存文件） */
  items: EduMediaItem[]
  /** 图片轮播间隔（秒）；视频播完立即切下一张，不遵守本间隔 */
  intervalSec: number
  fit: EduMediaFit
  /** 静音播放；默认 false（有声） */
  muted: boolean
}
