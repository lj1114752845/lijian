import 'dart:convert';

/// 证据 config / data JSON：空串与非法 JSON 返回 null。
Map<String, dynamic>? parseEvidenceJson(String? raw) {
  final t = (raw ?? '').trim();
  if (t.isEmpty) return null;
  try {
    final v = jsonDecode(t);
    return v is Map ? v.cast<String, dynamic>() : null;
  } catch (_) {
    return null;
  }
}
