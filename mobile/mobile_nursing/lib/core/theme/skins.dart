/// 对齐 PC web/nursing/src/theme.ts 六套皮肤。
enum SkinId { ocean, mint, violet, coral, sunset, night }

class AppSkin {
  const AppSkin({
    required this.id,
    required this.name,
    required this.swatch,
    required this.isDark,
    required this.primary,
    required this.primaryHover,
    required this.primaryPressed,
    required this.page,
    required this.surface,
    required this.header,
    required this.border,
    required this.text,
    required this.textSecondary,
    required this.textMuted,
    required this.brand,
    required this.nameFemale,
    required this.nameMale,
    required this.actionBg,
    required this.age,
    required this.success,
    required this.warning,
    required this.error,
    required this.info,
  });

  final SkinId id;
  final String name;
  final int swatch;
  final bool isDark;
  final int primary;
  final int primaryHover;
  final int primaryPressed;
  final int page;
  final int surface;
  final int header;
  final int border;
  final int text;
  final int textSecondary;
  final int textMuted;
  final int brand;
  final int nameFemale;
  final int nameMale;
  final int actionBg;
  final int age;
  final int success;
  final int warning;
  final int error;
  final int info;
}

const defaultSkinId = SkinId.ocean;

final skins = <AppSkin>[
  AppSkin(
    id: SkinId.ocean,
    name: '海蓝',
    swatch: 0xFF18A8E8,
    isDark: false,
    primary: 0xFF18A8E8,
    primaryHover: 0xFF3BB8EE,
    primaryPressed: 0xFF128FC9,
    page: 0xFFE4EDF3,
    surface: 0xFFFFFFFF,
    header: 0xFFFFFFFF,
    border: 0xFFD5E3EC,
    text: 0xFF2F3B45,
    textSecondary: 0xFF5D6B76,
    textMuted: 0xFF8A99A6,
    brand: 0xFF18A8E8,
    nameFemale: 0xFFE23D62,
    nameMale: 0xFF0E8FA3,
    actionBg: 0xFFEEF4F8,
    age: 0xFFD08920,
    success: 0xFF18A058,
    warning: 0xFFF0A020,
    error: 0xFFD03050,
    info: 0xFF2080F0,
  ),
  AppSkin(
    id: SkinId.mint,
    name: '薄荷',
    swatch: 0xFF12B886,
    isDark: false,
    primary: 0xFF12B886,
    primaryHover: 0xFF20C997,
    primaryPressed: 0xFF0CA678,
    page: 0xFFE6F3EE,
    surface: 0xFFFFFFFF,
    header: 0xFFFFFFFF,
    border: 0xFFCFE6DC,
    text: 0xFF2A3B34,
    textSecondary: 0xFF547064,
    textMuted: 0xFF7D9489,
    brand: 0xFF12B886,
    nameFemale: 0xFFE23D62,
    nameMale: 0xFF0B8A6E,
    actionBg: 0xFFEAF6F1,
    age: 0xFFD08920,
    success: 0xFF18A058,
    warning: 0xFFF0A020,
    error: 0xFFD03050,
    info: 0xFF2080F0,
  ),
  AppSkin(
    id: SkinId.violet,
    name: '紫藤',
    swatch: 0xFF7C6AF7,
    isDark: false,
    primary: 0xFF7C6AF7,
    primaryHover: 0xFF9486F8,
    primaryPressed: 0xFF6451E6,
    page: 0xFFECEAF8,
    surface: 0xFFFFFFFF,
    header: 0xFFFFFFFF,
    border: 0xFFDDD8F3,
    text: 0xFF322F45,
    textSecondary: 0xFF5F5A76,
    textMuted: 0xFF8A85A0,
    brand: 0xFF7C6AF7,
    nameFemale: 0xFFE23D62,
    nameMale: 0xFF5A48D4,
    actionBg: 0xFFF1EEFB,
    age: 0xFFD08920,
    success: 0xFF18A058,
    warning: 0xFFF0A020,
    error: 0xFFD03050,
    info: 0xFF2080F0,
  ),
  AppSkin(
    id: SkinId.coral,
    name: '珊瑚',
    swatch: 0xFFEE6B4D,
    isDark: false,
    primary: 0xFFEE6B4D,
    primaryHover: 0xFFF2856C,
    primaryPressed: 0xFFD85A3E,
    page: 0xFFF4EBE7,
    surface: 0xFFFFFFFF,
    header: 0xFFFFFFFF,
    border: 0xFFEAD7D0,
    text: 0xFF3B322F,
    textSecondary: 0xFF6B5D58,
    textMuted: 0xFF9A8A84,
    brand: 0xFFEE6B4D,
    nameFemale: 0xFFD32F4E,
    nameMale: 0xFF0E8FA3,
    actionBg: 0xFFF7EFEC,
    age: 0xFFD08920,
    success: 0xFF18A058,
    warning: 0xFFF0A020,
    error: 0xFFD03050,
    info: 0xFF2080F0,
  ),
  AppSkin(
    id: SkinId.sunset,
    name: '落日',
    swatch: 0xFFE89A1A,
    isDark: false,
    primary: 0xFFE89A1A,
    primaryHover: 0xFFF0AD3D,
    primaryPressed: 0xFFC87F0E,
    page: 0xFFF3EEE4,
    surface: 0xFFFFFFFF,
    header: 0xFFFFFFFF,
    border: 0xFFE6DCC8,
    text: 0xFF3B3428,
    textSecondary: 0xFF6B6150,
    textMuted: 0xFF9A8E7A,
    brand: 0xFFE89A1A,
    nameFemale: 0xFFE23D62,
    nameMale: 0xFF0E8FA3,
    actionBg: 0xFFF6F1E6,
    age: 0xFFC87F0E,
    success: 0xFF18A058,
    warning: 0xFFF0A020,
    error: 0xFFD03050,
    info: 0xFF2080F0,
  ),
  AppSkin(
    id: SkinId.night,
    name: '夜航',
    swatch: 0xFF1D2A3A,
    isDark: true,
    primary: 0xFF3BB8EE,
    primaryHover: 0xFF5CC6F2,
    primaryPressed: 0xFF18A8E8,
    page: 0xFF151C26,
    surface: 0xFF1E2834,
    header: 0xFF1B2430,
    border: 0xFF2D3B4C,
    text: 0xFFE6EEF4,
    textSecondary: 0xFFB0BEC8,
    textMuted: 0xFF8494A1,
    brand: 0xFF3BB8EE,
    nameFemale: 0xFFFF8AA0,
    nameMale: 0xFF6EE0EE,
    actionBg: 0xFF2C3B4C,
    age: 0xFFF0B429,
    success: 0xFF63E2B7,
    warning: 0xFFF2C97D,
    error: 0xFFE88080,
    info: 0xFF70C0E8,
  ),
];

AppSkin skinOf(SkinId id) =>
    skins.firstWhere((s) => s.id == id, orElse: () => skins.first);

SkinId skinIdFromString(String? raw) {
  for (final s in skins) {
    if (s.id.name == raw) return s.id;
  }
  return defaultSkinId;
}
