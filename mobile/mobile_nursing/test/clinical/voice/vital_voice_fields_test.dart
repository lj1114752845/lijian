import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/models/vital_models.dart';
import 'package:mobile_nursing/features/clinical/vitals_entry_form.dart';
import 'package:mobile_nursing/features/clinical/voice/vital_voice_fields.dart';
import 'package:nursing_voice/nursing_voice.dart';

void main() {
  final signItems = [
    VitalSignItem(
      code: 'temp',
      name: '体温',
      kind: 'CHART',
      valueMin: 25,
      valueMax: 47,
    ),
    VitalSignItem(
      code: 'pulse',
      name: '脉搏',
      kind: 'CHART',
      valueMin: 10,
      valueMax: 300,
    ),
    VitalSignItem(
      code: 'bp',
      name: '血压',
      kind: 'CHART',
      valueMin: 0,
      valueMax: 300,
    ),
  ];

  test('血压按 code 展开高压/低压并带当前值', () {
    final form = VitalsEntryForm()
      ..t.text = '36.5'
      ..sbp.text = '120'
      ..dbp.text = '80';

    final input = prepareVitalSlotVoiceInput(
      signItems: signItems,
      chartOn: (_) => true,
      form: form,
    );

    expect(input.fields.map((f) => (f.code, f.key)).toList(), [
      ('temp', '体温'),
      ('pulse', '脉搏'),
      ('bp.sbp', '高压'),
      ('bp.dbp', '低压'),
    ]);
    expect(input.currentValues['bp.sbp'], '120');
    expect(input.currentValues['bp.dbp'], '80');
  });

  test('体征回填写回控制器', () {
    final form = VitalsEntryForm();
    applyVitalVoiceRows(
      const [
        VoiceReviewRow(
          field: VoiceField(
            code: 'bp.sbp',
            caption: '血压高压',
            key: '高压',
            type: VoiceFieldType.number,
          ),
          value: '130',
        ),
        VoiceReviewRow(
          field: VoiceField(
            code: 'temp',
            caption: '体温',
            key: '体温',
            type: VoiceFieldType.number,
          ),
          value: '37.2',
        ),
      ],
      form,
      scope: VitalVoiceScope.slot,
    );

    expect(form.sbp.text, '130');
    expect(form.t.text, '37.2');
  });

  test('日项目按 NUMBER/TEXT 转换并回填', () {
    final form = VitalsEntryForm()..weight.text = '60';
    final input = prepareVitalDayVoiceInput(
      dayItems: [
        VitalDayItem(
          code: 'weight',
          name: '体重',
          widget: 'NUMBER',
          valueMin: 0,
          valueMax: 500,
        ),
        VitalDayItem(code: 'allergy', name: '过敏药', widget: 'TEXT'),
        VitalDayItem(code: 'unknown', name: '未接入项', widget: 'NUMBER'),
      ],
      form: form,
    );

    expect(input.fields.map((f) => (f.code, f.type)).toList(), [
      ('day:weight', VoiceFieldType.number),
      ('day:allergy', VoiceFieldType.text),
    ]);
    expect(input.currentValues['day:weight'], '60');

    applyVitalVoiceRows(
      const [
        VoiceReviewRow(
          field: VoiceField(
            code: 'day:allergy',
            caption: '过敏药',
            key: '过敏药',
            type: VoiceFieldType.text,
          ),
          value: '否认药物过敏',
        ),
      ],
      form,
      scope: VitalVoiceScope.day,
    );
    expect(form.allergy.text, '否认药物过敏');
  });
}
