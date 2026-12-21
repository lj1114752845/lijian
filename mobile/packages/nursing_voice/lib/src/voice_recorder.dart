import 'dart:io';

import 'package:path_provider/path_provider.dart';
import 'package:record/record.dart';

class VoiceRecording {
  const VoiceRecording({required this.path, required this.durationMs});

  final String path;
  final int durationMs;
}

class VoiceRecorderException implements Exception {
  const VoiceRecorderException(this.message);

  final String message;

  @override
  String toString() => message;
}

/// 只负责短语音 WAV 录制；不碰业务、不保存历史。
class VoiceRecorder {
  final AudioRecorder _recorder = AudioRecorder();
  DateTime? _startedAt;
  String? _path;

  bool get isRecording => _startedAt != null;

  Future<void> _deletePath(String? path) async {
    if (path == null || path.isEmpty) return;
    try {
      await File(path).delete();
    } catch (_) {
      // 临时文件不存在或被系统清理时忽略
    }
  }

  Future<void> start() async {
    if (isRecording) return;
    final allowed = await _recorder.hasPermission();
    if (!allowed) {
      throw const VoiceRecorderException('麦克风权限被拒绝，请在系统设置中允许');
    }
    final dir = await getTemporaryDirectory();
    final path =
        '${dir.path}/nursing_voice_${DateTime.now().microsecondsSinceEpoch}.wav';
    try {
      await _recorder.start(
        const RecordConfig(
          encoder: AudioEncoder.wav,
          sampleRate: 16000,
          numChannels: 1,
          bitRate: 256000,
          autoGain: true,
          echoCancel: true,
          noiseSuppress: true,
        ),
        path: path,
      );
    } catch (e) {
      try {
        await _recorder.cancel();
      } catch (_) {
        // 启动失败后的取消失败不覆盖原始异常
      }
      await _deletePath(path);
      rethrow;
    }
    _path = path;
    _startedAt = DateTime.now();
  }

  Future<VoiceRecording?> stop() async {
    final startedAt = _startedAt;
    if (startedAt == null) return null;
    _startedAt = null;
    final fallback = _path;
    String? path;
    try {
      path = await _recorder.stop() ?? fallback;
    } catch (_) {
      try {
        await _recorder.cancel();
      } catch (_) {
        // 停止失败后的取消失败不覆盖原始异常
      }
      await _deletePath(fallback);
      _path = null;
      rethrow;
    }
    _path = null;
    final durationMs = DateTime.now().difference(startedAt).inMilliseconds;
    if (path == null || path.isEmpty) return null;
    return VoiceRecording(path: path, durationMs: durationMs);
  }

  Future<void> cancel() async {
    _startedAt = null;
    final path = _path;
    _path = null;
    try {
      await _recorder.cancel();
    } finally {
      await _deletePath(path);
    }
  }

  Future<void> dispose() async {
    _startedAt = null;
    final path = _path;
    _path = null;
    try {
      await _recorder.dispose();
    } finally {
      await _deletePath(path);
    }
  }
}
