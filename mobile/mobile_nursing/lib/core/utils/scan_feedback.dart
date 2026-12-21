import 'package:flutter/services.dart';

/// 扫码成功/失败震动反馈（PDA 上优先走原生 Vibrator）。
class ScanFeedback {
  ScanFeedback._();

  static const _channel = MethodChannel('mobile/mobile_nursing/scan_feedback');

  static Future<void> success() => _buzz(90);

  static Future<void> fail() => _buzz(140);

  static Future<void> _buzz(int ms) async {
    try {
      await _channel.invokeMethod<void>('vibrate', {'ms': ms});
    } catch (_) {
      try {
        await HapticFeedback.heavyImpact();
      } catch (_) {}
    }
  }
}
