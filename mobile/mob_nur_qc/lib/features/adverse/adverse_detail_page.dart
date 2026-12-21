import 'dart:async';

import 'package:flutter/scheduler.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';
import 'package:mob_nur_qc/core/utils/format.dart';
import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:mob_nur_qc/core/utils/parse_evidence_json.dart';
import 'package:mob_nur_qc/features/adverse/adverse_detail_view_model.dart';
import 'package:mob_nur_qc/features/assess/sheet_page.dart';
import 'package:mob_nur_qc/core/widgets/qc_date_picker.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:mob_nur_qc/core/widgets/qc_api_error.dart';
import 'package:mob_nur_qc/core/widgets/qc_ask_text.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog_input.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:mob_nur_qc/core/widgets/qc_form_bottom_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_half_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_combo_brace.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

part 'adverse_detail_action_form.dart';
part 'adverse_detail_actions_section.dart';

class AdverseDetailPage extends ConsumerStatefulWidget {
  const AdverseDetailPage({super.key, required this.id});

  final int id;

  @override
  ConsumerState<AdverseDetailPage> createState() => _AdverseDetailPageState();
}

class _AdverseDetailPageState extends ConsumerState<AdverseDetailPage> {
  AdverseDetailVm get _vm =>
      ref.read(adverseDetailVmProvider(widget.id).notifier);

  AdverseDetailUi get _ui => ref.watch(adverseDetailVmProvider(widget.id));

  bool get _busy => _ui.busy;

  Future<void> _run(
    Future<void> Function() op, {
    String ok = '已保存',
    bool resetRcaDraft = true,
  }) async {
    if (_busy) return;
    _vm.notifyUi(busy: true);
    try {
      await op();
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
      return;
    } finally {
      if (mounted) _vm.notifyUi(busy: false);
    }
    // 写已成功：先提示成功，刷新失败仅提示刷新，不掩盖写成功
    if (mounted) TToast.showSuccess(ok, context: context);
    try {
      // RCA 保存：本地控制器已是刚提交内容，勿用旧详情灌空（见 Vm.refresh）
      await _vm.refresh(resetRcaDraft: resetRcaDraft);
    } catch (_) {
      if (mounted) TToast.showText('数据已保存，刷新失败，请下拉刷新', context: context);
    }
  }

  Future<String?> _askText(
    String title, {
    String hint = '',
    bool required = false,
    String emptyMessage = '请填写内容',
  }) {
    return qcAskText(
      context,
      title: title,
      hint: hint,
      required: required,
      emptyMessage: emptyMessage,
    );
  }

  Future<void> _openPreview(Map<String, dynamic> preview, {String title = '文书预览'}) async {
    if (preview['available'] != true) {
      TToast.showText('${preview['message'] ?? '暂无文书'}', context: context);
      return;
    }
    final cfg = preview['config'];
    final rec = preview['record'];
    if (cfg is! Map) {
      TToast.showText('文书配置缺失', context: context);
      return;
    }
    final sheetCode = (cfg['code'] ?? 'PREVIEW').toString();
    final engineRec = _vm.assessmentToEngineRecord(rec);
    final recMap = rec is Map ? Map<String, dynamic>.from(rec) : null;
    final recordId = '${recMap?['id'] ?? ''}'.trim();
    final cureNo = '${recMap?['cureNo'] ?? ''}'.trim();
    final patientId = '${recMap?['patientId'] ?? ''}'.trim();
    final visitId = '${recMap?['visitId'] ?? ''}'.trim();
    await openSheetPage(
      context,
      sheetCode: sheetCode,
      sheetName: title,
      mode: 'view',
      archiveOnly: true,
      sheetConfig: cfg.cast<String, dynamic>(),
      initialRecord: engineRec,
      recordId: recordId.isEmpty ? null : recordId,
      cureNo: cureNo,
      patientId: patientId.isEmpty ? null : patientId,
      visitId: visitId.isEmpty ? null : visitId,
    );
  }

  Future<void> _viewSource() async {
    try {
      final preview = await _vm.getSourceSheetPreview();
      if (!mounted) return;
      await _openPreview(preview, title: '源文书');
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
    }
  }

  /// RCA 灌入：离开 build，避免每次 rebuild 副作用。
  Future<void> _bootstrapDetail(AdverseEvent ev) async {
    AdverseFishboneConfig? cfg;
    try {
      cfg = await _vm.getFishboneConfig();
    } catch (_) {}
    if (!mounted) return;
    _vm.hydrateRca(ev, cfg);
  }

  Future<void> _saveRca({required bool finalize}) async {
    if (!_vm.rcaHydrated) {
      TToast.showText('RCA 尚未加载完成，请稍后再保存', context: context);
      return;
    }
    if (finalize) {
      final err = _vm.validateFinalizeRca();
      if (err != null) {
        TToast.showText(err, context: context);
        return;
      }
    }
    await _run(
      () => _vm.saveRcaApi(finalize: finalize),
      ok: finalize ? 'RCA 已定稿，进入整改' : 'RCA 已保存',
      resetRcaDraft: false,
    );
  }


  @override
  Widget build(BuildContext context) {
    final async = ref.watch(adverseDetailProvider(widget.id));
    final td = context.tTheme;
    // 订阅 UI 以便 RCA 草稿 / busy 变更时重建
    _ui;
    ref.listen(adverseDetailProvider(widget.id), (prev, next) {
      next.whenData((ev) {
        // 同步灌入文本与 bone keys，避免首帧空草稿；cfg 异步补齐
        _vm.hydrateRca(ev, null);
        SchedulerBinding.instance.addPostFrameCallback((_) {
          if (!mounted) return;
          unawaited(_bootstrapDetail(ev));
        });
      });
    });
    return Scaffold(
      appBar: const QcAppBar(title: '事件详情'),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (ev) {
          return FutureBuilder<AdverseFishboneConfig>(
            future: _vm.getFishboneConfig(),
            builder: (context, snap) {
              final cfg = snap.data;
              return NursingPullRefresh(
                onRefresh: () => _vm.refresh(resetRcaDraft: true),
                child: ListView(
                  padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
                  children: [
                    _card(td, [
                      _kv(td, '编号', ev.eventNo),
                      _kvTag(td, '状态', qcTag(ev.statusLabel, color: qcAdverseStatusColor(ev.status))),
                      _kv(td, '类型', ev.eventTypeLabel),
                      _kv(td, '等级', ev.severityLabel),
                      _kv(td, '性质', ev.occurrenceKindLabel),
                      _kv(td, '病人', [
                        if ((ev.bedNo ?? '').isNotEmpty) '${ev.bedNo}',
                        if ((ev.patientName ?? '').isNotEmpty) ev.patientName!,
                        if ((ev.cureNo ?? '').isNotEmpty) ev.cureNo!,
                      ].join(' ')),
                      _kv(td, '病区', ev.wardName ?? ev.wardCode ?? ''),
                      _kv(td, '发生时间', formatDateTime(ev.occurredAt)),
                      _kv(td, '上报人', ev.reporterName),
                      _kv(td, '标题', ev.title),
                      _kv(td, '经过', ev.description),
                      if ((ev.immediateAction ?? '').isNotEmpty)
                        _kv(td, '即时处理', ev.immediateAction!),
                    ]),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: _busy ? null : _viewSource,
                          child: const Text('源文书'),
                        ),
                        if (ev.status == 'SUBMITTED') ...[
                          TButton(
                            size: TButtonSize.small,
                            variant: TButtonVariant.fill,
                            colorPreset: TButtonColorPreset.primary,
                            onPressed: _busy
                                ? null
                                : () => _run(
                                      () => _vm.startAnalysisApi(),
                                      ok: '已进入分析',
                                    ),
                            child: const Text('进入分析'),
                          ),
                          TButton(
                            size: TButtonSize.small,
                            variant: TButtonVariant.outline,
                            onPressed: _busy
                                ? null
                                : () async {
                                    final c = await _askText(
                                      '退回原因',
                                      hint: '必填',
                                      required: true,
                                      emptyMessage: '请填写退回原因',
                                    );
                                    if (c == null || c.isEmpty) return;
                                    await _run(
                                      () => _vm.returnEventApi(c),
                                      ok: '已退回',
                                    );
                                  },
                            // 12b-H6：实际执行退回上报人，文案须为「退回」而非「退出」
                            child: const Text('退回'),
                          ),
                        ],
                        if (ev.status == 'IMPROVING')
                          TButton(
                            size: TButtonSize.small,
                            variant: TButtonVariant.fill,
                            colorPreset: TButtonColorPreset.primary,
                            onPressed: _busy
                                ? null
                                : () async {
                                    final ok = await qcShowDialog<bool>(
                                      context,
                                      dialog: const TDialog(
                                        title: Text('结案'),
                                        content: Text('确认结案？'),
                                        actions: [
                                          TDialogAction(
                                            child: Text('取消'),
                                            result: false,
                                          ),
                                          TDialogAction(
                                            child: Text('确认结案'),
                                            role: TDialogActionRole.primary,
                                            result: true,
                                          ),
                                        ],
                                      ),
                                    );
                                    if (ok != true || !mounted) return;
                                    await _run(
                                      () => _vm.closeEventApi(),
                                      ok: '已结案',
                                    );
                                  },
                            child: const Text('结案'),
                          ),
                      ],
                    ),
                    // 与 PC 一致：仅分析中且未定稿可编；整改/结案只读保留鱼骨
                    if (ev.status == 'ANALYZING' || ev.rca != null) ...[
                      const SizedBox(height: 12),
                      TText('根因分析', font: td.fontTitleSmall),
                      const SizedBox(height: 4),
                      TText(
                        '鱼骨图为根因分析产物，定稿后在整改、结案阶段仍可查阅。',
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.textColorSecondary),
                      ),
                      const SizedBox(height: 6),
                      Builder(
                        builder: (context) {
                          final rcaEditable =
                              ev.status == 'ANALYZING' && ev.rca?.finalized != true;
                          return _card(td, [
                            if (cfg != null) ...[
                              for (final cat in cfg.categories) ...[
                                TText(cat.name, font: td.fontBodySmall),
                                const SizedBox(height: 4),
                                Wrap(
                                  spacing: 6,
                                  runSpacing: 4,
                                  children: [
                                    for (var i = 0;
                                        i < (_vm.fishbone[cat.code]?.length ?? 0);
                                        i++)
                                      qcTag(
                                        _vm.fishbone[cat.code]![i],
                                        color: TTagColorPreset.primary,
                                        onClose: rcaEditable
                                            ? () => _vm.removeFishboneFactor(
                                                  cat.code,
                                                  i,
                                                )
                                            : null,
                                      ),
                                    if ((_vm.fishbone[cat.code] ??
                                            const <String>[])
                                        .isEmpty)
                                      TText(
                                        '暂无因素',
                                        font: td.fontBodySmall,
                                        style: TextStyle(
                                          color: td.textColorPlaceholder,
                                        ),
                                      ),
                                  ],
                                ),
                                if (rcaEditable) ...[
                                  if (_vm
                                      .presetFactors(cfg, cat.code)
                                      .isNotEmpty) ...[
                                    const SizedBox(height: 4),
                                    Wrap(
                                      spacing: 4,
                                      runSpacing: 4,
                                      children: [
                                        for (final pre
                                            in _vm.presetFactors(cfg, cat.code))
                                          TButton(
                                            size: TButtonSize.extraSmall,
                                            variant: TButtonVariant.outline,
                                            onPressed: (_vm.fishbone[cat.code] ??
                                                        const [])
                                                    .contains(pre)
                                                ? null
                                                : () => _vm.addFishbonePreset(
                                                      cat.code,
                                                      pre,
                                                    ),
                                            child: Text(pre),
                                          ),
                                      ],
                                    ),
                                  ],
                                  const SizedBox(height: 4),
                                  Row(
                                    children: [
                                      Expanded(
                                        child: qcDialogInput(
                                          controller:
                                              _vm.fishboneDrafts.putIfAbsent(
                                            cat.code,
                                            TextEditingController.new,
                                          ),
                                          hintText: '添加${cat.name}因素',
                                        ),
                                      ),
                                      const SizedBox(width: 6),
                                      TButton(
                                        size: TButtonSize.small,
                                        variant: TButtonVariant.outline,
                                        colorPreset:
                                            TButtonColorPreset.primary,
                                        onPressed: () =>
                                            _vm.addFishboneFactor(cat.code),
                                        child: const Text('添加'),
                                      ),
                                    ],
                                  ),
                                ],
                                const SizedBox(height: 10),
                              ],
                            ],
                            if (rcaEditable) ...[
                              Theme(
                                data: Theme.of(context).copyWith(
                                  extensions:
                                      const <ThemeExtension<dynamic>>[
                                    TInputThemeData(
                                      contentPadding: EdgeInsets.symmetric(
                                        horizontal: 0,
                                        vertical: 6,
                                      ),
                                    ),
                                  ],
                                ),
                                child: Column(
                                  crossAxisAlignment:
                                      CrossAxisAlignment.stretch,
                                  children: [
                                    qcFieldLabel('复核说明'),
                                    TInput(
                                      controller: _vm.review,
                                      hintText: '选填',
                                    ),
                                    const SizedBox(height: 8),
                                    qcFieldLabel('直接原因', required: true),
                                    TInput(
                                      controller: _vm.direct,
                                      hintText: '定稿必填',
                                    ),
                                    const SizedBox(height: 8),
                                    qcFieldLabel('根本原因', required: true),
                                    TInput(
                                      controller: _vm.root,
                                      hintText: '定稿必填，可从鱼骨汇总',
                                    ),
                                  ],
                                ),
                              ),
                              if (cfg != null) ...[
                                const SizedBox(height: 4),
                                TButton(
                                  size: TButtonSize.small,
                                  variant: TButtonVariant.text,
                                  onPressed: () {
                                    final has = cfg.categories.any(
                                      (cat) => (_vm.fishbone[cat.code] ??
                                              const <String>[])
                                          .any((f) => f.trim().isNotEmpty),
                                    );
                                    if (!has) {
                                      TToast.showText(
                                        '请先添加鱼骨因素',
                                        context: context,
                                      );
                                      return;
                                    }
                                    _vm.applyFishboneToRoot(cfg);
                                    TToast.showSuccess(
                                      '已汇总到根本原因',
                                      context: context,
                                    );
                                  },
                                  child: const Text('从鱼骨汇总到根本原因'),
                                ),
                              ],
                              const SizedBox(height: 8),
                              qcFieldLabel('责任归属', required: true),
                              TButton(
                                size: TButtonSize.small,
                                variant: TButtonVariant.outline,
                                onPressed: () async {
                                  String? picked;
                                  final done = Completer<void>();
                                  TActionSheet.showList<String>(
                                    context,
                                    subtitle: '责任归属',
                                    cancelText: '取消',
                                    items: [
                                      for (final o in adverseRespOptions)
                                        TActionSheetItem(
                                          value: o.$1,
                                          label: o.$2,
                                        ),
                                    ],
                                    onSelected: (it) => picked = it.value,
                                    onClosed: () {
                                      if (!done.isCompleted) done.complete();
                                    },
                                  );
                                  await done.future;
                                  dismissSoftKeyboard();
                                  if (picked != null) {
                                    _vm.setResponsibility(picked!);
                                  }
                                },
                                child: Text(_vm.respLabel(_vm.responsibility)),
                              ),
                              const SizedBox(height: 8),
                              Row(
                                children: [
                                  Expanded(
                                    child: TButton(
                                      size: TButtonSize.medium,
                                      variant: TButtonVariant.outline,
                                      onPressed: _busy
                                          ? null
                                          : () =>
                                              _saveRca(finalize: false),
                                      child: const Text('保存草稿'),
                                    ),
                                  ),
                                  const SizedBox(width: 8),
                                  Expanded(
                                    child: TButton(
                                      size: TButtonSize.medium,
                                      variant: TButtonVariant.fill,
                                      colorPreset:
                                          TButtonColorPreset.primary,
                                      onPressed: _busy
                                          ? null
                                          : () =>
                                              _saveRca(finalize: true),
                                      child: const Text('定稿进入整改'),
                                    ),
                                  ),
                                ],
                              ),
                            ] else if (ev.rca != null) ...[
                              _kv(
                                td,
                                '复核说明',
                                (ev.rca!.reviewSummary ?? '').trim().isEmpty
                                    ? ''
                                    : ev.rca!.reviewSummary!,
                              ),
                              _kv(
                                td,
                                '直接原因',
                                (ev.rca!.directCause ?? '').trim().isEmpty
                                    ? ''
                                    : ev.rca!.directCause!,
                              ),
                              _kv(
                                td,
                                '根本原因',
                                (ev.rca!.rootCause ?? '').trim().isEmpty
                                    ? ''
                                    : ev.rca!.rootCause!,
                              ),
                              _kv(
                                td,
                                '责任归属',
                                (ev.rca!.responsibilityLabel ?? '')
                                        .trim()
                                        .isNotEmpty
                                    ? ev.rca!.responsibilityLabel!
                                    : _vm.respLabel(
                                        ev.rca!.responsibility ??
                                            _vm.responsibility,
                                      ),
                              ),
                              _kv(
                                td,
                                '分析中',
                                (ev.rca!.analystName ?? '').trim().isEmpty
                                    ? ''
                                    : '${ev.rca!.analystName} · ${formatDateTime(ev.rca!.analyzedAt)}',
                              ),
                            ],
                          ]);
                        },
                      ),
                    ],
                    if (ev.status == 'IMPROVING' ||
                        ev.status == 'CLOSED' ||
                        (ev.actions ?? const <AdverseAction>[]).isNotEmpty) ...[
                      const SizedBox(height: 12),
                      Row(
                        children: [
                          Expanded(
                            child: TText('整改与追踪', font: td.fontTitleSmall),
                          ),
                          if (ev.status == 'IMPROVING')
                            TButton(
                              size: TButtonSize.small,
                              variant: TButtonVariant.outline,
                              onPressed: _busy ? null : _addAction,
                              child: const Text('添加措施'),
                            ),
                        ],
                      ),
                      if (ev.status == 'IMPROVING') ...[
                        const SizedBox(height: 4),
                        TText(
                          '措施完成后须点「随访」评为有效 / 部分有效 / 无效；无效或部分有效须填打回原因。全部评为有效后方可结案。',
                          font: td.fontBodySmall,
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                        if ((ev.actions ?? const <AdverseAction>[])
                            .any((a) => a.status == qcWorkPending))
                          Padding(
                            padding: const EdgeInsets.only(top: 4),
                            child: TText(
                              '还有未完成或已打回的措施，责任人改完并评为有效之前不能结案。',
                              font: td.fontBodySmall,
                              style: TextStyle(color: td.errorColor),
                            ),
                          ),
                        if ((ev.actions ?? const <AdverseAction>[])
                            .any((a) => a.status == qcWorkDone))
                          Padding(
                            padding: const EdgeInsets.only(top: 4),
                            child: TText(
                              '有措施已完成，请尽快「随访」必评。',
                              font: td.fontBodySmall,
                              style: TextStyle(color: td.errorColor),
                            ),
                          ),
                      ],
                      const SizedBox(height: 6),
                      for (final a in ev.actions ?? const <AdverseAction>[])
                        _actionCard(td, ev, a),
                    ],
                  ],
                ),
              );
            },
          );
        },
      ),
    );
  }


  Widget _card(TThemeData td, List<Widget> children) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: td.bgColorContainer,
        borderRadius: BorderRadius.circular(td.radiusLarge),
        border: Border.all(color: td.componentStroke, width: 0.5),
      ),
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: children),
      ),
    );
  }

  Widget _kvTag(TThemeData td, String k, Widget tag) {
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

  Widget _kv(TThemeData td, String k, String v) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 72,
            child: TText(k, font: td.fontBodySmall, style: TextStyle(color: td.textColorSecondary)),
          ),
          Expanded(child: TText(v.isEmpty ? '' : v, font: td.fontBodyMedium)),
        ],
      ),
    );
  }
}


