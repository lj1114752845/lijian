/// 把头像字段解析为可加载 URL（相对 `/uploads/...` 拼到 API 根）。
String? resolveAvatarUrl(String? avatar, String apiBase) {
  final v = avatar?.trim();
  if (v == null || v.isEmpty) return null;
  if (v.startsWith('data:')) return v;
  if (v.startsWith('http://') || v.startsWith('https://')) return v;
  if (v.startsWith('/')) {
    final base = apiBase.trim().replaceAll(RegExp(r'/+$'), '');
    return '$base$v';
  }
  return v;
}
