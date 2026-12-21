import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// DEV 扫码注入（类比 PC `window.__sheetTest`）。
///
/// - **不是跳过校验**：仍走与真机扫码相同的 expected 比对；错码仍拦截。
/// - 仅 [kDebugMode] 生效；Release 无 MethodChannel、无绑定。
///
/// AI / 联调：
/// 1. 扫码页点「注入本步期望码」（Semantics: `scan_test_inject`）
/// 2. 或 ADB：
///    `adb shell am broadcast -a com.lj.mobile_nursing.DEBUG_SCAN --ez useExpected true --ez confirm true`
///    `adb shell am broadcast -a com.lj.mobile_nursing.DEBUG_SCAN --es value '错码' --ez confirm false`
typedef ScanTestInjectHandler = Future<Map<String, Object?>> Function({
  String? value,
  bool useExpected,
  bool confirm,
});

class ScanTestHook {
  ScanTestHook._();

  static const channelName = 'mobile/mobile_nursing/scan_test';
  static const broadcastAction = 'com.lj.mobile_nursing.DEBUG_SCAN';

  static ScanTestInjectHandler? _handler;
  static bool _channelReady = false;

  /// 扫码页 mount 时绑定；dispose 时解绑。
  static void bind(ScanTestInjectHandler handler) {
    if (!kDebugMode) return;
    _handler = handler;
    _ensureChannel();
  }

  static void unbind(ScanTestInjectHandler handler) {
    if (!kDebugMode) return;
    if (identical(_handler, handler)) _handler = null;
  }

  static bool get isBound => kDebugMode && _handler != null;

  /// Dart 侧直接注入（单测 / 调试面板）。
  static Future<Map<String, Object?>> inject({
    String? value,
    bool useExpected = false,
    bool confirm = true,
  }) async {
    if (!kDebugMode) {
      return {'ok': false, 'error': '仅 debug 可用'};
    }
    final h = _handler;
    if (h == null) {
      return {'ok': false, 'error': '未打开扫码页'};
    }
    return h(value: value, useExpected: useExpected, confirm: confirm);
  }

  static void _ensureChannel() {
    if (_channelReady) return;
    _channelReady = true;
    const ch = MethodChannel(channelName);
    ch.setMethodCallHandler((call) async {
      if (call.method != 'inject') {
        throw PlatformException(code: 'unsupported', message: call.method);
      }
      final args = call.arguments;
      String? value;
      var useExpected = false;
      var confirm = true;
      if (args is Map) {
        value = args['value']?.toString();
        useExpected = args['useExpected'] == true || args['useExpected'] == 'true';
        final c = args['confirm'];
        if (c == false || c == 'false') confirm = false;
      }
      return inject(value: value, useExpected: useExpected, confirm: confirm);
    });
  }
}
