import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/features/assess/measure_prompt_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 与 PC BedSheetAssessView 频次选项对齐（CV06.00.228 + 巡视常用间隔）。
const _measureFreqBase = <(String, String)>[
  ('ST', '单次 ST'),
  ('QD', '一日一次 QD'),
  ('BID', '一日两次 BID'),
  ('TID', '一日三次 TID'),
  ('QID', '一日四次 QID'),
  ('HS', '睡前 HS'),
  ('QN', '每晚 QN'),
  ('QOD', '隔日 QOD'),
  ('QW', '每周 QW'),
  ('BIW', '每周两次 BIW'),
  ('q30m', 'q30m'),
  ('q1h', 'q1h'),
  ('q2h', 'q2h'),
  ('q3h', 'q3h'),
  ('q4h', 'q4h'),
  ('q6h', 'q6h'),
  ('q8h', 'q8h'),
  ('q12h', 'q12h'),
  ('q24h', 'q24h'),
];

const _customMeasureGenerateCount = 'custom';

String measureExecutionText(CareMeasureItem item) {
  final history =
      '已有该措施：${item.exists ? '是' : '否'}｜已有执行记录：${item.executed ? '是' : '否'}';
  return item.active ? '$history｜生效中，勾选将重开' : history;
}

/// 归档后可选护理措施；用户确定/跳过/关闭后返回。
Future<void> openMeasurePromptSheet(
  BuildContext context, {
  required CareMeasurePrompt prompt,
  required String patientId,
  required String cureNo,
  String? visitId,
  required String sourceRecordId,
  String? sourceSheetCode,
}) {
  return Navigator.of(context, rootNavigator: true).push<void>(
    MaterialPageRoute(
      fullscreenDialog: true,
      builder: (_) => _MeasurePromptPage(
        prompt: prompt,
        patientId: patientId,
        cureNo: cureNo,
        visitId: visitId,
        sourceRecordId: sourceRecordId,
        sourceSheetCode: sourceSheetCode,
      ),
    ),
  );
}

class _MeasurePromptPage extends ConsumerStatefulWidget {
  const _MeasurePromptPage({
    required this.prompt,
    required this.patientId,
    required this.cureNo,
    this.visitId,
    required this.sourceRecordId,
    this.sourceSheetCode,
  });

  final CareMeasurePrompt prompt;
  final String patientId;
  final String cureNo;
  final String? visitId;
  final String sourceRecordId;
  final String? sourceSheetCode;

  @override
  ConsumerState<_MeasurePromptPage> createState() => _MeasurePromptPageState();
}

class _MeasurePromptPageState extends ConsumerState<_MeasurePromptPage> {
  late final MeasurePromptArgs _args;

  MeasurePromptViewModel get _viewModel =>
      ref.read(measurePromptViewModelProvider(_args).notifier);

  @override
  void initState() {
    super.initState();
    _args = MeasurePromptArgs(
      prompt: widget.prompt,
      patientId: widget.patientId,
      cureNo: widget.cureNo,
      visitId: widget.visitId,
      sourceRecordId: widget.sourceRecordId,
      sourceSheetCode: widget.sourceSheetCode,
    );
  }

  List<(String, String)> _freqOptions(String? defaultFreq) {
    final base = [..._measureFreqBase];
    final d = (defaultFreq ?? '').trim();
    if (d.isNotEmpty && !base.any((e) => e.$1 == d)) {
      base.insert(0, (d, '模板 $d'));
    }
    return base;
  }

  Future<void> _pickFreq(
    CareMeasureItem item,
    MeasurePromptUiState state,
  ) async {
    if (state.applying) return;
    final options = _freqOptions(item.freq);
    final picked = await pickFromActionSheet<String>(
      context: context,
      subtitle: '巡视频次 · ${item.itemName}',
      options: options,
    );
    if (picked == null || !mounted) return;
    _viewModel.setFrequency(item.itemCode, picked);
  }

  List<(String, String)> _countOptions(int? count) => [
    ('-1', '不限次数'),
    if (count != null && count > 0) ('$count', '自定义 $count 次'),
    (_customMeasureGenerateCount, '自定义次数…'),
  ];

  String _countLabel(int? count) {
    if (count == null) return '请选择';
    if (count == -1) return '不限次数';
    if (count <= 0) return '请选择';
    return '自定义 $count 次';
  }

  Future<void> _pickGenerateCount(
    CareMeasureItem item,
    MeasurePromptUiState state,
  ) async {
    if (state.applying || !state.selected.contains(item.itemCode)) return;
    final picked = await pickFromActionSheet<String>(
      context: context,
      subtitle: '生成次数 · ${item.itemName}',
      options: _countOptions(state.generateCountByCode[item.itemCode]),
    );
    if (picked == null || !mounted) return;
    if (picked != _customMeasureGenerateCount) {
      _viewModel.setGenerateCount(item.itemCode, int.parse(picked));
      return;
    }

    final current = state.generateCountByCode[item.itemCode];
    int? draft = current != null && current > 0 ? current : null;
    final ok = await TDialog.show<bool>(
      context,
      dialog: TDialog(
        title: const Text('自定义生成次数'),
        content: TInput(
          initialValue: draft == null ? '' : '$draft',
          hintText: '请输入大于等于 1 的整数',
          inputType: const TextInputType.numberWithOptions(signed: false),
          onChanged: (value) => draft = int.tryParse(value.trim()),
        ),
        actions: const [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(
            child: Text('确定'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    );
    if (!mounted || ok != true) return;
    final selectedCount = draft;
    _viewModel.setGenerateCount(item.itemCode, selectedCount);
    if (selectedCount == null || selectedCount < 1) {
      TToast.showText('请输入大于等于 1 的整数', context: context);
    }
  }

  Future<bool> _confirm(String content) async {
    final ok = await TDialog.show<bool>(
      context,
      dialog: TDialog(
        title: const Text('请确认'),
        content: Text(content),
        actions: const [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(
            child: Text('确定'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    );
    return ok == true;
  }

  Future<void> _toggle(CareMeasureItem item, MeasurePromptUiState state) async {
    if (state.applying) return;
    final selecting = !state.selected.contains(item.itemCode);
    if (selecting && item.exists) {
      final ok = await TDialog.show<bool>(
        context,
        dialog: TDialog(
          title: const Text('确认重新开立措施'),
          content: Text(_viewModel.replacementNotice(item.itemCode)),
          actions: const [
            TDialogAction(child: Text('取消'), result: false),
            TDialogAction(
              child: Text('确认并勾选'),
              role: TDialogActionRole.primary,
              result: true,
            ),
          ],
        ),
      );
      if (!mounted || ok != true) return;
    }
    _viewModel.toggle(item.itemCode);
  }

  Future<void> _skip() async {
    if (!await _confirm('确定跳过措施勾选？已生效措施将保留，本次不新开护理措施。')) return;
    if (!mounted) return;
    TToast.showText('已跳过措施勾选；已生效措施仍保留', context: context);
    Navigator.of(context).pop();
  }

  Future<void> _submit(MeasurePromptViewModel viewModel) async {
    if (!viewModel.validateForSubmit()) return;
    if (!await _confirm(viewModel.confirmationText)) return;
    if (!mounted) return;

    final applied = await viewModel.submit();
    if (!mounted || applied == null) return;
    if (viewModel.submissionItems.isEmpty) {
      TToast.showText('未新开措施；已生效措施仍保留', context: context);
    } else {
      TToast.showSuccess('已处理 ${applied.length} 项措施', context: context);
    }
    Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final prompt = widget.prompt;
    final viewModel = _viewModel;
    final state = ref.watch(measurePromptViewModelProvider(_args));
    final reason = (prompt.reason ?? '').trim();
    return PopScope(
      canPop: !state.applying,
      child: Scaffold(
        appBar: TNavBar(
          useSafeArea: true,
          title: Text(prompt.tplName.isEmpty ? '护理措施' : prompt.tplName),
          useDefaultBack: true,
          centerTitle: false,
        ),
        body: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 10, 12, 6),
              child: TText(
                '该病人${reason.isEmpty ? '达到风险' : reason}，默认措施已执行。已有措施默认不勾选；明确勾选已有措施将按本次配置重新开立，未勾选的旧措施仍保留。',
                font: td.fontBodyMedium,
                style: TextStyle(color: td.textColorSecondary),
              ),
            ),
            if (state.error != null)
              Padding(
                padding: const EdgeInsets.fromLTRB(12, 0, 12, 6),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Expanded(
                      child: TText(
                        state.error!,
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.errorColor),
                      ),
                    ),
                    const SizedBox(width: 8),
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.outline,
                      onPressed: state.applying
                          ? null
                          : () => _submit(viewModel),
                      child: const Text('重试'),
                    ),
                  ],
                ),
              ),
            Expanded(
              child: ListView.separated(
                padding: const EdgeInsets.fromLTRB(8, 4, 8, 12),
                itemCount: prompt.items.length,
                separatorBuilder: (_, _) => const SizedBox(height: 6),
                itemBuilder: (context, i) {
                  final item = prompt.items[i];
                  final on = state.selected.contains(item.itemCode);
                  final freq = state.freqByCode[item.itemCode] ?? 'ST';
                  final freqLabel = _freqOptions(item.freq)
                      .firstWhere(
                        (e) => e.$1 == freq,
                        orElse: () => (freq, freq),
                      )
                      .$2;
                  final interval =
                      item.isPatrol && freq.trim().toUpperCase() != 'ST';
                  final count = state.generateCountByCode[item.itemCode];
                  return DecoratedBox(
                    decoration: BoxDecoration(
                      color: td.bgColorContainer,
                      borderRadius: BorderRadius.circular(td.radiusLarge),
                      border: Border.all(color: td.componentStroke, width: 0.5),
                    ),
                    child: Column(
                      children: [
                        TCheckbox(
                          title: item.itemName,
                          value: on,
                          showDivider: false,
                          onChanged: state.applying
                              ? null
                              : (v) => _toggle(item, state),
                        ),
                        Padding(
                          padding: const EdgeInsets.fromLTRB(12, 0, 12, 10),
                          child: Align(
                            alignment: Alignment.centerLeft,
                            child: TText(
                              measureExecutionText(item),
                              font: td.fontBodySmall,
                              style: TextStyle(color: td.textColorSecondary),
                            ),
                          ),
                        ),
                        if (item.isPatrol)
                          Padding(
                            padding: const EdgeInsets.fromLTRB(12, 0, 12, 10),
                            child: Align(
                              alignment: Alignment.centerLeft,
                              child: TButton(
                                size: TButtonSize.small,
                                variant: TButtonVariant.outline,
                                onPressed: !on || state.applying
                                    ? null
                                    : () => _pickFreq(item, state),
                                child: Text('频次：$freqLabel'),
                              ),
                            ),
                          ),
                        if (on && interval)
                          Padding(
                            padding: const EdgeInsets.fromLTRB(12, 0, 12, 10),
                            child: Align(
                              alignment: Alignment.centerLeft,
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  TButton(
                                    size: TButtonSize.small,
                                    variant: TButtonVariant.outline,
                                    onPressed: state.applying
                                        ? null
                                        : () => _pickGenerateCount(item, state),
                                    child: Text('生成次数：${_countLabel(count)}'),
                                  ),
                                  const SizedBox(height: 4),
                                  TText(
                                    '本就诊累计生成，可按病情和护理方案选择',
                                    font: td.fontBodySmall,
                                    style: TextStyle(
                                      color: td.textColorSecondary,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                      ],
                    ),
                  );
                },
              ),
            ),
            SafeArea(
              top: false,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
                child: Row(
                  children: [
                    Expanded(
                      child: TButton(
                        size: TButtonSize.large,
                        variant: TButtonVariant.outline,
                        onPressed: state.applying ? null : _skip,
                        child: const Text('跳过'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: TButton(
                        size: TButtonSize.large,
                        variant: TButtonVariant.fill,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: state.applying
                            ? null
                            : () => _submit(viewModel),
                        child: Text(state.applying ? '提交中…' : '确定'),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
