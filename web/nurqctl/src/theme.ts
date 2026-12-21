import type { GlobalThemeOverrides } from 'naive-ui'
import { HOST_COLOR_MIXES, mixHex, withChrome108ColorVars } from '../../chrome108Color'
import type { Density } from './types/viewport'

/** 业务色必须走皮肤 token，禁止在组件里写死品牌色。 */
export type SkinId = 'ocean' | 'mint' | 'violet' | 'coral' | 'sunset' | 'night'

export interface SkinDef {
  id: SkinId
  name: string
  swatch: string
  mode: 'light' | 'dark'
  naive: {
    primary: string
    primaryHover: string
    primaryPressed: string
  }
  vars: Record<string, string>
}

function tokens(input: {
  primary: string
  primaryHover: string
  primaryPressed: string
  page: string
  pageGlow: string
  surface: string
  header: string
  footer: string
  border: string
  text: string
  textSecondary: string
  textMuted: string
  siderFrom: string
  siderTo: string
  siderText: string
  brand: string
  brandStrong: string
  femaleFrom: string
  femaleTo: string
  femaleBorder: string
  maleFrom: string
  maleTo: string
  maleBorder: string
  nameFemale: string
  nameMale: string
  hoverBg: string
  actionBg: string
  shadow: string
  age: string
  genderIcon: string
  success?: string
  warning?: string
  error?: string
  info?: string
  successText?: string
  warningText?: string
  infoText?: string
}): SkinDef['vars'] {
  return withChrome108ColorVars(
    {
      '--color-primary': input.primary,
      '--color-primary-hover': input.primaryHover,
      '--color-primary-pressed': input.primaryPressed,
      '--color-page': input.page,
      '--color-page-glow': input.pageGlow,
      '--color-surface': input.surface,
      '--color-header': input.header,
      '--color-footer': input.footer,
      '--color-border': input.border,
      '--color-text': input.text,
      '--color-text-secondary': input.textSecondary,
      '--color-text-muted': input.textMuted,
      '--sider-from': input.siderFrom,
      '--sider-to': input.siderTo,
      '--sider-text': input.siderText,
      '--brand': input.brand,
      '--brand-strong': input.brandStrong,
      '--card-female-from': input.femaleFrom,
      '--card-female-to': input.femaleTo,
      '--card-female-border': input.femaleBorder,
      '--card-male-from': input.maleFrom,
      '--card-male-to': input.maleTo,
      '--card-male-border': input.maleBorder,
      '--name-female': input.nameFemale,
      '--name-male': input.nameMale,
      '--card-hover-bg': input.hoverBg,
      '--card-action-bg': input.actionBg,
      '--card-shadow': input.shadow,
      '--age-color': input.age,
      '--gender-icon': input.genderIcon,
      '--color-success': input.success ?? '#18a058',
      '--color-warning': input.warning ?? '#f0a020',
      '--color-error': input.error ?? '#d03050',
      '--color-info': input.info ?? '#2080f0',
      '--color-success-text': input.successText ?? '#237804',
      '--color-warning-text': input.warningText ?? '#b45309',
      '--color-info-text': input.infoText ?? '#1971c2',
      '--color-on-primary': '#ffffff',
    },
    HOST_COLOR_MIXES,
  )
}

export const skins: SkinDef[] = [
  {
    id: 'ocean',
    name: '海蓝',
    swatch: '#18a8e8',
    mode: 'light',
    naive: { primary: '#18a8e8', primaryHover: '#3bb8ee', primaryPressed: '#128fc9' },
    vars: tokens({
      primary: '#18a8e8',
      primaryHover: '#3bb8ee',
      primaryPressed: '#128fc9',
      page: '#e4edf3',
      pageGlow: 'rgba(24, 168, 232, 0.12)',
      surface: '#ffffff',
      header: '#ffffff',
      footer: '#ffffff',
      border: '#d5e3ec',
      text: '#2f3b45',
      textSecondary: '#5d6b76',
      textMuted: '#8a99a6',
      siderFrom: '#1bb8ee',
      siderTo: '#1299d4',
      siderText: '#ffffff',
      brand: '#18a8e8',
      brandStrong: '#128fc9',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#b7e3f2',
      maleTo: '#7ec8de',
      maleBorder: '#5eb4d0',
      nameFemale: '#e23d62',
      nameMale: '#0e8fa3',
      hoverBg: '#ffffff',
      actionBg: '#eef4f8',
      shadow: 'rgba(24, 39, 75, 0.12)',
      age: '#d08920',
      genderIcon: '#2a9fd4',
    }),
  },
  {
    id: 'mint',
    name: '薄荷',
    swatch: '#12b886',
    mode: 'light',
    naive: { primary: '#12b886', primaryHover: '#20c997', primaryPressed: '#0ca678' },
    vars: tokens({
      primary: '#12b886',
      primaryHover: '#20c997',
      primaryPressed: '#0ca678',
      page: '#e6f3ee',
      pageGlow: 'rgba(18, 184, 134, 0.14)',
      surface: '#ffffff',
      header: '#ffffff',
      footer: '#ffffff',
      border: '#cfe6dc',
      text: '#2a3b34',
      textSecondary: '#547064',
      textMuted: '#7d9489',
      siderFrom: '#1ac99a',
      siderTo: '#0ea37a',
      siderText: '#ffffff',
      brand: '#12b886',
      brandStrong: '#0ca678',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#b7e8d8',
      maleTo: '#78d0b4',
      maleBorder: '#4fb894',
      nameFemale: '#e23d62',
      nameMale: '#0b8a6e',
      hoverBg: '#ffffff',
      actionBg: '#eaf6f1',
      shadow: 'rgba(18, 80, 60, 0.12)',
      age: '#d08920',
      genderIcon: '#12b886',
    }),
  },
  {
    id: 'violet',
    name: '紫藤',
    swatch: '#7c6af7',
    mode: 'light',
    naive: { primary: '#7c6af7', primaryHover: '#9486f8', primaryPressed: '#6451e6' },
    vars: tokens({
      primary: '#7c6af7',
      primaryHover: '#9486f8',
      primaryPressed: '#6451e6',
      page: '#eceaf8',
      pageGlow: 'rgba(124, 106, 247, 0.14)',
      surface: '#ffffff',
      header: '#ffffff',
      footer: '#ffffff',
      border: '#ddd8f3',
      text: '#322f45',
      textSecondary: '#5f5a76',
      textMuted: '#8a85a0',
      siderFrom: '#8b7bf8',
      siderTo: '#6a56e4',
      siderText: '#ffffff',
      brand: '#7c6af7',
      brandStrong: '#6451e6',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#d4cdf8',
      maleTo: '#b0a4f0',
      maleBorder: '#8f80e6',
      nameFemale: '#e23d62',
      nameMale: '#5a48d4',
      hoverBg: '#ffffff',
      actionBg: '#f1eefb',
      shadow: 'rgba(70, 50, 140, 0.12)',
      age: '#d08920',
      genderIcon: '#7c6af7',
    }),
  },
  {
    id: 'coral',
    name: '珊瑚',
    swatch: '#ee6b4d',
    mode: 'light',
    naive: { primary: '#ee6b4d', primaryHover: '#f2856c', primaryPressed: '#d85a3e' },
    vars: tokens({
      primary: '#ee6b4d',
      primaryHover: '#f2856c',
      primaryPressed: '#d85a3e',
      page: '#f4ebe7',
      pageGlow: 'rgba(238, 107, 77, 0.14)',
      surface: '#ffffff',
      header: '#ffffff',
      footer: '#ffffff',
      border: '#ead7d0',
      text: '#3b322f',
      textSecondary: '#6b5d58',
      textMuted: '#9a8a84',
      siderFrom: '#f07b5f',
      siderTo: '#d85a3e',
      siderText: '#ffffff',
      brand: '#ee6b4d',
      brandStrong: '#d85a3e',
      femaleFrom: '#ffc4b4',
      femaleTo: '#ee8f78',
      femaleBorder: '#e07862',
      maleFrom: '#b7e3f2',
      maleTo: '#7ec8de',
      maleBorder: '#5eb4d0',
      nameFemale: '#d32f4e',
      nameMale: '#0e8fa3',
      hoverBg: '#ffffff',
      actionBg: '#f7efec',
      shadow: 'rgba(90, 40, 30, 0.12)',
      age: '#d08920',
      genderIcon: '#ee6b4d',
    }),
  },
  {
    id: 'sunset',
    name: '落日',
    swatch: '#e89a1a',
    mode: 'light',
    naive: { primary: '#e89a1a', primaryHover: '#f0ad3d', primaryPressed: '#c87f0e' },
    vars: tokens({
      primary: '#e89a1a',
      primaryHover: '#f0ad3d',
      primaryPressed: '#c87f0e',
      page: '#f3eee4',
      pageGlow: 'rgba(232, 154, 26, 0.16)',
      surface: '#ffffff',
      header: '#ffffff',
      footer: '#ffffff',
      border: '#e6dcc8',
      text: '#3b3428',
      textSecondary: '#6b6150',
      textMuted: '#9a8e7a',
      siderFrom: '#f0ad3d',
      siderTo: '#d48912',
      siderText: '#ffffff',
      brand: '#e89a1a',
      brandStrong: '#c87f0e',
      femaleFrom: '#ffcfc4',
      femaleTo: '#f09a8c',
      femaleBorder: '#e8897c',
      maleFrom: '#b7e3f2',
      maleTo: '#7ec8de',
      maleBorder: '#5eb4d0',
      nameFemale: '#e23d62',
      nameMale: '#0e8fa3',
      hoverBg: '#ffffff',
      actionBg: '#f6f1e6',
      shadow: 'rgba(90, 60, 10, 0.12)',
      age: '#c87f0e',
      genderIcon: '#e89a1a',
    }),
  },
  {
    id: 'night',
    name: '夜航',
    swatch: '#1d2a3a',
    mode: 'dark',
    naive: { primary: '#3bb8ee', primaryHover: '#5cc6f2', primaryPressed: '#18a8e8' },
    vars: tokens({
      primary: '#3bb8ee',
      primaryHover: '#5cc6f2',
      primaryPressed: '#18a8e8',
      page: '#151c26',
      pageGlow: 'rgba(59, 184, 238, 0.08)',
      surface: '#1e2834',
      header: '#1b2430',
      footer: '#1b2430',
      border: '#2d3b4c',
      text: '#e6eef4',
      textSecondary: '#b0bec8',
      textMuted: '#8494a1',
      // 侧栏跟暗色壳层走炭灰，不再用海蓝渐变抢戏
      siderFrom: '#1c2532',
      siderTo: '#141b24',
      siderText: '#d7e2ea',
      brand: '#3bb8ee',
      brandStrong: '#7fd4f4',
      femaleFrom: '#7a4450',
      femaleTo: '#5c303c',
      femaleBorder: '#9a5a68',
      maleFrom: '#2d5c70',
      maleTo: '#214858',
      maleBorder: '#3e7a92',
      nameFemale: '#ff8aa0',
      nameMale: '#6ee0ee',
      hoverBg: '#243140',
      actionBg: '#2c3b4c',
      shadow: 'rgba(0, 0, 0, 0.35)',
      age: '#f0b429',
      genderIcon: '#6ec8ee',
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

export const defaultSkinId: SkinId = 'ocean'

export function skinOf(id: string | null | undefined): SkinDef {
  return skins.find((item) => item.id === id) ?? skins[0]
}

export function applySkinVars(skin: SkinDef) {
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

export function createThemeOverrides(density: Density, skin: SkinDef): GlobalThemeOverrides {
  const compact = density === 'hd'
  const roomy = density === 'qhd'
  const { primary, primaryHover, primaryPressed } = skin.naive
  const darkSider = skin.mode === 'dark'
  const success = semanticTone(skin.vars['--color-success'])
  const warning = semanticTone(skin.vars['--color-warning'])
  const error = semanticTone(skin.vars['--color-error'])
  const info = semanticTone(skin.vars['--color-info'])

  // 侧栏选中（展开/收起同一套）：白底 + 主色字/图标（主题原风格）
  const menuShared = {
    color: 'transparent',
    itemTextColor: darkSider ? 'rgba(215,226,234,0.88)' : 'rgba(255,255,255,0.95)',
    itemIconColor: darkSider ? 'rgba(215,226,234,0.88)' : 'rgba(255,255,255,0.95)',
    itemTextColorHover: '#fff',
    itemIconColorHover: '#fff',
    itemColorHover: 'rgba(255,255,255,0.16)',
    itemTextColorActive: primary,
    itemIconColorActive: primary,
    itemColorActive: '#fff',
    itemTextColorActiveHover: primary,
    itemIconColorActiveHover: primary,
    itemColorActiveHover: '#fff',
    arrowColor: darkSider ? 'rgba(215,226,234,0.75)' : '#fff',
    itemTextColorChildActive: primary,
    itemTextColorChildActiveHover: primary,
    itemIconColorChildActive: primary,
    itemIconColorChildActiveHover: primary,
    itemColorChildActive: '#fff',
    itemColorChildActiveHover: '#fff',
    arrowColorChildActive: primary,
    arrowColorChildActiveHover: primary,
  } as const

  return {
    common: {
      primaryColor: primary,
      primaryColorHover: primaryHover,
      primaryColorPressed: primaryPressed,
      primaryColorSuppl: primary,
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
      borderRadius: roomy ? '12px' : compact ? '8px' : '10px',
      fontSize: compact ? '13px' : roomy ? '16px' : '15px',
      fontFamily: 'v-sans, system-ui, "PingFang SC", "Microsoft YaHei", sans-serif',
    },
    Layout: {
      headerColor: skin.vars['--color-header'],
      headerBorderColor: skin.vars['--color-border'],
      siderColor: skin.vars['--sider-from'],
      footerColor: skin.vars['--color-footer'],
      footerBorderColor: skin.vars['--color-border'],
    },
    Menu: {
      ...menuShared,
      itemHeight: compact ? '38px' : roomy ? '48px' : '44px',
    },
    Button: {
      heightMedium: roomy ? '40px' : '36px',
      fontSizeMedium: roomy ? '15px' : '14px',
      heightSmall: '30px',
      fontSizeSmall: '13px',
    },
    Input: {
      heightMedium: roomy ? '40px' : '36px',
      fontSizeMedium: '14px',
      heightSmall: '30px',
    },
    InternalSelection: {
      heightMedium: roomy ? '40px' : '36px',
      fontSizeMedium: '14px',
      heightSmall: '30px',
    },
    Tag: {
      heightSmall: compact ? '18px' : '22px',
      fontSizeSmall: '12px',
    },
  }
}
