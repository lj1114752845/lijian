import 'package:audioplayers/audioplayers.dart';
import 'package:flutter/foundation.dart';

/// 护理新消息专用通知音（与 PC `notice.wav` 同源）。
/// 短时多条通知只响一次，避免连响。
class NoticeSound {
  NoticeSound._();

  static final AudioPlayer _player = AudioPlayer();
  static DateTime? _lastPlayAt;

  /// 冷却：窗口内再次 [play] 直接跳过（首条立刻响）。
  static const Duration cooldown = Duration(milliseconds: 2500);

  static Future<void> warm() async {
    try {
      await _player.setReleaseMode(ReleaseMode.stop);
      await _player.setVolume(0.3);
    } catch (e, st) {
      debugPrint('NoticeSound.warm failed: $e\n$st');
    }
  }

  static Future<void> play() async {
    final now = DateTime.now();
    final last = _lastPlayAt;
    if (last != null && now.difference(last) < cooldown) return;
    _lastPlayAt = now;
    try {
      await _player.stop();
      await _player.play(AssetSource('sounds/notice.wav'), volume: 0.3);
    } catch (e, st) {
      debugPrint('NoticeSound.play failed: $e\n$st');
    }
  }
}
