import 'package:flutter/material.dart';
import 'package:mobile_nursing/core/utils/risk_tag_color.dart';

/// 与床卡护理级别默认色一致；元数据 reserved1 有合法色值时覆盖。
const Map<String, Color> _nurseLevelDefaultBg = {
  'SPECIAL': Color(0xFFF5BCBC),
  'I': Color(0xFFF7D0D0),
  'II': Color(0xFFF5E0B8),
  'III': Color(0xFFD4EBDA),
};

const Map<String, Color> _nurseLevelDefaultFg = {
  'SPECIAL': Color(0xFF9B1C1C),
  'I': Color(0xFF8B2A2A),
  'II': Color(0xFF7A4A12),
  'III': Color(0xFF2F5F3A),
};

const _canonical = {'SPECIAL', 'I', 'II', 'III'};

/// 只认现行码 SPECIAL|I|II|III。HIS 杂码须在 his-adapter 转换。
String? normalizeNurseLevelCode(String? raw) {
  final s = (raw ?? '').trim().toUpperCase();
  if (s.isEmpty) return null;
  return _canonical.contains(s) ? s : null;
}

class NurseLevelStyle {
  const NurseLevelStyle({required this.code, required this.name, required this.bg, required this.fg});

  final String code;
  final String name;
  final Color bg;
  final Color fg;
}

/// 启用中的 NURSE_LEVEL：按现行 code 解析展示名与底色。
class NurseLevelMap {
  NurseLevelMap(this._byCode);

  final Map<String, NurseLevelStyle> _byCode;

  static NurseLevelMap fromMetadata(Iterable<({String code, String name, String? reserved1})> rows) {
    final map = <String, NurseLevelStyle>{};
    for (final row in rows) {
      final code = row.code.trim();
      if (code.isEmpty) continue;
      final canon = normalizeNurseLevelCode(code) ?? code.toUpperCase();
      final customBg = parseRiskTagHex(row.reserved1);
      final bg = customBg ?? _nurseLevelDefaultBg[canon] ?? const Color(0xFFE8F4FC);
      final fg = customBg != null
          ? contrastOn(customBg)
          : (_nurseLevelDefaultFg[canon] ?? const Color(0xFF128FC9));
      map[canon] = NurseLevelStyle(
        code: canon,
        name: row.name.trim().isEmpty ? canon : row.name.trim(),
        bg: bg,
        fg: fg,
      );
    }
    return NurseLevelMap(map);
  }

  /// 优先 careLevelCode（现行码）；名称仅用于元数据匹配展示，不做 HIS 别名猜测。
  NurseLevelStyle? resolve({String? careLevelCode, String? careLevel}) {
    final byCode = normalizeNurseLevelCode(careLevelCode);
    if (byCode != null) {
      final hit = _byCode[byCode];
      if (hit != null) return hit;
    }
    final name = (careLevel ?? '').trim();
    if (name.isEmpty) return null;
    for (final s in _byCode.values) {
      if (s.name == name) return s;
    }
    return null;
  }
}
