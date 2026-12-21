import type { GlobalThemeOverrides } from 'naive-ui'
import { hexToRgbChannels, mixHex, withChrome108ColorVars } from '../../chrome108Color'

/** 与护理端 web/nursing/src/theme.ts SkinId 对齐 */
export type DashSkinId = 'ocean' | 'mint' | 'violet' | 'coral' | 'sunset' | 'night'

export interface DashSkin {
  id: DashSkinId
  name: string
  swatch: string
  mode: 'light' | 'dark'
  naive: { primary: string; primaryHover: string; primaryPressed: string }
  /** 大屏壳层 + 床卡性别色（对齐护理 token） */
  vars: Record<string, string>
}

function shell(input: {
  primary: string
  primaryHover: string
  primaryPressed: string
  canvas: string
  chrome: string
  panel: string
  panelBody: string
  panelHeader: string
  border: string
  text: string
  textH: string
  textMuted: string
  gridLine: string
  shadow: string
  femaleFrom: string
  femaleTo: string
  femaleBorder: string
  maleFrom: string
  maleTo: string
  maleBorder: string
  nameFemale: string
  nameMale: string
  age: string
  careBg: string
  careFg: string
  success?: string
  warning?: string
  error?: string
  info?: string
  successText?: string
  warningText?: string
  infoText?: string
}): DashSkin['vars'] {
  // 大屏 LoginBackdrop / AppLogo 用 --brand 混合；与宿主 token 对齐补 rgb + mix
  const brand = input.primary
  return {
    ...withChrome108ColorVars(
      {
        '--color-primary': input.primary,
        '--color-primary-hover': input.primaryHover,
        '--color-primary-pressed': input.primaryPressed,
        '--brand': brand,
        '--color-surface': input.panel,
        '--color-border': input.border,
        '--color-text': input.text,
        '--color-success': input.success ?? '#18a058',
        '--color-warning': input.warning ?? '#f0a020',
        '--color-error': input.error ?? '#d03050',
        '--color-info': input.info ?? '#2080f0',
        '--color-success-text': input.successText ?? '#237804',
        '--color-warning-text': input.warningText ?? '#b45309',
        '--color-info-text': input.infoText ?? '#1971c2',
      },
      [
        { left: 'brand', pct: 45, right: 'white' },
        { left: 'brand', pct: 50, right: 'white' },
      ],
    ),
    '--accent': input.primary,
    '--canvas-bg': input.canvas,
    '--chrome-bg': input.chrome,
    '--panel-bg': input.panel,
    '--panel-body-bg': input.panelBody,
    '--panel-header-bg': input.panelHeader,
    '--panel-border': input.border,
    '--text': input.text,
    '--text-h': input.textH,
    '--text-muted': input.textMuted,
    '--grid-line': input.gridLine,
    '--shadow': input.shadow,
    '--card-female-from': input.femaleFrom,
    '--card-female-to': input.femaleTo,
    '--card-female-border': input.femaleBorder,
    '--card-male-from': input.maleFrom,
    '--card-male-to': input.maleTo,
    '--card-male-border': input.maleBorder,
    '--name-female': input.nameFemale,
    '--name-male': input.nameMale,
    '--age-color': input.age,
    '--care-bg': input.careBg,
    '--care-fg': input.careFg,
    // LoginBackdrop 直接用的 brand×transparent（无独立 token 名）
    '--brand-a12': `rgba(${hexToRgbChannels(brand)}, 0.12)`,
    '--brand-a16': `rgba(${hexToRgbChannels(brand)}, 0.16)`,
    '--brand-a18': `rgba(${hexToRgbChannels(brand)}, 0.18)`,
    '--brand-a22': `rgba(${hexToRgbChannels(brand)}, 0.22)`,
    '--brand-a28': `rgba(${hexToRgbChannels(brand)}, 0.28)`,
    '--mix-brand-45-white': mixHex(brand, '#ffffff', 0.45),
    '--mix-brand-50-white': mixHex(brand, '#ffffff', 0.5),
  }
}

/** 色值对齐护理 skins */
export const dashSkins: DashSkin[] = [
  {
    id: 'ocean',
    name: '海蓝',
    swatch: '#18a8e8',
    mode: 'light',
    naive: { primary: '#18a8e8', primaryHover: '#3bb8ee', primaryPressed: '#128fc9' },
    vars: shell({
      primary: '#18a8e8',
      primaryHover: '#3bb8ee',
      primaryPressed: '#128fc9',
      canvas: '#e4edf3',
      chrome: '#ffffff',
      panel: '#ffffff',
      panelBody: '#f3f7fa',
      panelHeader: '#eef4f8',
      border: '#d5e3ec',
      text: '#5d6b76',
      textH: '#2f3b45',
      textMuted: '#8a99a6',
      gridLine: 'rgba(24, 168, 232, 0.12)',
      shadow: '0 8px 20px rgba(24, 39, 75, 0.12)',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#b7e3f2',
      maleTo: '#7ec8de',
      maleBorder: '#5eb4d0',
      nameFemale: '#e23d62',
      nameMale: '#0e8fa3',
      age: '#d08920',
      careBg: '#f5bcbc',
      careFg: '#9b1c1c',
    }),
  },
  {
    id: 'mint',
    name: '薄荷',
    swatch: '#12b886',
    mode: 'light',
    naive: { primary: '#12b886', primaryHover: '#20c997', primaryPressed: '#0ca678' },
    vars: shell({
      primary: '#12b886',
      primaryHover: '#20c997',
      primaryPressed: '#0ca678',
      canvas: '#e6f3ee',
      chrome: '#ffffff',
      panel: '#ffffff',
      panelBody: '#eaf6f1',
      panelHeader: '#e6f3ee',
      border: '#cfe6dc',
      text: '#547064',
      textH: '#2a3b34',
      textMuted: '#7d9489',
      gridLine: 'rgba(18, 184, 134, 0.14)',
      shadow: '0 8px 20px rgba(18, 80, 60, 0.12)',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#b7e8d8',
      maleTo: '#78d0b4',
      maleBorder: '#4fb894',
      nameFemale: '#e23d62',
      nameMale: '#0b8a6e',
      age: '#d08920',
      careBg: '#f5bcbc',
      careFg: '#9b1c1c',
    }),
  },
  {
    id: 'violet',
    name: '紫藤',
    swatch: '#7c6af7',
    mode: 'light',
    naive: { primary: '#7c6af7', primaryHover: '#9486f8', primaryPressed: '#6451e6' },
    vars: shell({
      primary: '#7c6af7',
      primaryHover: '#9486f8',
      primaryPressed: '#6451e6',
      canvas: '#eceaf8',
      chrome: '#ffffff',
      panel: '#ffffff',
      panelBody: '#f1eefb',
      panelHeader: '#eceaf8',
      border: '#ddd8f3',
      text: '#5f5a76',
      textH: '#322f45',
      textMuted: '#8a85a0',
      gridLine: 'rgba(124, 106, 247, 0.14)',
      shadow: '0 8px 20px rgba(70, 50, 140, 0.12)',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#d4cdf8',
      maleTo: '#b0a4f0',
      maleBorder: '#8f80e6',
      nameFemale: '#e23d62',
      nameMale: '#5a48d4',
      age: '#d08920',
      careBg: '#f5bcbc',
      careFg: '#9b1c1c',
    }),
  },
  {
    id: 'coral',
    name: '珊瑚',
    swatch: '#ee6b4d',
    mode: 'light',
    naive: { primary: '#ee6b4d', primaryHover: '#f2856c', primaryPressed: '#d85a3e' },
    vars: shell({
      primary: '#ee6b4d',
      primaryHover: '#f2856c',
      primaryPressed: '#d85a3e',
      canvas: '#f4ebe7',
      chrome: '#ffffff',
      panel: '#ffffff',
      panelBody: '#f7efec',
      panelHeader: '#f4ebe7',
      border: '#ead7d0',
      text: '#6b5d58',
      textH: '#3b322f',
      textMuted: '#9a8a84',
      gridLine: 'rgba(238, 107, 77, 0.14)',
      shadow: '0 8px 20px rgba(90, 40, 30, 0.12)',
      femaleFrom: '#ffc4b4',
      femaleTo: '#ee8f78',
      femaleBorder: '#e07862',
      maleFrom: '#b7e3f2',
      maleTo: '#7ec8de',
      maleBorder: '#5eb4d0',
      nameFemale: '#d32f4e',
      nameMale: '#0e8fa3',
      age: '#d08920',
      careBg: '#f5bcbc',
      careFg: '#9b1c1c',
    }),
  },
  {
    id: 'sunset',
    name: '落日',
    swatch: '#e89a1a',
    mode: 'light',
    naive: { primary: '#e89a1a', primaryHover: '#f0ad3d', primaryPressed: '#c87f0e' },
    vars: shell({
      primary: '#e89a1a',
      primaryHover: '#f0ad3d',
      primaryPressed: '#c87f0e',
      canvas: '#f3eee4',
      chrome: '#ffffff',
      panel: '#ffffff',
      panelBody: '#f6f1e6',
      panelHeader: '#f3eee4',
      border: '#e6dcc8',
      text: '#6b6150',
      textH: '#3b3428',
      textMuted: '#9a8e7a',
      gridLine: 'rgba(232, 154, 26, 0.16)',
      shadow: '0 8px 20px rgba(90, 60, 10, 0.12)',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#b7e3f2',
      maleTo: '#7ec8de',
      maleBorder: '#5eb4d0',
      nameFemale: '#e23d62',
      nameMale: '#0e8fa3',
      age: '#c87f0e',
      careBg: '#f5bcbc',
      careFg: '#9b1c1c',
    }),
  },
  {
    id: 'night',
    name: '夜航',
    swatch: '#1d2a3a',
    mode: 'dark',
    naive: { primary: '#3bb8ee', primaryHover: '#5cc6f2', primaryPressed: '#18a8e8' },
    vars: shell({
      primary: '#3bb8ee',
      primaryHover: '#5cc6f2',
      primaryPressed: '#18a8e8',
      canvas: '#151c26',
      chrome: '#1b2430',
      panel: '#1e2834',
      panelBody: '#151c26',
      panelHeader: '#1b2430',
      border: '#2d3b4c',
      text: '#b0bec8',
      textH: '#e6eef4',
      textMuted: '#8494a1',
      gridLine: 'rgba(59, 184, 238, 0.08)',
      shadow: '0 10px 28px rgba(0, 0, 0, 0.35)',
      femaleFrom: '#7a4450',
      femaleTo: '#5c303c',
      femaleBorder: '#9a5a68',
      maleFrom: '#2d5c70',
      maleTo: '#214858',
      maleBorder: '#3e7a92',
      nameFemale: '#ff8aa0',
      nameMale: '#6ee0ee',
      age: '#f0b429',
      careBg: '#5c303c',
      careFg: '#ff8aa0',
      success: '#63e2b7',
      warning: '#f2c97d',
      error: '#e88080',
      info: '#70c0e8',
      successText: '#63e2b7',
      warningText: '#f2c97d',
      infoText: '#70c0e8',
    }),
  },
]

export const defaultDashSkinId: DashSkinId = 'ocean'

export function skinOf(id: string | null | undefined): DashSkin {
  return dashSkins.find((s) => s.id === id) ?? dashSkins[0]
}

export function applyDashSkin(skin: DashSkin) {
  const root = document.documentElement
  root.dataset.skin = skin.id
  root.dataset.theme = skin.mode
  for (const [key, value] of Object.entries(skin.vars)) {
    root.style.setProperty(key, value)
  }
}

function semanticTone(base: string) {
  return {
    Color: base,
    ColorHover: mixHex(base, '#ffffff', 0.85),
    ColorPressed: mixHex(base, '#000000', 0.85),
    ColorSuppl: base,
  }
}

export function createDashThemeOverrides(skin: DashSkin): GlobalThemeOverrides {
  const { primary, primaryHover, primaryPressed } = skin.naive
  const success = semanticTone(skin.vars['--color-success'])
  const warning = semanticTone(skin.vars['--color-warning'])
  const error = semanticTone(skin.vars['--color-error'])
  const info = semanticTone(skin.vars['--color-info'])
  return {
    common: {
      primaryColor: primary,
      primaryColorHover: primaryHover,
      primaryColorPressed: primaryPressed,
      successColor: success.Color,
      successColorHover: success.ColorHover,
      successColorPressed: success.ColorPressed,
      successColorSuppl: success.ColorSuppl,
      warningColor: warning.Color,
      warningColorHover: warning.ColorHover,
      warningColorPressed: warning.ColorPressed,
      warningColorSuppl: warning.ColorSuppl,
      errorColor: error.Color,
      errorColorHover: error.ColorHover,
      errorColorPressed: error.ColorPressed,
      errorColorSuppl: error.ColorSuppl,
      infoColor: info.Color,
      infoColorHover: info.ColorHover,
      infoColorPressed: info.ColorPressed,
      infoColorSuppl: info.ColorSuppl,
      borderRadius: '6px',
    },
  }
}

/** 非法/未知 id → 默认皮肤（只认现行 skins 列表） */
export function normalizeSkinId(raw: unknown): DashSkinId {
  if (typeof raw === 'string' && dashSkins.some((s) => s.id === raw)) {
    return raw as DashSkinId
  }
  return defaultDashSkinId
}
