import 'package:flutter/widgets.dart';
import 'package:mobile_nursing/core/models/vital_models.dart';
import 'package:mobile_nursing/features/clinical/vitals_entry_form.dart';
import 'package:nursing_voice/nursing_voice.dart';

/// 后端固定用 bp 存一对血压。
const vitalCodeBp = 'bp';

enum VitalVoiceScope { slot, day }

class VitalVoiceInput {
  const VitalVoiceInput({required this.fields, required this.currentValues});

  final List<VoiceField> fields;
  final Map<String, String> currentValues;
}

class _SlotSpec {
  const _SlotSpec(this.code, this.caption);

  final String code;
  final String caption;
}

const _slotSpecs = [
  _SlotSpec('temp', '体温'),
  _SlotSpec('pulse', '脉搏'),
  _SlotSpec('hr', '心率'),
  _SlotSpec('resp', '呼吸'),
  _SlotSpec('pain', '疼痛'),
];

String _asrKey(String caption) {
  final trimmed = caption.trim();
  return trimmed
          .replaceFirst(RegExp(r'\s*[（(][^（）()]*[）)]\s*$'), '')
          .trim()
          .isEmpty
      ? trimmed
      : trimmed.replaceFirst(RegExp(r'\s*[（(][^（）()]*[）)]\s*$'), '').trim();
}

VitalSignItem? _signItem(List<VitalSignItem> items, String code) {
  for (final item in items) {
    if (item.code.toLowerCase() == code) return item;
  }
  return null;
}

VoiceField _numberField({
  required String code,
  required String key,
  required String caption,
  VitalSignItem? item,
}) {
  return VoiceField(
    code: code,
    key: key,
    caption: caption,
    type: VoiceFieldType.number,
    min: item?.valueMin,
    max: item?.valueMax,
  );
}

/// 体征 Tab：按 code 识别 bp 并展开高压/低压；只转换移动端实际有控件的项。
VitalVoiceInput prepareVitalSlotVoiceInput({
  required List<VitalSignItem> signItems,
  required bool Function(String code) chartOn,
  required VitalsEntryForm form,
}) {
  final fields = <VoiceField>[];
  final currentValues = <String, String>{};
  final seen = <String>{};
  final configured = signItems.isNotEmpty;

  void add(VoiceField field, String current) {
    if (field.key.isEmpty || !seen.add(field.key)) return;
    fields.add(field);
    final value = current.trim();
    if (value.isNotEmpty) currentValues[field.code] = value;
  }

  for (final spec in _slotSpecs) {
    final item = _signItem(signItems, spec.code);
    if (configured && (item == null || !chartOn(spec.code))) continue;
    final current = switch (spec.code) {
      'temp' => form.t.text,
      'pulse' => form.p.text,
      'hr' => form.hr.text,
      'resp' => form.r.text,
      _ => form.pain.text,
    };
    add(
      _numberField(
        code: spec.code,
        key: spec.code == 'pain' ? '疼痛' : _asrKey(item?.name ?? spec.caption),
        caption: item?.name ?? spec.caption,
        item: item,
      ),
      current,
    );
  }

  final bp = _signItem(signItems, vitalCodeBp);
  if (!configured || (bp != null && chartOn(vitalCodeBp))) {
    final name = bp?.name ?? '血压';
    add(
      _numberField(code: 'bp.sbp', key: '高压', caption: '$name高压', item: bp),
      form.sbp.text,
    );
    add(
      _numberField(code: 'bp.dbp', key: '低压', caption: '$name低压', item: bp),
      form.dbp.text,
    );
  }

  return VitalVoiceInput(fields: fields, currentValues: currentValues);
}

TextEditingController? _dayController(VitalsEntryForm form, String code) {
  return switch (code) {
    'intake' => form.intake,
    'output' => form.output,
    'urine' => form.urine,
    'stool' => form.stool,
    'drainage' => form.drain,
    'weight' => form.weight,
    'height' => form.height,
    'allergy' => form.allergy,
    _ => null,
  };
}

/// 日项目 Tab：NUMBER 走数字抽取，其余按文本抽取；未映射控件跳过。
VitalVoiceInput prepareVitalDayVoiceInput({
  required List<VitalDayItem> dayItems,
  required VitalsEntryForm form,
}) {
  final fields = <VoiceField>[];
  final currentValues = <String, String>{};
  final seen = <String>{};
  for (final item in dayItems) {
    final controller = _dayController(form, item.code);
    if (controller == null) continue;
    final key = _asrKey(item.name);
    if (key.isEmpty || !seen.add(key)) continue;
    final number = (item.widget ?? 'NUMBER').toUpperCase() == 'NUMBER';
    fields.add(
      VoiceField(
        code: 'day:${item.code}',
        key: key,
        caption: item.name,
        type: number ? VoiceFieldType.number : VoiceFieldType.text,
        min: number ? item.valueMin : null,
        max: number ? item.valueMax : null,
      ),
    );
    final current = controller.text.trim();
    if (current.isNotEmpty) currentValues['day:${item.code}'] = current;
  }
  return VitalVoiceInput(fields: fields, currentValues: currentValues);
}

/// 回填到现有控制器；写控制器会触发原 dirty 逻辑，等价人工输入。
void applyVitalVoiceRows(
  List<VoiceReviewRow> rows,
  VitalsEntryForm form, {
  required VitalVoiceScope scope,
}) {
  for (final row in rows) {
    final value = row.value.trim();
    if (value.isEmpty) continue;
    if (scope == VitalVoiceScope.day) {
      if (!row.code.startsWith('day:')) continue;
      _dayController(form, row.code.substring(4))?.text = value;
      continue;
    }
    switch (row.code) {
      case 'temp':
        form.t.text = value;
      case 'pulse':
        form.p.text = value;
      case 'hr':
        form.hr.text = value;
      case 'resp':
        form.r.text = value;
      case 'pain':
        form.pain.text = value;
      case 'bp.sbp':
        form.sbp.text = value;
      case 'bp.dbp':
        form.dbp.text = value;
    }
  }
}
