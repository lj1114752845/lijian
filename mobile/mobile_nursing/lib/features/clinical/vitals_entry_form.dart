import 'package:flutter/widgets.dart';
import 'package:mobile_nursing/core/models/models.dart';

/// 体温单录入表单：体征与日项目共用一组输入控制器。
/// 只负责控制器生命周期、值转换、回填与 payload 组装；保存与业务校验编排留在页面。
class VitalsEntryForm {
  final t = TextEditingController();
  final p = TextEditingController();
  final r = TextEditingController();
  final hr = TextEditingController();
  final sbp = TextEditingController();
  final dbp = TextEditingController();
  final pain = TextEditingController();
  final stool = TextEditingController();
  final urine = TextEditingController();
  final intake = TextEditingController();
  final output = TextEditingController();
  final weight = TextEditingController();
  final height = TextEditingController();
  final drain = TextEditingController();
  final allergy = TextEditingController();

  String slotStatus = 'none';
  String tempRoute = 'axillary';

  /// 用户改过的日项目字段：实时刷新/重拉时不回填，避免冲掉未保存草稿。
  final Set<TextEditingController> _dirtyDay = {};
  bool _applyingDay = false;

  VitalsEntryForm() {
    for (final c in _dayFields) {
      c.addListener(() {
        if (!_applyingDay) _dirtyDay.add(c);
      });
    }
  }

  List<TextEditingController> get _all => [
        t, p, r, hr, sbp, dbp, pain,
        stool, urine, intake, output, weight, height, drain, allergy,
      ];

  List<TextEditingController> get _dayFields => [
        stool, urine, intake, output, weight, height, drain, allergy,
      ];

  /// 切换病人/日期时清空全部录入控件与体征状态，避免把上一位病人/上一日的
  /// 残留值保存到新病人/新日期（11a-H1）。日项目随后由页面按服务端回填。
  void clear() {
    for (final c in _all) {
      c.clear();
    }
    _dirtyDay.clear();
    slotStatus = 'none';
    tempRoute = 'axillary';
  }

  void dispose() {
    for (final c in _all) {
      c.dispose();
    }
  }

  /// 按服务端回填日项目；用户已改过（脏）的字段保留输入，不覆盖草稿。
  void applyDay(TempSheetDay? day) {
    if (day == null) return;
    _applyingDay = true;
    try {
      _applyUnlessDirty(stool, day.stool ?? '');
      _applyUnlessDirty(urine, day.urineVolumeMl?.toString() ?? '');
      _applyUnlessDirty(intake, day.intakeMl?.toString() ?? '');
      _applyUnlessDirty(output, day.outputMl?.toString() ?? '');
      _applyUnlessDirty(weight, day.weightKg?.toString() ?? '');
      _applyUnlessDirty(height, day.heightCm?.toString() ?? '');
      _applyUnlessDirty(drain, day.drainageMl?.toString() ?? '');
      _applyUnlessDirty(allergy, day.allergyDrugs ?? '');
    } finally {
      _applyingDay = false;
    }
  }

  void _applyUnlessDirty(TextEditingController c, String value) {
    if (_dirtyDay.contains(c) || c.text == value) return;
    c.text = value;
  }

  /// 日项目保存成功后调用：服务端值已落库，后续重拉可正常回填。
  void clearDayDirty() => _dirtyDay.clear();

  num? numOf(TextEditingController c) {
    final s = c.text.trim();
    if (s.isEmpty) return null;
    return num.tryParse(s);
  }

  String? textOrNull(TextEditingController c) {
    final s = c.text.trim();
    return s.isEmpty ? null : s;
  }

  String? numTextOrNull(TextEditingController c) {
    final n = numOf(c);
    return n?.toString();
  }

  /// 日项目 values（对齐 PC / UpsertVitalDayRequest）。
  List<Map<String, dynamic>> dayValuesPayload() {
    return [
      {'code': 'intake', 'value': numTextOrNull(intake)},
      {'code': 'output', 'value': numTextOrNull(output)},
      {'code': 'urine', 'value': numTextOrNull(urine)},
      {'code': 'stool', 'value': textOrNull(stool)},
      {'code': 'drainage', 'value': numTextOrNull(drain)},
      {'code': 'weight', 'value': numTextOrNull(weight)},
      {'code': 'height', 'value': numTextOrNull(height)},
      {'code': 'allergy', 'value': textOrNull(allergy)},
    ];
  }

  bool hasDayEntry(List<Map<String, dynamic>> values) {
    for (final row in values) {
      final v = (row['value'] as String?)?.trim() ?? '';
      final v1 = (row['value1'] as String?)?.trim() ?? '';
      if (v.isNotEmpty || v1.isNotEmpty) return true;
    }
    return false;
  }

  /// 体征是否有实际录入：数值项任一有值，或状态非「正常」。测温部位单独不算。
  bool hasSlotEntry(bool Function(String code) chartOn) {
    if (slotStatus.trim().isNotEmpty && slotStatus != 'none') return true;
    if (chartOn('temp') && numOf(t) != null) return true;
    if (chartOn('pulse') && numOf(p) != null) return true;
    if (chartOn('resp') && numOf(r) != null) return true;
    if (chartOn('hr') && numOf(hr) != null) return true;
    if (chartOn('bp') && (numOf(sbp) != null || numOf(dbp) != null)) return true;
    if (chartOn('pain') && numOf(pain) != null) return true;
    return false;
  }
}
