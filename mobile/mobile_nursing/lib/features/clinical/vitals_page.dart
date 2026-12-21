import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/voice_asr.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/features/clinical/io_pull_sheet.dart';
import 'package:mobile_nursing/features/clinical/vitals_day_tab.dart';
import 'package:mobile_nursing/features/clinical/vitals_entry_form.dart';
import 'package:mobile_nursing/features/clinical/vitals_records_sheet.dart';
import 'package:mobile_nursing/features/clinical/vitals_slot_tab.dart';
import 'package:mobile_nursing/features/clinical/vitals_time.dart';
import 'package:mobile_nursing/features/clinical/vitals_view_model.dart';
import 'package:mobile_nursing/features/clinical/voice/vital_voice_fields.dart';
import 'package:nursing_voice/nursing_voice.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// SSE `VITAL_CHANGED` 时递增，体温页监听后重拉（本地 state 无 Provider 可 invalidate）。
final vitalsRealtimeEpochProvider = StateProvider<int>((ref) => 0);

class VitalsPage extends ConsumerStatefulWidget {
  const VitalsPage({
    super.key,
    required this.cureNo,
    this.embedded = false,

    /// 宿主控制 Tab：0 体征 / 1 日项目；非 null 时不在页内展示 Tab
    this.entryTab,
    this.onEntryTabChanged,

    /// 宿主控制日期；非 null 时不在页内展示日期按钮
    this.date,
    this.onDateChanged,
  });

  final String cureNo;
  final bool embedded;
  final int? entryTab;
  final ValueChanged<int>? onEntryTabChanged;
  final DateTime? date;
  final ValueChanged<DateTime>? onDateChanged;

  @override
  ConsumerState<VitalsPage> createState() => VitalsPageState();
}

class VitalsPageState extends ConsumerState<VitalsPage>
    with SingleTickerProviderStateMixin {
  late final TabController _tab;
  late DateTime _date;
  VitalsTimeMode _timeMode = VitalsTimeMode.routine;
  int _hour = 10;
  int _minute = 0;
  final _form = VitalsEntryForm();
  TempSheetWeek? _week;
  List<VitalGroup> _slotHistory = const [];
  List<VitalGroup> _dayHistory = const [];
  List<VitalSignItem> _signItems = const [];
  List<VitalDayItem> _dayItems = const [];
  bool _loading = false;
  bool _saving = false;
  String? _error;

  bool _chartOn(String code) {
    if (_signItems.isEmpty) return true;
    return _signItems.any((i) => i.isChart && i.code == code);
  }

  ({double? min, double? max}) _bound(String code) {
    for (final i in _signItems) {
      if (i.code == code) return (min: i.valueMin, max: i.valueMax);
    }
    for (final i in _dayItems) {
      if (i.code == code) return (min: i.valueMin, max: i.valueMax);
    }
    return (min: null, max: null);
  }

  String? _assertBound(String label, num? value, String code) {
    if (value == null) return null;
    final b = _bound(code);
    if (b.min != null && value < b.min!) return '$label 不能小于 ${b.min}';
    if (b.max != null && value > b.max!) return '$label 不能大于 ${b.max}';
    return null;
  }

  String get _ymd => formatDate(_date);

  List<int> get _hourChoices {
    switch (_timeMode) {
      case VitalsTimeMode.routine:
        final fromWeek = _week?.bpHours;
        return (fromWeek != null && fromWeek.isNotEmpty)
            ? fromWeek
            : vitalsRoutineHours;
      case VitalsTimeMode.h24:
      case VitalsTimeMode.free:
        return List<int>.generate(24, (i) => i);
    }
  }

  @override
  void initState() {
    super.initState();
    _date = widget.date ?? DateTime.now();
    _tab = TabController(
      length: 2,
      vsync: this,
      initialIndex: widget.entryTab ?? 0,
    );
    _tab.addListener(() {
      if (!_tab.indexIsChanging && mounted) {
        setState(() {});
        widget.onEntryTabChanged?.call(_tab.index);
      }
    });
    _ensureHour();
    WidgetsBinding.instance.addPostFrameCallback((_) => _reload());
  }

  @override
  void didUpdateWidget(covariant VitalsPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.date != null &&
        (oldWidget.date == null ||
            widget.date!.year != oldWidget.date!.year ||
            widget.date!.month != oldWidget.date!.month ||
            widget.date!.day != oldWidget.date!.day)) {
      _date = widget.date!;
      _clearFormInputs();
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _reload();
      });
    }
    if (widget.entryTab != null && widget.entryTab != _tab.index) {
      _tab.index = widget.entryTab!;
    }
    if (oldWidget.cureNo != widget.cureNo) {
      _week = null;
      _slotHistory = const [];
      _dayHistory = const [];
      _error = null;
      _clearFormInputs();
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _reload();
      });
    }
  }

  /// 切换病人/日期时清空全部录入控件与体征状态，避免把上一位病人/上一日的
  /// 残留值保存到新病人/新日期（11a-H1）。日项目随后由 [_reload] 按服务端回填。
  void _clearFormInputs() => _form.clear();

  @override
  void dispose() {
    _tab.dispose();
    _form.dispose();
    super.dispose();
  }

  void _ensureHour() {
    final hours = _hourChoices;
    if (!hours.contains(_hour)) {
      final nowH = DateTime.now().hour;
      _hour = hours.reduce(
        (a, b) => (a - nowH).abs() < (b - nowH).abs() ? a : b,
      );
    }
    if (_timeMode != VitalsTimeMode.free) _minute = 0;
  }

  VitalsViewModel get _vm => ref.read(vitalsVmProvider(widget.cureNo).notifier);

  Future<void> _reload() async {
    // 记录发起时的病人/日期：异步间隙若已切换，丢弃过期结果，
    // 避免把旧病人/旧日期的数据回填进表单（11a-H1）。
    final cureNo = widget.cureNo;
    final ymd = _ymd;
    bool stale() => !mounted || cureNo != widget.cureNo || ymd != _ymd;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final patient = await _vm.loadPatient();
      final start = weekStartFor(patient?.admitDate ?? '', _date);
      final bundle = await _vm.loadDayBundle(weekStart: start, ymd: _ymd);
      // 异步间隙可能已退页或切换病人/日期：不写已 dispose 的控制器，也不回填过期数据
      if (stale()) return;
      final week = bundle.week;
      _signItems = bundle.signItems;
      _dayItems = bundle.dayItems;
      final day = week.days.where((d) => d.date == _ymd).firstOrNull;
      _form.applyDay(day);
      setState(() {
        _week = week;
        _slotHistory = bundle.slotHistory;
        _dayHistory = bundle.dayHistory;
        _ensureHour();
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = '$e');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  bool _locked(DateTime recordAt) {
    final raw = _week?.editNotBefore ?? '';
    if (raw.isEmpty) return false;
    try {
      return recordAt.isBefore(DateTime.parse(raw).toLocal());
    } catch (_) {
      return false;
    }
  }

  DateTime _slotAt() =>
      DateTime(_date.year, _date.month, _date.day, _hour, _minute);

  /// 按当前页保存体征或日项目。
  Future<void> saveCurrent() async {
    if (_saving) return;
    if (_tab.index == 0) {
      await _saveSlot();
    } else {
      await _saveDay();
    }
  }

  String get _saveLabel => _saving ? '保存中…' : '保存';

  /// 当前 Tab 的当日录入记录，从底部弹出。
  void showRecords() {
    if (!mounted) return;
    final day = _tab.index == 1;
    showVitalsRecordsSheet(
      context,
      day: day,
      ymd: _ymd,
      rows: day ? _dayHistory : _slotHistory,
    );
  }

  Future<void> pickDate() async {
    final picked = await _pickDateTimeTd(
      title: '选择日期',
      initial: _date,
      mode: DateTimePickerMode(dateMode: DateMode.date),
      start: TDateTimePickerValue(year: 2020, month: 1, day: 1),
      end: () {
        final e = DateTime.now().add(const Duration(days: 1));
        return TDateTimePickerValue(year: e.year, month: e.month, day: e.day);
      }(),
    );
    if (picked == null || !mounted) return;
    setState(() {
      _date = DateTime(picked.year, picked.month, picked.day);
      _clearFormInputs();
    });
    widget.onDateChanged?.call(_date);
    await _reload();
  }

  int _resolveSaveHour() {
    if (_timeMode == VitalsTimeMode.routine) return _hour;
    final snapped = snapToRoutineHour(_hour, _minute);
    if (snapped != _hour || _minute != 0) {
      setState(() {
        _hour = snapped;
        _minute = 0;
      });
      TToast.showText('已按体温单时点归入 ${hourLabel(snapped)}:00', context: context);
    }
    return snapped;
  }

  String? _validateSlotBounds() {
    final f = _form;
    return _assertBound('体温', f.numOf(f.t), 'temp') ??
        _assertBound('脉搏', f.numOf(f.p), 'pulse') ??
        _assertBound('呼吸', f.numOf(f.r), 'resp') ??
        _assertBound('心率', f.numOf(f.hr), 'hr') ??
        _assertBound('收缩压', f.numOf(f.sbp), 'bp') ??
        _assertBound('舒张压', f.numOf(f.dbp), 'bp') ??
        _assertBound('疼痛', f.numOf(f.pain), 'pain');
  }

  String? _validateDayBounds() {
    final f = _form;
    return _assertBound('入量', f.numOf(f.intake), 'intake') ??
        _assertBound('出量', f.numOf(f.output), 'output') ??
        _assertBound('尿量', f.numOf(f.urine), 'urine') ??
        _assertBound('引流量', f.numOf(f.drain), 'drainage') ??
        _assertBound('体重', f.numOf(f.weight), 'weight') ??
        _assertBound('身高', f.numOf(f.height), 'height');
  }

  Future<void> _saveSlot() async {
    if (_locked(_slotAt())) {
      TToast.showText('已超出可编辑时间窗', context: context);
      return;
    }
    if (!_form.hasSlotEntry(_chartOn)) {
      TToast.showText('请至少录入一项体征后再保存', context: context);
      return;
    }
    final boundErr = _validateSlotBounds();
    if (boundErr != null) {
      TToast.showText(boundErr, context: context);
      return;
    }
    setState(() => _saving = true);
    try {
      final hour = _resolveSaveHour();
      final pad = hourLabel(hour);
      final f = _form;
      await _vm.createVital({
        'cureNo': widget.cureNo,
        'recordTime': '${_ymd}T$pad:00:00+08:00',
        'slotStatus': f.slotStatus,
        'tempRoute': _chartOn('temp') ? f.tempRoute : null,
        'temperature': _chartOn('temp') ? f.numOf(f.t) : null,
        'pulse': _chartOn('pulse') ? f.numOf(f.p)?.toInt() : null,
        'respiration': _chartOn('resp') ? f.numOf(f.r)?.toInt() : null,
        'heartRate': _chartOn('hr') ? f.numOf(f.hr)?.toInt() : null,
        'sbp': _chartOn('bp') ? f.numOf(f.sbp)?.toInt() : null,
        'dbp': _chartOn('bp') ? f.numOf(f.dbp)?.toInt() : null,
        'painScore': _chartOn('pain') ? f.numOf(f.pain) : null,
      });
      if (!mounted) return;
      TToast.showText('已保存体征', context: context);
      await _reload();
    } on ApiException catch (e) {
      if (!mounted || e.suppressToast) return;
      TToast.showText(e.message, context: context);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _saveDay() async {
    if (_locked(DateTime(_date.year, _date.month, _date.day, 12))) {
      TToast.showText('已超出可编辑时间窗', context: context);
      return;
    }
    final values = _form.dayValuesPayload();
    if (!_form.hasDayEntry(values)) {
      TToast.showText('请至少录入一项日项目后再保存', context: context);
      return;
    }
    final dayBoundErr = _validateDayBounds();
    if (dayBoundErr != null) {
      TToast.showText(dayBoundErr, context: context);
      return;
    }
    setState(() => _saving = true);
    try {
      await _vm.upsertVitalDay({
        'cureNo': widget.cureNo,
        'recordDate': _ymd,
        'values': values,
      });
      if (!mounted) return;
      TToast.showText('已保存日项目', context: context);
      _form.clearDayDirty();
      await _reload();
    } on ApiException catch (e) {
      if (!mounted || e.suppressToast) return;
      TToast.showText(e.message, context: context);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _pickFreeTime() async {
    final base = DateTime(_date.year, _date.month, _date.day, _hour, _minute);
    final picked = await _pickDateTimeTd(
      title: '选择时间',
      initial: base,
      mode: DateTimePickerMode(timeMode: TimeMode.minute),
    );
    if (picked == null || !mounted) return;
    setState(() {
      _hour = picked.hour;
      _minute = picked.minute;
    });
  }

  Future<DateTime?> _pickDateTimeTd({
    required String title,
    required DateTime initial,
    required DateTimePickerMode mode,
    TDateTimePickerValue? start,
    TDateTimePickerValue? end,
  }) {
    return pickDateTimePopup(
      context: context,
      title: title,
      initial: initial,
      mode: mode,
      start: start,
      end: end,
    );
  }

  /// TDesign 动作面板选值
  Future<T?> _pickSheet<T>({
    required String title,
    required List<(T value, String label)> options,
  }) {
    return pickFromActionSheet<T>(
      context: context,
      subtitle: title,
      options: options,
    );
  }

  String get _timeModeLabel => switch (_timeMode) {
    VitalsTimeMode.routine => '常规',
    VitalsTimeMode.free => '自由时间',
    VitalsTimeMode.h24 => '24小时',
  };

  String get _slotStatusLabel => vitalsSlotStatusOptions
      .firstWhere((e) => e.$1 == _form.slotStatus, orElse: () => ('none', '正常'))
      .$2;

  String get _tempRouteLabel => switch (_form.tempRoute) {
    'oral' => '口温',
    'rectal' => '肛温',
    _ => '腋温',
  };

  String get _timeNote {
    if (_timeMode == VitalsTimeMode.free) {
      return '${hourLabel(_hour)}:${_minute.toString().padLeft(2, '0')}';
    }
    return '${hourLabel(_hour)}:00';
  }

  bool get _hostOwnsChrome => widget.entryTab != null;

  @override
  Widget build(BuildContext context) {
    // 订阅 VM，避免 AutoDispose 在 await 间隙销毁
    ref.watch(vitalsVmProvider(widget.cureNo));
    ref.listen<int>(vitalsRealtimeEpochProvider, (prev, next) {
      if (prev == next) return;
      unawaited(_reload());
    });
    final td = context.tTheme;
    final tabBar = TTabsBar(
      controller: _tab,
      tabs: const [
        TTab(text: '体征'),
        TTab(text: '日项目'),
      ],
    );
    final recordButton = TButton(
      size: TButtonSize.small,
      variant: TButtonVariant.text,
      colorPreset: TButtonColorPreset.primary,
      onPressed: showRecords,
      child: const Text('记录'),
    );
    final saveButton = TButton(
      size: TButtonSize.small,
      variant: TButtonVariant.text,
      colorPreset: TButtonColorPreset.primary,
      onPressed: _saving ? null : saveCurrent,
      child: Text(_saveLabel),
    );
    final content = _loading && _week == null
        ? const Center(child: TLoading(size: 28))
        : _error != null && _week == null
        ? Center(child: TEmpty(emptyText: _error!))
        : TTabsBarView(
            controller: _tab,
            physics: const PageScrollPhysics(),
            children: [_buildSlotTab(), _dayTab()],
          );
    if (widget.embedded || _hostOwnsChrome) {
      return Column(
        children: [
          if (!_hostOwnsChrome) ...[
            ColoredBox(
              color: td.bgColorContainer,
              child: SizedBox(
                height: 40,
                child: Row(
                  children: [
                    Expanded(
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.text,
                          colorPreset: TButtonColorPreset.primary,
                          onPressed: pickDate,
                          child: Text(_ymd),
                        ),
                      ),
                    ),
                    recordButton,
                    saveButton,
                  ],
                ),
              ),
            ),
            ColoredBox(color: td.bgColorContainer, child: tabBar),
          ],
          Expanded(child: content),
        ],
      );
    }
    return Scaffold(
      appBar: TNavBar(
        useSafeArea: true,
        title: const Text('体温单'),
        useDefaultBack: true,
        centerTitle: false,
        height: 48 + 48,
        belowTitleWidget: ColoredBox(color: td.bgColorContainer, child: tabBar),
        actions: [
          TNavBarItem(
            onTap: () {},
            customWidget: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.text,
                  colorPreset: TButtonColorPreset.primary,
                  onPressed: pickDate,
                  child: Text(_ymd),
                ),
                recordButton,
                saveButton,
              ],
            ),
          ),
        ],
      ),
      body: content,
    );
  }

  Future<void> _openVoice(VitalVoiceScope scope) async {
    if (_saving) return;
    final locked = scope == VitalVoiceScope.slot
        ? _locked(_slotAt())
        : _locked(DateTime(_date.year, _date.month, _date.day, 12));
    if (locked) {
      TToast.showText('已超出可编辑时间窗', context: context);
      return;
    }
    final input = scope == VitalVoiceScope.slot
        ? prepareVitalSlotVoiceInput(
            signItems: _signItems,
            chartOn: _chartOn,
            form: _form,
          )
        : prepareVitalDayVoiceInput(dayItems: _dayItems, form: _form);
    if (input.fields.isEmpty) {
      TToast.showText(
        scope == VitalVoiceScope.slot ? '当前没有可语音录入的体征项' : '当前没有可语音录入的日项目',
        context: context,
      );
      return;
    }
    final rows = await showVoiceInputSheet(
      context,
      fields: input.fields,
      currentValues: input.currentValues,
      transcriber: ref.read(voiceTranscriberProvider),
      title: scope == VitalVoiceScope.slot ? '体征' : '日项目',
    );
    if (rows == null || rows.isEmpty || !mounted) return;
    setState(() => applyVitalVoiceRows(rows, _form, scope: scope));
    TToast.showText('已回填 ${rows.length} 项', context: context);
  }

  Widget _buildSlotTab() {
    final hours = _hourChoices;
    return VitalsSlotTab(
      timeMode: _timeMode,
      timeModeLabel: _timeModeLabel,
      timeNote: _timeNote,
      slotStatusLabel: _slotStatusLabel,
      tempRouteLabel: _tempRouteLabel,
      chartOn: _chartOn,
      tempController: _form.t,
      pulseController: _form.p,
      respController: _form.r,
      hrController: _form.hr,
      sbpController: _form.sbp,
      dbpController: _form.dbp,
      painController: _form.pain,
      onVoice: () => _openVoice(VitalVoiceScope.slot),
      onPickTimeMode: () async {
        final v = await _pickSheet<VitalsTimeMode>(
          title: '时点模式',
          options: const [
            (VitalsTimeMode.routine, '常规'),
            (VitalsTimeMode.free, '自由时间'),
            (VitalsTimeMode.h24, '24小时'),
          ],
        );
        if (v == null || !mounted) return;
        setState(() {
          _timeMode = v;
          if (v != VitalsTimeMode.free) _minute = 0;
          _ensureHour();
        });
      },
      onPickTime: () async {
        if (_timeMode == VitalsTimeMode.free) {
          await _pickFreeTime();
          return;
        }
        final v = await _pickSheet<int>(
          title: '选择时点',
          options: [for (final h in hours) (h, '${hourLabel(h)}:00')],
        );
        if (v == null || !mounted) return;
        setState(() {
          _hour = v;
          _minute = 0;
        });
      },
      onPickStatus: () async {
        final v = await _pickSheet<String>(
          title: '状态',
          options: [for (final o in vitalsSlotStatusOptions) (o.$1, o.$2)],
        );
        if (v == null || !mounted) return;
        setState(() => _form.slotStatus = v);
      },
      onPickTempRoute: () async {
        final v = await _pickSheet<String>(
          title: '测温部位',
          options: const [('axillary', '腋温'), ('oral', '口温'), ('rectal', '肛温')],
        );
        if (v == null || !mounted) return;
        setState(() => _form.tempRoute = v);
      },
    );
  }

  Future<void> _pullIo() async {
    if (_locked(DateTime(_date.year, _date.month, _date.day, 12))) {
      TToast.showText('已超出可编辑时间窗', context: context);
      return;
    }
    final sum = await openIoPullSheet(
      context,
      cureNo: widget.cureNo,
      day: _date,
    );
    if (sum == null || !mounted) return;
    setState(() {
      if (sum.intakeMl != null) _form.intake.text = _fmtNum(sum.intakeMl!);
      if (sum.outputMl != null) _form.output.text = _fmtNum(sum.outputMl!);
      if (sum.urineMl != null) _form.urine.text = _fmtNum(sum.urineMl!);
      if (sum.drainageMl != null) _form.drain.text = _fmtNum(sum.drainageMl!);
      final stool = (sum.stool ?? '').trim();
      if (stool.isNotEmpty) _form.stool.text = stool;
    });
    TToast.showText('已填入日项目，请保存', context: context);
  }

  String _fmtNum(double n) {
    if (n == n.roundToDouble()) return n.toInt().toString();
    return n.toString();
  }

  Widget _dayTab() {
    return VitalsDayTab(
      form: _form,
      saving: _saving,
      onPullIo: _pullIo,
      onVoice: () => _openVoice(VitalVoiceScope.day),
    );
  }
}
