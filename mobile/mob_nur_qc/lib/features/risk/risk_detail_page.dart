import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';
import 'package:mob_nur_qc/core/utils/format.dart';
import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:mob_nur_qc/core/utils/parse_evidence_json.dart';
import 'package:mob_nur_qc/features/assess/sheet_page.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_ask_text.dart';
import 'package:mob_nur_qc/core/widgets/qc_date_picker.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:mob_nur_qc/core/widgets/qc_api_error.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog_input.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:mob_nur_qc/core/widgets/qc_half_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/risk/risk_detail_view_model.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

part 'risk_detail_measure_form.dart';
part 'risk_detail_measure_section.dart';

final _riskDetailBusy = <int>{};

class RiskDetailPage extends ConsumerWidget {
  const RiskDetailPage({super.key, required this.id});

  final int id;

  RiskDetailVm _vm(WidgetRef ref) =>
      ref.read(riskDetailVmProvider(id).notifier);

  Future<void> _run(
    BuildContext context,
    WidgetRef ref,
    Future<void> Function() op, {
    String ok = '完成',
  }) async {
    if (!_riskDetailBusy.add(id)) return;
    // 12b-H2：驱动 VM busy 状态，使主操作按钮在请求进行中置灰，避免连点无反馈
    final vm = _vm(ref);
    vm.notifyUi(busy: true);
    try {
      await op();
      if (context.mounted) TToast.showSuccess(ok, context: context);
      ref.invalidate(riskDetailProvider(id));
    } on ApiException catch (e) {
      if (context.mounted) qcShowApiError(context, e);
    } finally {
      _riskDetailBusy.remove(id);
      vm.notifyUi(busy: false);
    }
  }

  Future<QcAssigneeOption?> _pickAssignee({
    required BuildContext context,
    required List<QcAssigneeOption> users,
  }) {
    return showHalfBottomListSheet<QcAssigneeOption>(
      context: context,
      subtitle: '选择责任人',
      options: [for (final u in users) (u, u.label)],
    );
  }

  Future<void> _pickMeasureFilter(
    BuildContext context,
    RiskDetailVm vm,
    RiskMeasureFilter current,
  ) async {
    final picked = await showHalfBottomListSheet<RiskMeasureFilter>(
      context: context,
      subtitle: '措施筛选',
      options: riskMeasureFilterOptions,
    );
    if (picked != null && picked != current) vm.setMeasureFilter(picked);
  }

  Future<void> _openEvidence(
    BuildContext context,
    QcRiskCase c,
    QcRiskEvidenceForm f,
  ) async {
    final cfg = parseEvidenceJson(f.config);
    if (cfg == null) {
      TToast.showText('证据配置缺失', context: context);
      return;
    }
    final initial = parseEvidenceJson(f.data);
    await openSheetPage(
      context,
      sheetCode: 'QC_RISK_EVIDENCE',
      sheetName: f.name,
      mode: 'view',
      archiveOnly: true,
      sheetConfig: cfg,
      initialRecord: initial,
      submitKind: 'qc-risk-evidence',
      wardCode: c.wardCode,
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(riskDetailProvider(id));
    // 订阅 VM，避免 AutoDispose 在 await 间隙销毁 notifier
    final ui = ref.watch(riskDetailVmProvider(id));
    final vm = _vm(ref);
    final td = context.tTheme;
    return Scaffold(
      appBar: const QcAppBar(title: '高危个案'),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (c) {
          final clinical =
              (c.clinicalMeasures ?? const <QcRiskClinicalMeasure>[])
                  .where((m) => riskClinicalMatchesFilter(m, ui.measureFilter))
                  .toList();
          final measures = c.measures
              .where((m) => riskLedgerMatchesFilter(m, ui.measureFilter))
              .toList();
          return NursingPullRefresh(
            onRefresh: () async => ref.invalidate(riskDetailProvider(id)),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
              children: [
                _box(td, [
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                        child: TText(
                          c.riskName ?? c.riskCode,
                          font: td.fontTitleSmall,
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                      ),
                      Wrap(
                        spacing: 4,
                        runSpacing: 4,
                        alignment: WrapAlignment.end,
                        children: [
                          qcTag(
                            c.statusLabel,
                            color: qcRiskStatusColor(c.status),
                          ),
                          qcTag(
                            c.riskLevelLabel,
                            color: qcRiskLevelColor(c.riskLevel),
                          ),
                          if ((c.reopenCount ?? 0) > 0)
                            qcTag(
                              '再入监×${c.reopenCount}',
                              color: TTagColorPreset.primary,
                            ),
                        ],
                      ),
                    ],
                  ),
                  const SizedBox(height: 4),
                  TText(
                    [
                      c.caseNo,
                      if (c.sourceLabel.trim().isNotEmpty) c.sourceLabel.trim(),
                    ].join(' · '),
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                  const SizedBox(height: 8),
                  _kv(
                    td,
                    '病人',
                    [
                      if ((c.bedNo ?? '').isNotEmpty) '${c.bedNo}',
                      if ((c.patientName ?? '').isNotEmpty) c.patientName!,
                      c.cureNo,
                    ].where((e) => e.trim().isNotEmpty).join(' '),
                  ),
                  _kv(td, '病区', (c.wardCode ?? '').trim()),
                  if ((c.ownerName ?? c.ownerEmpNo ?? '').trim().isNotEmpty)
                    _kv(
                      td,
                      '责任护',
                      [
                        if ((c.ownerName ?? '').isNotEmpty) c.ownerName!,
                        if ((c.ownerEmpNo ?? '').isNotEmpty)
                          '（${c.ownerEmpNo}）',
                      ].join(),
                    ),
                  if (c.openMeasureCount > 0)
                    _kv(td, '待办', '${c.openMeasureCount}'),
                  if ((c.clearReasonLabel ?? '').trim().isNotEmpty)
                    _kv(
                      td,
                      '转归',
                      [
                        c.clearReasonLabel!,
                        if ((c.clearNote ?? '').trim().isNotEmpty)
                          c.clearNote!.trim(),
                      ].join(' · '),
                    ),
                ]),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  alignment: WrapAlignment.end,
                  // 主操作（转归）排在列表前，RTL 下落在右侧，拇指好点
                  textDirection: TextDirection.rtl,
                  children: [
                    if (c.status == 'ACTIVE') ...[
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.fill,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: vm.busy
                            ? null
                            : () async {
                                String? reason;
                                final done = Completer<void>();
                                TActionSheet.showList<String>(
                                  context,
                                  subtitle: '转归原因',
                                  cancelText: '取消',
                                  items: [
                                    for (final o in riskClearReasons)
                                      TActionSheetItem(
                                        value: o.$1,
                                        label: o.$2,
                                      ),
                                  ],
                                  onSelected: (it) => reason = it.value,
                                  onClosed: () {
                                    if (!done.isCompleted) done.complete();
                                  },
                                );
                                await done.future;
                                dismissSoftKeyboard();
                                if (reason == null || !context.mounted) return;
                                final noteCtrl = TextEditingController();
                                final ok = await qcShowDialog<bool>(
                                  context,
                                  dialog: TDialog(
                                    title: const Text('转归备注'),
                                    content: qcDialogInput(
                                      controller: noteCtrl,
                                      hintText: '可选',
                                    ),
                                    actions: const [
                                      TDialogAction(
                                        child: Text('取消'),
                                        result: false,
                                      ),
                                      TDialogAction(
                                        child: Text('确认转归'),
                                        role: TDialogActionRole.primary,
                                        result: true,
                                      ),
                                    ],
                                  ),
                                );
                                final note = noteCtrl.text.trim();
                                noteCtrl.dispose();
                                if (ok != true || !context.mounted) return;
                                await _run(
                                  context,
                                  ref,
                                  () => vm.clearRiskCase({
                                    'clearReason': reason,
                                    if (note.isNotEmpty) 'clearNote': note,
                                  }),
                                  ok: '已转归',
                                );
                              },
                        child: const Text('转归'),
                      ),
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.outline,
                        onPressed: vm.busy
                            ? null
                            : () async {
                                final ok = await qcShowDialog<bool>(
                                  context,
                                  dialog: const TDialog(
                                    title: Text('取消个案'),
                                    content: Text('取消后不可恢复，确认？'),
                                    actions: [
                                      TDialogAction(
                                        child: Text('返回'),
                                        result: false,
                                      ),
                                      TDialogAction(
                                        child: Text('取消个案'),
                                        role: TDialogActionRole.primary,
                                        result: true,
                                      ),
                                    ],
                                  ),
                                );
                                if (ok != true || !context.mounted) return;
                                await _run(
                                  context,
                                  ref,
                                  () => vm.cancelRiskCase(),
                                  ok: '已取消',
                                );
                              },
                        child: const Text('取消个案'),
                      ),
                    ],
                  ],
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    Expanded(child: TText('措施筛选', font: td.fontTitleSmall)),
                    TButton(
                      size: TButtonSize.extraSmall,
                      variant: TButtonVariant.outline,
                      colorPreset: TButtonColorPreset.primary,
                      style: _compactTextBtn,
                      onPressed: () =>
                          _pickMeasureFilter(context, vm, ui.measureFilter),
                      child: Text(
                        riskMeasureFilterLabel(ui.measureFilter),
                        style: TextStyle(
                          fontSize: td.fontBodySmall?.size ?? 12,
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                TText('临床已开措施', font: td.fontTitleSmall),
                const SizedBox(height: 6),
                if (clinical.isEmpty)
                  TText(
                    '当前筛选下暂无临床措施',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorPlaceholder),
                  )
                else
                  _box(td, [
                    for (var i = 0; i < clinical.length; i++) ...[
                      if (i > 0)
                        Divider(
                          height: 1,
                          thickness: 0.5,
                          color: td.componentStroke,
                        ),
                      _clinicalMeasureRow(td, context, ref, vm, clinical[i]),
                    ],
                  ]),
                const SizedBox(height: 10),
                Row(
                  children: [
                    Expanded(child: TText('加码措施', font: td.fontTitleSmall)),
                    if (c.status == 'ACTIVE') ...[
                      TButton(
                        size: TButtonSize.extraSmall,
                        variant: TButtonVariant.outline,
                        colorPreset: TButtonColorPreset.primary,
                        style: _compactTextBtn,
                        onPressed: () => _appendTplMeasure(context, ref, c),
                        child: Text(
                          '模板措施',
                          style: TextStyle(
                            fontSize: td.fontBodySmall?.size ?? 12,
                            height: 1.1,
                          ),
                        ),
                      ),
                      const SizedBox(width: 4),
                      TButton(
                        size: TButtonSize.extraSmall,
                        variant: TButtonVariant.outline,
                        colorPreset: TButtonColorPreset.primary,
                        style: _compactTextBtn,
                        onPressed: () => _addMeasure(context, ref, c),
                        child: Text(
                          '自定义',
                          style: TextStyle(
                            fontSize: td.fontBodySmall?.size ?? 12,
                            height: 1.1,
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
                const SizedBox(height: 6),
                if (measures.isEmpty)
                  TText(
                    '当前筛选下暂无加码措施',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorPlaceholder),
                  )
                else
                  _box(td, [
                    for (var i = 0; i < measures.length; i++) ...[
                      if (i > 0)
                        Divider(
                          height: 1,
                          thickness: 0.5,
                          color: td.componentStroke,
                        ),
                      _qcMeasureRow(td, context, ref, vm, c, measures[i]),
                    ],
                  ]),
              ],
            ),
          );
        },
      ),
    );
  }

  Widget _box(TThemeData td, List<Widget> children) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: td.bgColorContainer,
        borderRadius: BorderRadius.circular(td.radiusLarge),
        border: Border.all(color: td.componentStroke, width: 0.5),
      ),
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: children,
        ),
      ),
    );
  }

  Widget _kv(TThemeData td, String k, String v) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 4),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 72,
            child: TText(
              k,
              font: td.fontBodySmall,
              style: TextStyle(color: td.textColorSecondary),
            ),
          ),
          Expanded(child: TText(v.isEmpty ? '' : v, font: td.fontBodyMedium)),
        ],
      ),
    );
  }
}
