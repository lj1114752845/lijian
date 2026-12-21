import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:nursing_voice/nursing_voice.dart';

final voiceTranscriberProvider = Provider<VoiceTranscriber>((ref) {
  return ApiVoiceTranscriber(ref.watch(apiClientProvider));
});

/// 只做 ASR HTTP 适配；录音、核对、回填在 nursing_voice / 各业务入口。
class ApiVoiceTranscriber implements VoiceTranscriber {
  ApiVoiceTranscriber(this._api);

  final ApiClient _api;

  @override
  Future<VoiceAsrResult> transcribe({
    required List<VoiceField> fields,
    required String audioPath,
  }) async {
    final form = FormData();
    form.files.add(
      MapEntry(
        'audio',
        await MultipartFile.fromFile(audioPath, filename: 'voice.wav'),
      ),
    );
    form.fields.add(
      MapEntry(
        'fields',
        jsonEncode(fields.map((field) => field.toAsrJson()).toList()),
      ),
    );
    final data = await _api.upload<Map<String, dynamic>>(
      '/asr/transcribe',
      formData: form,
      parse: (raw) => Map<String, dynamic>.from(raw as Map),
    );
    return VoiceAsrResult.fromJson(data);
  }
}
