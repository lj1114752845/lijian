import { ensurePanelCatalog } from '../panels/catalog'
import { getPanelDef } from '../panels/definition'
import { defaultDashSkinId } from '../skins'
import { newId } from './id'
import {
  GRID_COLS,
  GRID_ROWS,
  type DashApp,
  type DashPage,
  type DashPanel,
  type DashPanelType,
} from './types'

ensurePanelCatalog()

export function createEmptyPage(name = '页面 1'): DashPage {
  return {
    id: newId('page'),
    name,
    panels: [],
  }
}

export function createPanelByType(
  type: DashPanelType,
  slot: { x: number; y: number },
): DashPanel | null {
  const def = getPanelDef(type)
  if (!def) return null
  return {
    id: newId('panel'),
    type: def.type,
    x: slot.x,
    y: slot.y,
    w: def.defaultSize.w,
    h: def.defaultSize.h,
    config: def.createDefaultConfig(),
  }
}

/** 默认白板：一页、无面板 */
export function createDefaultApp(): DashApp {
  const page = createEmptyPage('页面 1')
  return {
    version: 1,
    common: {
      title: '护理大屏',
      cols: GRID_COLS,
      rows: GRID_ROWS,
      margin: [0, 0],
      theme: defaultDashSkinId,
      activePageId: page.id,
      header: {
        visible: true,
        showHospital: true,
        showClock: true,
        showWard: true,
        hospital: { fontSize: 18, color: '' },
        clock: { fontSize: 14, color: '' },
        ward: { fontSize: 14, color: '' },
        showLogout: true,
      },
      footer: {
        visible: true,
        marqueeText: '欢迎使用护理大屏 · 请关注病区动态与护理重点',
        marqueeFontSize: 14,
        marqueeColor: '',
        marqueeSpeedSec: 28,
        showMarquee: true,
        showPageSwitch: true,
      },
      autoScrollIntervalSec: 8,
      autoRefreshIntervalSec: 60,
    },
    pages: [page],
  }
}
