import 'dart:io' show Platform;

import 'package:flutter/foundation.dart' show kDebugMode;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';

/// 服务根地址（不含 /api）按构建模式区分：
/// - 开发模式（debug / flutter run）→ Android 模拟器默认指向宿主机（10.0.2.2）；
/// - 正式打包（release / profile）→ 默认空，需在登录页配置或构建时注入。
/// 可用 --dart-define=API_BASE 显式覆盖（优先级最高）。
/// 用户保存过的地址（登录页长按「登录」改服务器设置）优先于本默认值。
const _apiBaseOverride = String.fromEnvironment('API_BASE');
const defaultApiBase = _apiBaseOverride != ''
    ? _apiBaseOverride
    : (kDebugMode ? 'http://10.0.2.2:8080' : '');

/// 渠道头唯一来源：主 Dio / refresh / SSE 统一引用，避免改一处漏两处。
/// 缺此头服务端按 Cookie 端处理，会把 JSON Token 掏空。
const appClientChannel = 'APP';

Map<String, String> appChannelHeaders() => {
      'X-Client-Channel': appClientChannel,
      'X-Client-Platform': Platform.operatingSystem,
    };

String resolveApiBase() {
  final saved = AppPrefs.instance.getString(AppPrefs.apiBaseKey)?.trim();
  if (saved != null && saved.isNotEmpty) return normalizeApiBase(saved);
  return defaultApiBase;
}

String normalizeApiBase(String raw) => raw.trim().replaceAll(RegExp(r'/+$'), '');

/// 从扫码原文解析服务器根地址；非法则返回 null。
String? parseServerUrlCandidate(String? raw) {
  if (raw == null) return null;
  var t = raw.trim();
  if (t.isEmpty) return null;
  // 二维码偶发带空白/换行
  t = t.split(RegExp(r'\s+')).first.trim();
  if (!t.startsWith('http://') && !t.startsWith('https://')) {
    // host:port → 默认 http
    if (RegExp(r'^[\w.-]+:\d{2,5}$').hasMatch(t)) {
      t = 'http://$t';
    } else {
      return null;
    }
  }
  final uri = Uri.tryParse(t);
  if (uri == null || uri.host.isEmpty) return null;
  return normalizeApiBase(t);
}

/// 当前 API 基址；变更后 Dio 会随 `dioProvider` 重建。
final apiBaseProvider = StateProvider<String>((ref) => resolveApiBase());

Future<void> persistApiBase(WidgetRef ref, String raw) async {
  final v = normalizeApiBase(raw);
  if (v.isEmpty) return;
  await AppPrefs.instance.setString(AppPrefs.apiBaseKey, v);
  ref.read(apiBaseProvider.notifier).state = v;
}
