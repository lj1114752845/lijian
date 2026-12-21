import 'package:flutter_test/flutter_test.dart';
import 'package:nursing_voice/nursing_voice.dart';

void main() {
  const fields = [
    VoiceField(
      code: 'TEMP',
      caption: '体温',
      key: '体温',
      type: VoiceFieldType.number,
      min: 30,
      max: 45,
    ),
    VoiceField(
      code: 'NOTE',
      caption: '观察',
      key: '观察',
      type: VoiceFieldType.text,
    ),
  ];

  test('二轮识别覆盖本轮值，缺省保留上一轮', () {
    final rows = mergeVoiceRows(
      fields,
      const VoiceAsrResult(
        text: '体温37.8',
        values: {'体温': 37.8, '观察': null},
        outOfRange: {},
        missing: {'观察'},
      ),
      const {'TEMP': '36.5', 'NOTE': '第一次观察'},
    );

    expect(rows[0].value, '37.8');
    expect(rows[0].missing, isFalse);
    expect(rows[1].value, '第一次观察');
    expect(rows[1].missing, isFalse);
  });

  test('文本结果按字符串保留', () {
    final rows = mergeVoiceRows(
      fields,
      const VoiceAsrResult(
        text: '观察病情稳定',
        values: {'体温': null, '观察': '病情稳定'},
        outOfRange: {},
        missing: {},
      ),
      const {},
    );

    expect(rows[1].value, '病情稳定');
  });

  test('ASR JSON 未配置范围时不带 min/max', () {
    expect(fields[0].toAsrJson(), {
      'key': '体温',
      'type': 'number',
      'min': 30,
      'max': 45,
    });
    expect(fields[1].toAsrJson(), {'key': '观察', 'type': 'text'});
  });
}
