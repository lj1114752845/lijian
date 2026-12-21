import 'dart:async';

import 'package:flutter/scheduler.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';
import 'package:mob_nur_qc/core/utils/format.dart';
import 'package:mob_nur_qc/core/utils/parse_evidence_json.dart';
import 'package:mob_nur_qc/features/assess/sheet_page.dart';
import 'package:mob_nur_qc/core/widgets/qc_date_picker.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_ask_text.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:mob_nur_qc/core/widgets/qc_api_error.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog_input.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:mob_nur_qc/core/widgets/qc_form_bottom_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_half_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_combo_brace.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/check/check_plan_detail_view_model.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

part 'check_plan_score_section.dart';
part 'check_plan_issue_section.dart';
part 'check_plan_issue_card.dart';
part 'check_plan_add_issue_form.dart';

class CheckPlanDetailPage extends ConsumerStatefulWidget {
  const CheckPlanDetailPage({super.key, required this.id});

  final int id;

  @override
  ConsumerState<CheckPlanDetailPage> createState() => _CheckPlanDetailPageState();
}

class _CheckPlanDetailPageState extends ConsumerState<CheckPlanDetailPage> {
  CheckPlanDetailVm get _vm =>
      ref.read(checkPlanDetailVmProvider(widget.id).notifier);

  CheckPlanDetailUi get _ui => ref.watch(checkPlanDetailVmProvider(widget.id));

  bool get _busy => _ui.busy;

  Future<void> _run(Future<void> Function() op, {String ok = '完成'}) async {
    if (_busy) return;
    bool refreshed;
    try {
      refreshed = await _vm.runAndRefresh(op);
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    }
    if (!mounted) return;
    TToast.showSuccess(ok, context: context);
    if (!refreshed) {
      TToast.showText('数据已保存，刷新失败，请下拉刷新', context: context);
    }
  }

  Future<void> _cancelPlan(QcCheckPlan p) async {
    if (!_vm.canCancelPlan(p.status)) return;
    final inProgress = p.status == 'IN_PROGRESS';
    final ok = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: const Text('取消计划'),
        content: Text(
          inProgress
              ? '取消后将丢弃草稿打分，并取消已下发的护理交证/整改任务。确认取消？'
              : '确认取消该检查计划？',
        ),
        actions: const [
          TDialogAction(child: Text('返回'), result: false),
          TDialogAction(
            child: Text('取消计划'),
            role: TDialogActionRole.destructive,
            result: true,
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    await _run(() => _vm.cancelPlanApi(), ok: '已取消');
  }

  /// 对齐 PC：已完成问题直接点「有效 / 无效」，无效须填打回原因。
  Future<void> _followupIssue(
    QcCheckIssue server, {
    required String result,
  }) async {
    String? note;
    if (result == 'INEFFECTIVE') {
      note = await qcAskText(
        context,
        title: '打回原因',
        hint: '必填',
        required: true,
        emptyMessage: '请填写打回原因',
      );
      if (note == null || note.isEmpty || !mounted) return;
    }
    await _run(
      () => _vm.followupIssueApi(
        issueId: server.id,
        result: result,
        note: note,
      ),
      ok: result == 'EFFECTIVE' ? '已标为有效' : '已打回，责任人需重新完成',
    );
  }

  Future<void> _editRemark(CheckScoreDraft d) async {
    final ctrl = TextEditingController(text: d.remark);
    final ok = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: const Text('备注'),
        content: qcDialogInput(controller: ctrl, hintText: '可选'),
        actions: const [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(child: Text('确定'), role: TDialogActionRole.primary, result: true),
        ],
      ),
    );
    final text = ctrl.text;
    ctrl.dispose();
    if (ok == true) _vm.setScoreRemark(d, text);
  }

  Future<void> _removeIssue(QcCheckPlan p, CheckIssueDraft draft, int index) async {
    if (draft.id == null) {
      _vm.removeLocalIssueAt(index);
      return;
    }
    if (p.status != 'IMPROVING') {
      TToast.showText('仅整改中可删除问题', context: context);
      return;
    }
    final confirm = await qcShowDialog<bool>(
      context,
      dialog: const TDialog(
        title: Text('删除问题'),
        content: Text('确认删除该整改问题？已下发的护理待办将取消。'),
        actions: [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(
            child: Text('删除'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    );
    if (confirm != true || !mounted) return;
    await _run(() => _vm.deleteIssueApi(draft.id!), ok: '已删除');
  }

  Future<void> _submitCheck(QcCheckPlan p) async {
    final err = _vm.validateSubmit(p);
    if (err != null) {
      TToast.showText(err, context: context);
      return;
    }
    final confirm = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: const Text('提交检查'),
        content: Text(_vm.submitConfirmMessage(p)),
        actions: const [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(
            child: Text('提交'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    );
    if (confirm == true) {
      await _run(() => _vm.submitCheckApi(), ok: '已提交，进入整改');
    }
  }

  Future<void> _closeCheck(QcCheckPlan p) async {
    if (_busy || !_vm.canClose(p) || !mounted) return;
    final ok = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: Text(_vm.closeConfirmMessage(p)),
        actions: const [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(
            child: Text('确认完成'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    await _run(() => _vm.closeCheckApi(), ok: '检查已完成');
  }

  Future<void> _openEvidence({
    required QcCheckPlan p,
    required QcCheckEvidenceForm f,
    required int actionId,
    required String submitKind,
    bool readOnly = false,
  }) async {
    final cfg = parseEvidenceJson(f.config);
    if (cfg == null) {
      TToast.showText('证据配置缺失', context: context);
      return;
    }
    final initial = parseEvidenceJson(f.data);
    final alreadyDone = f.done == true ||
        _vm.localEvidenceDone.contains(_vm.evidenceDoneKey(actionId, f.key));
    final view = readOnly || alreadyDone;
    final formLabel = f.name.trim();
    final pageTitle = () {
      final isScore = submitKind == 'check-score-evidence';
      final scene = isScore ? '检查交证' : '整改交证';
      final head = view ? '查看$scene' : scene;
      if (formLabel.isEmpty || formLabel == '整改完成证据') return head;
      return '$head · $formLabel';
    }();
    final saved = await openSheetPage(
      context,
      sheetCode: 'QC_CHECK_EVIDENCE',
      sheetName: pageTitle,
      mode: view ? 'view' : 'edit',
      archiveOnly: true,
      sheetConfig: cfg,
      initialRecord: initial,
      submitKind: submitKind,
      evidenceKey: f.key,
      checkIssueId: actionId,
      checkPlanId: p.id,
      wardCode: p.wardCode,
    );
    if (!mounted) return;
    // 交证已由文书页直写接口；本地只拼 done，禁止整单重拉冲掉未保存评定
    if (saved && !view) {
      _vm.markEvidenceDone(actionId, f.key);
    }
  }

  Future<void> _openScoreEvidence({
    required QcCheckPlan p,
    required QcCheckScore s,
    required QcCheckEvidenceForm f,
    required bool editing,
  }) async {
    final self = _vm.isSelfScore(s);
    if (self && f.done != true) {
      TToast.showText('病区尚未交证（自查由护理端责任人执行）', context: context);
      return;
    }
    final canFill = !self && editing && f.done != true;
    await _openEvidence(
      p: p,
      f: f,
      actionId: s.id,
      submitKind: 'check-score-evidence',
      readOnly: !canFill,
    );
  }

  @override
  Widget build(BuildContext context) {
    final async = ref.watch(checkPlanProvider(widget.id));
    final td = context.tTheme;
    ref.listen(checkPlanProvider(widget.id), (prev, next) {
      next.whenData((p) {
        final editing =
            p.status == 'IN_PROGRESS' && (p.record?.status == 'DRAFT');
        _vm.hydrate(p, keepLocalScores: editing);
        // listen 在 build 之后；notify 触发下一帧带草稿
        SchedulerBinding.instance.addPostFrameCallback((_) {
          if (mounted) _vm.notifyUi();
        });
      });
    });
    return Scaffold(
      appBar: const QcAppBar(title: '检查执行'),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (p) {
          final rec = p.record;
          final editing =
              p.status == 'IN_PROGRESS' && (rec?.status == 'DRAFT');
          final improving = p.status == 'IMPROVING';
          // 首载不触发 ref.listen，须在此 hydrate 一次，否则 issueDrafts 为空
          // 导致整改问题卡不渲染（打分有服务端兜底故可见）。hydrate 有指纹防重入。
          _vm.hydrate(p, keepLocalScores: editing);
          final liveScore = rec == null
              ? null
              : (editing
                  ? _vm.liveScoreTotals(rec.scores)
                  : (got: rec.scoreGot, max: rec.scoreMax));
          return NursingPullRefresh(
            // 下拉刷新走 force 重灌指纹；hydrate 内保留未保存打分与本地交证标记
            onRefresh: () async {
              await _vm.refreshForce();
            },
            child: ListView(
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
              children: [
                _box(td, [
                  _line(td, '计划', p.title),
                  _line(td, '编号', p.planNo),
                  _lineTag(td, '状态', qcTag(p.statusLabel, color: qcCheckStatusColor(p.status))),
                  _line(td, '检查表', p.checklistName ?? '${p.checklistId}'),
                  _line(td, '病区', p.wardName ?? p.wardCode ?? ''),
                  _line(td, '计划日', p.plannedDate),
                  _line(td, '执行', p.assigneeName ?? p.assigneeEmpNo ?? ''),
                  if (rec != null && !editing && rec.passRate != null)
                    _line(td, '合格', '${rec.passRate}'),
                ]),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    if (p.status == 'PLANNED') ...[
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.fill,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: _busy
                            ? null
                            : () async {
                                final notify = await qcShowDialog<bool>(
                                  context,
                                  dialog: const TDialog(
                                    title: Text('启动检查'),
                                    content: Text('是否通知执行人？'),
                                    actions: [
                                      TDialogAction(
                                        child: Text('不通知'),
                                        result: false,
                                      ),
                                      TDialogAction(
                                        child: Text('通知并启动'),
                                        role: TDialogActionRole.primary,
                                        result: true,
                                      ),
                                    ],
                                  ),
                                );
                                if (notify == null || !mounted) return;
                                await _run(
                                  () async {
                                    await _vm.startPlanApi(notifyAssignee: notify);
                                  },
                                  ok: notify ? '已启动并通知' : '已启动',
                                );
                              },
                        child: const Text('启动'),
                      ),
                      if ((p.batchNo ?? '').trim().isNotEmpty)
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: _busy
                              ? null
                              : () async {
                                  final notify = await qcShowDialog<bool>(
                                    context,
                                    dialog: TDialog(
                                      title: const Text('整组启动'),
                                      content: Text(
                                        '将启动同批（${p.batchNo}）全部待执行计划，是否通知执行人？',
                                      ),
                                      actions: const [
                                        TDialogAction(
                                          child: Text('不通知'),
                                          result: false,
                                        ),
                                        TDialogAction(
                                          child: Text('通知并启动'),
                                          role: TDialogActionRole.primary,
                                          result: true,
                                        ),
                                      ],
                                    ),
                                  );
                                  if (notify == null || !mounted) return;
                                  await _run(
                                    () async {
                                      final r = await _vm.startBatchApi(batchNo: p.batchNo!, notifyAssignee: notify);
                                      if (!mounted) return;
                                      TToast.showText(
                                        '已启动 ${r.startedPlanIds.length} 条'
                                        '${r.skippedPlanIds.isEmpty ? '' : '，跳过 ${r.skippedPlanIds.length}'}',
                                        context: context,
                                      );
                                    },
                                    ok: '整组启动完成',
                                  );
                                },
                          child: const Text('整组启动'),
                        ),
                    ],
                    if (editing) ...[
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.outline,
                        onPressed: _busy
                            ? null
                            : () => _run(
                                  () => _vm.saveDraftApi(),
                                  ok: '已保存草稿',
                                ),
                        child: const Text('保存草稿'),
                      ),
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.fill,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: _busy ? null : () => _submitCheck(p),
                        child: const Text('提交完成'),
                      ),
                    ],
                    if (improving)
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.fill,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: (_busy || !_vm.canClose(p))
                            ? null
                            : () async {
                                await _closeCheck(p);
                              },
                        child: const Text('完成检查'),
                      ),
                    if (_vm.canCancelPlan(p.status))
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.outline,
                        colorPreset: TButtonColorPreset.danger,
                        onPressed: _busy ? null : () => _cancelPlan(p),
                        child: const Text('取消计划'),
                      ),
                  ],
                ),
                if (improving && !_vm.canClose(p)) ...[
                  const SizedBox(height: 6),
                  TText(
                    '有待整改问题时，须全部完成并评为有效后方可完成检查',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                ] else if (improving &&
                    _vm.canClose(p) &&
                    (p.record?.issues ?? const <QcCheckIssue>[]).isEmpty) ...[
                  const SizedBox(height: 6),
                  TText(
                    '无整改问题，点「完成检查」将弹出确认',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                ],
                if (rec != null) ...[
                  if (editing) ...[
                    const SizedBox(height: 12),
                    TInput(controller: _vm.summary, hintText: '检查小结（可选）'),
                  ],
                  // 整改中：问题优先；打分区收成摘要，减少下翻
                  if (improving) ...[
                    const SizedBox(height: 12),
                    _issueSectionHead(td, p, editing: false, improving: true),
                    const SizedBox(height: 6),
                    ..._issueSectionBody(td, p, rec, editing: false, improving: true),
                    const SizedBox(height: 12),
                    _scoreSectionCompact(
                      td,
                      p,
                      rec,
                      liveScore: liveScore,
                      editing: false,
                    ),
                  ] else ...[
                    const SizedBox(height: 12),
                    _scoreSectionCompact(
                      td,
                      p,
                      rec,
                      liveScore: liveScore,
                      editing: editing,
                    ),
                    const SizedBox(height: 12),
                    _issueSectionHead(td, p, editing: editing, improving: false),
                    const SizedBox(height: 6),
                    ..._issueSectionBody(
                      td,
                      p,
                      rec,
                      editing: editing,
                      improving: false,
                    ),
                  ],
                ],
              ],
            ),
          );
        },
      ),
    );
  }

  /// 打分/问题区共用的轻量容器（供 mixin 调用，须在 State 本体声明）。
  Widget _box(TThemeData td, List<Widget> children, {bool dense = false}) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: td.bgColorContainer,
        borderRadius: BorderRadius.circular(td.radiusLarge),
        border: Border.all(color: td.componentStroke, width: 0.5),
      ),
      child: Padding(
        padding: dense
            ? const EdgeInsets.symmetric(horizontal: 10, vertical: 2)
            : const EdgeInsets.all(12),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: children),
      ),
    );
  }

  Widget _lineTag(TThemeData td, String k, Widget tag) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          SizedBox(
            width: 72,
            child: TText(k, font: td.fontBodySmall, style: TextStyle(color: td.textColorSecondary)),
          ),
          tag,
        ],
      ),
    );
  }

  Widget _line(TThemeData td, String k, String v) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 4),
      child: Row(
        children: [
          SizedBox(
            width: 64,
            child: TText(k, font: td.fontBodySmall, style: TextStyle(color: td.textColorSecondary)),
          ),
          Expanded(child: TText(v, font: td.fontBodyMedium)),
        ],
      ),
    );
  }
}
