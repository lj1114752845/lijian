/**
 * 大屏面板目录：内置 chart/table（data-panel）+ 可扩展自定义面板。
 * 新增类型：写 definition → registerPanel，勿再改 DashPanel / Inspector 硬开关。
 */
import {
  DEFAULT_BED_PANEL_H,
  DEFAULT_BED_PANEL_W,
  DEFAULT_EDU_MEDIA_PANEL_H,
  DEFAULT_EDU_MEDIA_PANEL_W,
  DEFAULT_PANEL_H,
  DEFAULT_PANEL_W,
  DEFAULT_RICH_PANEL_H,
  DEFAULT_RICH_PANEL_W,
} from '../model/types'
import BedCardPanelBody from './bedCard/BedCardPanelBody.vue'
import { createDefaultBedCardConfig } from './bedCard/defaultConfig'
import BedCardPanelSettings from './bedCard/BedCardPanelSettings.vue'
import { normalizeBedCardConfig } from './bedCard/normalize'
import ChartPanelSettings from './dataPanel/ChartPanelSettings.vue'
import {
  createDefaultChartConfig,
  createDefaultTableConfig,
  normalizeDataPanelConfig,
} from './dataPanel/defaultConfig'
import TablePanelSettings from './dataPanel/TablePanelSettings.vue'
import { registerPanel } from './definition'
import EduMediaPanelBody from './eduMedia/EduMediaPanelBody.vue'
import { createDefaultEduMediaConfig } from './eduMedia/defaultConfig'
import EduMediaPanelSettings from './eduMedia/EduMediaPanelSettings.vue'
import { normalizeEduMediaConfig } from './eduMedia/normalize'
import RichTextPanelBody from './richText/RichTextPanelBody.vue'
import { createDefaultRichTextConfig } from './richText/defaultConfig'
import { normalizeRichTextConfig } from './richText/normalize'

let registered = false

export function ensurePanelCatalog(): void {
  if (registered) return
  registered = true

  registerPanel({
    type: 'chart',
    label: '图表',
    defaultSize: { w: DEFAULT_PANEL_W * 2, h: DEFAULT_PANEL_H * 2 },
    usesDataSource: true,
    usesAutoCycle: true,
    dataPanelKind: 'chart',
    createDefaultConfig: createDefaultChartConfig,
    normalizeConfig: (raw) => normalizeDataPanelConfig(raw, createDefaultChartConfig()),
    Settings: ChartPanelSettings,
  })

  registerPanel({
    type: 'table',
    label: '数据表格',
    defaultSize: { w: 40, h: 30 },
    usesDataSource: true,
    usesAutoCycle: true,
    dataPanelKind: 'table',
    createDefaultConfig: createDefaultTableConfig,
    normalizeConfig: (raw) => normalizeDataPanelConfig(raw, createDefaultTableConfig()),
    Settings: TablePanelSettings,
  })

  registerPanel({
    type: 'bedCard',
    label: '床位卡',
    defaultSize: { w: DEFAULT_BED_PANEL_W, h: DEFAULT_BED_PANEL_H },
    usesDataSource: true,
    usesAutoCycle: true,
    createDefaultConfig: createDefaultBedCardConfig,
    normalizeConfig: (raw) => normalizeBedCardConfig(raw),
    Settings: BedCardPanelSettings,
    Body: BedCardPanelBody,
  })

  registerPanel({
    type: 'richText',
    label: '护士备忘录',
    defaultSize: { w: DEFAULT_RICH_PANEL_W, h: DEFAULT_RICH_PANEL_H },
    bodyInteractiveInView: true,
    createDefaultConfig: createDefaultRichTextConfig,
    normalizeConfig: (raw) => normalizeRichTextConfig(raw),
    Body: RichTextPanelBody,
  })

  registerPanel({
    type: 'eduMedia',
    label: '健康宣教',
    defaultSize: { w: DEFAULT_EDU_MEDIA_PANEL_W, h: DEFAULT_EDU_MEDIA_PANEL_H },
    createDefaultConfig: createDefaultEduMediaConfig,
    normalizeConfig: (raw) => normalizeEduMediaConfig(raw),
    Settings: EduMediaPanelSettings,
    Body: EduMediaPanelBody,
  })
}
