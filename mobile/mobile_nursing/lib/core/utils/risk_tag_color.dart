import 'package:flutter/material.dart';

/// 与 PC / 大屏一致：元数据 `RISK_TAG.reserved1` 为空或非法时的默认底色。
const Color riskTagFallbackBg = Color(0xFFE74C3C);

/// 合法 `#RGB` / `#RRGGBB` → Color；否则 null。
Color? parseRiskTagHex(String? raw) {
  final v = raw?.trim() ?? '';
  if (v.isEmpty || !v.startsWith('#')) return null;
  final hex = v.substring(1);
  if (hex.length == 3) {
    final r = hex[0], g = hex[1], b = hex[2];
    return parseRiskTagHex('#$r$r$g$g$b$b');
  }
  if (hex.length != 6) return null;
  final n = int.tryParse(hex, radix: 16);
  if (n == null) return null;
  return Color(0xFF000000 | n);
}

/// 按亮度选前景字色，保证短标可读。
Color contrastOn(Color bg) {
  return bg.computeLuminance() > 0.45 ? const Color(0xFF1F2937) : Colors.white;
}

/// name / code（及大写）→ 背景色；查不到用 [riskTagFallbackBg]。
class RiskTagColorMap {
  RiskTagColorMap(this._byKey);

  final Map<String, Color> _byKey;

  static RiskTagColorMap fromMetadata(Iterable<({String code, String name, String? reserved1})> rows) {
    final map = <String, Color>{};
    void put(String key, Color bg) {
      final k = key.trim();
      if (k.isEmpty) return;
      map[k] = bg;
      map[k.toUpperCase()] = bg;
    }

    for (final row in rows) {
      final bg = parseRiskTagHex(row.reserved1);
      if (bg == null) continue;
      put(row.code, bg);
      put(row.name, bg);
    }
    return RiskTagColorMap(map);
  }

  Color bgOf(String tag) {
    final key = tag.trim();
    if (key.isEmpty) return riskTagFallbackBg;
    return _byKey[key] ?? _byKey[key.toUpperCase()] ?? riskTagFallbackBg;
  }

  Color fgOf(String tag) => contrastOn(bgOf(tag));
}
