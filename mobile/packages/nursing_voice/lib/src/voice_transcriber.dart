import 'models.dart';

/// 由宿主注入网络与鉴权；包内不依赖护理 API。
abstract class VoiceTranscriber {
  Future<VoiceAsrResult> transcribe({
    required List<VoiceField> fields,
    required String audioPath,
  });
}
