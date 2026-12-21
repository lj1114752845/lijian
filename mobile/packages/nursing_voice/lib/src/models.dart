enum VoiceFieldType { number, text }

class VoiceField {
  const VoiceField({
    required this.code,
    required this.caption,
    required this.key,
    required this.type,
    this.min,
    this.max,
  });

  final String code;
  final String caption;
  final String key;
  final VoiceFieldType type;
  final num? min;
  final num? max;

  Map<String, dynamic> toAsrJson() => {
    'key': key,
    'type': type.name,
    if (min != null) 'min': min,
    if (max != null) 'max': max,
  };
}

class VoiceAsrResult {
  const VoiceAsrResult({
    required this.text,
    required this.values,
    required this.outOfRange,
    required this.missing,
    this.costMs = 0,
    this.audioMs = 0,
  });

  final String text;
  final Map<String, dynamic> values;
  final Set<String> outOfRange;
  final Set<String> missing;
  final int costMs;
  final int audioMs;

  factory VoiceAsrResult.fromJson(Map<String, dynamic> json) {
    final rawValues = json['values'];
    final values = <String, dynamic>{};
    if (rawValues is Map) {
      for (final entry in rawValues.entries) {
        values[entry.key.toString()] = entry.value;
      }
    }
    Set<String> strings(Object? raw) => raw is List
        ? raw.map((e) => e.toString()).where((e) => e.isNotEmpty).toSet()
        : <String>{};
    int integer(Object? raw) =>
        raw is num ? raw.toInt() : int.tryParse('$raw') ?? 0;
    return VoiceAsrResult(
      text: (json['text'] ?? '').toString(),
      values: values,
      outOfRange: strings(json['outOfRange']),
      missing: strings(json['missing']),
      costMs: integer(json['costMs']),
      audioMs: integer(json['audioMs']),
    );
  }
}

class VoiceReviewRow {
  const VoiceReviewRow({
    required this.field,
    required this.value,
    this.missing = false,
    this.outOfRange = false,
  });

  final VoiceField field;
  final String value;
  final bool missing;
  final bool outOfRange;

  String get code => field.code;
  String get caption => field.caption;
}

/// 二轮识别：本轮有值则覆盖，本轮缺省保留上一轮/手填值。
List<VoiceReviewRow> mergeVoiceRows(
  List<VoiceField> fields,
  VoiceAsrResult result,
  Map<String, String> previous,
) {
  final missing = result.missing;
  final outOfRange = result.outOfRange;
  return [
    for (final field in fields)
      () {
        final raw = result.values[field.key];
        final recognized = raw == null ? '' : raw.toString().trim();
        final value = recognized.isNotEmpty
            ? recognized
            : (previous[field.code] ?? '');
        return VoiceReviewRow(
          field: field,
          value: value,
          missing: value.trim().isEmpty && missing.contains(field.key),
          outOfRange: outOfRange.contains(field.key),
        );
      }(),
  ];
}
