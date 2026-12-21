import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/utils/format.dart';
import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';
import 'package:mob_nur_qc/core/widgets/qc_date_picker.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:mob_nur_qc/core/widgets/qc_api_error.dart';
import 'package:mob_nur_qc/core/widgets/qc_ask_text.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:mob_nur_qc/core/widgets/qc_list_card.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/kpi/kpi_view_model.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';


String _pad2(int n) => n.toString().padLeft(2, '0');

String _currentYm([DateTime? d]) {
  final n = d ?? DateTime.now();
  return '${n.year}-${_pad2(n.month)}';
}

String _isoWeekKey([DateTime? d]) {
  final date = d ?? DateTime.now();
  // ISO: week with Thursday decides year; Monday start.
  final utc = DateTime.utc(date.year, date.month, date.day);
  final day = utc.weekday; // Mon=1..Sun=7
  final thursday = utc.add(Duration(days: 4 - day));
  final jan4 = DateTime.utc(thursday.year, 1, 4);
  final week1Monday = jan4.subtract(Duration(days: jan4.weekday - 1));
  final week = ((thursday.difference(week1Monday).inDays) ~/ 7) + 1;
  return '${thursday.year}-W${_pad2(week)}';
}

String _quarterKey([DateTime? d]) {
  final n = d ?? DateTime.now();
  final q = ((n.month - 1) ~/ 3) + 1;
  return '${n.year}-Q$q';
}

String _defaultKey(String type) {
  switch (type) {
    case 'WEEK':
      return _isoWeekKey();
    case 'QUARTER':
      return _quarterKey();
    case 'YEAR':
      return '${DateTime.now().year}';
    default:
      return _currentYm();
  }
}

String _typeLabel(String type) {
  switch (type) {
    case 'WEEK':
      return '按周';
    case 'QUARTER':
      return '按季';
    case 'YEAR':
      return '按年';
    default:
      return '按月';
  }
}

bool _validKey(String type, String key) {
  switch (type) {
    case 'WEEK':
      return RegExp(r'^\d{4}-W\d{2}$').hasMatch(key);
    case 'QUARTER':
      return RegExp(r'^\d{4}-Q[1-4]$').hasMatch(key);
    case 'YEAR':
      return RegExp(r'^\d{4}$').hasMatch(key);
    default:
      return RegExp(r'^\d{4}-\d{2}$').hasMatch(key);
  }
}

class KpiPage extends ConsumerStatefulWidget {
  const KpiPage({super.key});

  @override
  ConsumerState<KpiPage> createState() => _KpiPageState();
}

class _KpiPageState extends ConsumerState<KpiPage> {

  Future<void> _ensurePeriod() async {
    final user = ref.read(sessionProvider)?.user;
    final scopeWards = user?.dataScope.wards ?? const <String>[];
    Map<String, String> wardNames = {
      for (final c in scopeWards) c: c,
    };
    try {
      final depts = await ref.read(kpiVmProvider.notifier).listDeptLookups();
      for (final d in depts.where((e) => e.type.toUpperCase() == 'WARD')) {
        if (scopeWards.isEmpty || scopeWards.contains(d.code)) {
          wardNames[d.code] = d.name;
        }
      }
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    }
    final wards = wardNames.keys.toList();
    if (!mounted) return;
    if (wards.isEmpty) {
      TToast.showText('当前账号无病区范围，无法生成周期', context: context);
      return;
    }
    List<QcKpiIndicator> inds = const [];
    try {
      inds = await ref.read(kpiVmProvider.notifier).listIndicators();
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    }
    if (!mounted) return;
    if (inds.isEmpty) {
      TToast.showText('暂无启用指标', context: context);
      return;
    }
    var periodType = ref.read(kpiFilterTypeProvider) ?? 'MONTH';
    var periodKey = ref.read(kpiFilterKeyProvider) ?? _defaultKey(periodType);
    String ward = wards.first;
    final selected = <String>{for (final i in inds) i.code};
    final ok = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: const Text('生成核算'),
        content: StatefulBuilder(
          builder: (context, setLocal) {
            return SingleChildScrollView(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  qcFieldLabel('粒度', required: true),
                  TButton(
                    size: TButtonSize.small,
                    variant: TButtonVariant.outline,
                    onPressed: () async {
                      final picked = await pickFromActionSheet<String>(
                        context: context,
                        subtitle: '周期粒度',
                        options: const [
                          ('WEEK', '按周'),
                          ('MONTH', '按月'),
                          ('QUARTER', '按季'),
                          ('YEAR', '按年'),
                        ],
                      );
                      if (picked == null) return;
                      setLocal(() {
                        periodType = picked.value;
                        periodKey = _defaultKey(periodType);
                      });
                    },
                    child: Text(_typeLabel(periodType)),
                  ),
                  const SizedBox(height: 8),
                  qcFieldLabel('周期', required: true),
                  if (periodType == 'MONTH')
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.outline,
                      onPressed: () async {
                        final picked = await qcPickYm(
                          context,
                          title: '统计月',
                          initial: parseYmdOrNow(periodKey),
                        );
                        if (picked != null) setLocal(() => periodKey = formatYm(picked));
                      },
                      child: Text(periodKey),
                    )
                  else
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.outline,
                      onPressed: () async {
                        final text = await qcAskText(
                          context,
                          title: '周期键',
                          hint: periodType == 'WEEK'
                              ? 'YYYY-Www'
                              : periodType == 'QUARTER'
                                  ? 'YYYY-Qn'
                                  : 'YYYY',
                          initial: periodKey,
                        );
                        if (text == null) return;
                        final t = text.trim();
                        if (!_validKey(periodType, t)) {
                          if (context.mounted) {
                            TToast.showText('周期格式不正确', context: context);
                          }
                          return;
                        }
                        setLocal(() => periodKey = t);
                      },
                      child: Text(periodKey),
                    ),
                  const SizedBox(height: 8),
                  qcFieldLabel('病区', required: true),
                  TButton(
                    size: TButtonSize.small,
                    variant: TButtonVariant.outline,
                    onPressed: () async {
                      String? picked;
                      final done = Completer<void>();
                      TActionSheet.showList<String>(
                        context,
                        subtitle: '选择病区',
                        cancelText: '取消',
                        items: [
                          for (final w in wards)
                            TActionSheetItem(
                              value: w,
                              label: '${wardNames[w] ?? w}（$w）',
                            ),
                        ],
                        onSelected: (it) => picked = it.value,
                        onClosed: () {
                          if (!done.isCompleted) done.complete();
                        },
                      );
                      await done.future;
                      dismissSoftKeyboard();
                      if (picked != null) setLocal(() => ward = picked!);
                    },
                    child: Text('${wardNames[ward] ?? ward}（$ward）'),
                  ),
                  const SizedBox(height: 8),
                  qcFieldLabel('指标', required: true),
                  for (final ind in inds)
                    TCheckbox(
                      title: '${ind.label}（${ind.code}）',
                      value: selected.contains(ind.code),
                      showDivider: false,
                      onChanged: (v) {
                        setLocal(() {
                          if (v == true) {
                            selected.add(ind.code);
                          } else {
                            selected.remove(ind.code);
                          }
                        });
                      },
                    ),
                ],
              ),
            );
          },
        ),
        actions: const [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(child: Text('生成'), role: TDialogActionRole.primary, result: true),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    if (!_validKey(periodType, periodKey)) {
      TToast.showText('周期格式不正确', context: context);
      return;
    }
    if (selected.isEmpty) {
      TToast.showText('请至少选择一个指标', context: context);
      return;
    }
    try {
      final id = await ref.read(kpiVmProvider.notifier).ensurePeriod({
        'periodType': periodType,
        'periodKey': periodKey,
        'wardCode': ward,
        'indicatorCodes': selected.toList(),
      });
      if (!mounted) return;
      TToast.showSuccess('已生成并核算', context: context);
      ref.read(kpiFilterTypeProvider.notifier).state = periodType;
      ref.read(kpiFilterKeyProvider.notifier).state = periodKey;
      ref.invalidate(kpiPeriodsProvider);
      if (!mounted) return;
      await context.push('/kpi/$id');
      ref.invalidate(kpiPeriodsProvider);
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final type = ref.watch(kpiFilterTypeProvider);
    final key = ref.watch(kpiFilterKeyProvider);
    final filterLabel = type == null
        ? '全部周期'
        : '${_typeLabel(type)}${key == null || key.isEmpty ? '' : ' $key'}';
    // 移动端只做核算周期；目标阈值 / 指标公式在质控 PC
    return Scaffold(
      appBar: QcAppBar(
        actions: [
          qcFilterChip(
            label: filterLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '筛选粒度',
                options: const [
                  (null, '全部周期'),
                  ('WEEK', '按周'),
                  ('MONTH', '按月'),
                  ('QUARTER', '按季'),
                  ('YEAR', '按年'),
                ],
              );
              if (picked == null) return;
              if (picked.value == null) {
                ref.read(kpiFilterTypeProvider.notifier).state = null;
                ref.read(kpiFilterKeyProvider.notifier).state = null;
                return;
              }
              final t = picked.value!;
              ref.read(kpiFilterTypeProvider.notifier).state = t;
              final ctx = context;
              if (!ctx.mounted) return;
              if (t == 'MONTH') {
                final month = await qcPickYm(
                  ctx,
                  title: '筛选月份',
                  initial: parseYmdOrNow(key ?? _currentYm()),
                );
                if (!ctx.mounted || month == null) return;
                ref.read(kpiFilterKeyProvider.notifier).state = formatYm(month);
              } else {
                final text = await qcAskText(
                  ctx,
                  title: '周期键',
                  hint: t == 'WEEK'
                      ? 'YYYY-Www'
                      : t == 'QUARTER'
                          ? 'YYYY-Qn'
                          : 'YYYY',
                  initial: key ?? _defaultKey(t),
                );
                if (!ctx.mounted || text == null) return;
                final k = text.trim();
                if (!_validKey(t, k)) {
                  TToast.showText('周期格式不正确', context: ctx);
                  return;
                }
                ref.read(kpiFilterKeyProvider.notifier).state = k;
              }
            },
          ),
          qcTextAction(label: '生成核算', onTap: _ensurePeriod),
        ],
      ),
      body: const _PeriodsTab(),
    );
  }
}

class _PeriodsTab extends ConsumerWidget {
  const _PeriodsTab();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(kpiPeriodsProvider);
    final td = context.tTheme;
    return async.when(
      loading: () => const Center(child: TLoading(size: 28)),
      error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
      data: (rows) => NursingPullRefresh(
        onRefresh: () async => ref.invalidate(kpiPeriodsProvider),
        child: rows.isEmpty
            ? ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: const [
                  SizedBox(height: 160, child: Center(child: TEmpty(emptyText: '暂无指标周期')))
                ],
              )
            : ListView.separated(
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.fromLTRB(8, 8, 8, 16),
                itemCount: rows.length,
                separatorBuilder: (_, _) => const SizedBox(height: 8),
                itemBuilder: (context, i) {
                  final p = rows[i];
                  return QcListCard(
                    onTap: () async {
                      await context.push('/kpi/${p.id}');
                      ref.invalidate(kpiPeriodsProvider);
                    },
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          children: [
                            Expanded(
                              child: TText(
                                '${p.periodTitle} · ${p.wardName ?? p.wardCode}',
                                font: td.fontTitleSmall,
                                style: const TextStyle(fontWeight: FontWeight.w600),
                              ),
                            ),
                            qcTag(p.statusLabel, color: qcKpiStatusColor(p.status)),
                          ],
                        ),
                        const SizedBox(height: 6),
                        TText(
                          '预警 ${p.alertCount} · 指标 ${p.valueCount}',
                          font: td.fontBodySmall,
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                      ],
                    ),
                  );
                },
              ),
      ),
    );
  }
}

final _kpiPeriodBusy = <int>{};

class KpiPeriodDetailPage extends ConsumerWidget {
  const KpiPeriodDetailPage({super.key, required this.id});

  final int id;

  Future<void> _run(
    BuildContext context,
    WidgetRef ref,
    Future<void> Function() op, {
    String ok = '完成',
  }) async {
    if (!_kpiPeriodBusy.add(id)) return;
    try {
      await op();
      if (context.mounted) TToast.showSuccess(ok, context: context);
      ref.invalidate(kpiPeriodDetailProvider(id));
    } on ApiException catch (e) {
      if (context.mounted) qcShowApiError(context, e);
    } finally {
      _kpiPeriodBusy.remove(id);
    }
  }

  Future<void> _adjust(BuildContext context, WidgetRef ref, QcKpiPeriod p, QcKpiValue v) async {
    final nCtrl = TextEditingController(text: '${v.numerator}');
    final dCtrl = TextEditingController(text: '${v.denominator}');
    final noteCtrl = TextEditingController(text: v.note ?? '');
    BuildContext? dialogCtx;
    final ok = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: Text('调数 · ${v.indicatorName}'),
        content: Builder(
          builder: (ctx) {
            dialogCtx = ctx;
            return Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                qcFieldLabel('分子', required: true),
                TInput(controller: nCtrl, hintText: '必填'),
                const SizedBox(height: 8),
                qcFieldLabel('分母', required: true),
                TInput(controller: dCtrl, hintText: '必填'),
                const SizedBox(height: 8),
                qcFieldLabel('备注'),
                TInput(controller: noteCtrl, hintText: '选填'),
              ],
            );
          },
        ),
        actions: [
          const TDialogAction(child: Text('取消'), result: false),
          qcDialogConfirmAction(
            label: '保存',
            dialogContext: () => dialogCtx,
            validate: () {
              final n = num.tryParse(nCtrl.text.trim());
              final d = num.tryParse(dCtrl.text.trim());
              if (n == null || d == null) return '请填写有效的分子与分母';
              if (n < 0 || d < 0) return '分子分母不能为负';
              return null;
            },
          ),
        ],
      ),
    );
    final n = num.tryParse(nCtrl.text.trim());
    final d = num.tryParse(dCtrl.text.trim());
    final note = noteCtrl.text.trim();
    nCtrl.dispose();
    dCtrl.dispose();
    noteCtrl.dispose();
    if (ok != true || n == null || d == null || !context.mounted) return;
    await _run(
      context,
      ref,
      () => ref.read(kpiVmProvider.notifier).adjustValue(p.id, v.indicatorCode, {
        'numerator': n,
        'denominator': d,
        if (note.isNotEmpty) 'note': note,
      }),
      ok: '已调整',
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(kpiPeriodDetailProvider(id));
    final td = context.tTheme;
    return Scaffold(
      appBar: const QcAppBar(title: '指标周期'),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (p) => NursingPullRefresh(
          onRefresh: () async => ref.invalidate(kpiPeriodDetailProvider(id)),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
            children: [
              QcListCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    TText(
                      '${p.periodTitle} · ${p.wardName ?? p.wardCode}',
                      font: td.fontTitleSmall,
                      style: const TextStyle(fontWeight: FontWeight.w600),
                    ),
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 6,
                      runSpacing: 4,
                      children: [
                        qcTag(p.statusLabel, color: qcKpiStatusColor(p.status)),
                        qcTag(
                          p.alertCount > 0 ? '预警 ${p.alertCount}' : '无预警',
                          color: p.alertCount > 0
                              ? TTagColorPreset.danger
                              : TTagColorPreset.defaultTheme,
                        ),
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  if (p.status != 'CONFIRMED')
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.outline,
                      onPressed: () => _run(
                        context,
                        ref,
                        () => ref.read(kpiVmProvider.notifier).recalc(id),
                        ok: '已重新核算',
                      ),
                      child: const Text('重新核算'),
                    ),
                  if (p.status != 'CONFIRMED')
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.fill,
                      colorPreset: TButtonColorPreset.primary,
                      onPressed: () async {
                        final ok = await qcShowDialog<bool>(
                          context,
                          dialog: const TDialog(
                            title: Text('确认发布？'),
                            content: Text('确认后护理端可见超标关注；草稿方可再改需先重开'),
                            actions: [
                              TDialogAction(child: Text('取消'), result: false),
                              TDialogAction(
                                child: Text('确认'),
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
                          () => ref.read(kpiVmProvider.notifier).confirm(id),
                          ok: '已确认发布',
                        );
                      },
                      child: const Text('确认发布'),
                    ),
                  if (p.status == 'CONFIRMED')
                    TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.outline,
                      onPressed: () async {
                        final ok = await qcShowDialog<bool>(
                          context,
                          dialog: const TDialog(
                            title: Text('重开为草稿？'),
                            content: Text('护理端超标关注将不再展示本周期已确认结果，直至再次确认'),
                            actions: [
                              TDialogAction(child: Text('取消'), result: false),
                              TDialogAction(
                                child: Text('重开'),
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
                          () => ref.read(kpiVmProvider.notifier).reopen(id),
                          ok: '已重开',
                        );
                      },
                      child: const Text('重开草稿'),
                    ),
                ],
              ),
              const SizedBox(height: 12),
              for (final v in p.values)
                Padding(
                  padding: const EdgeInsets.only(bottom: 8),
                  child: QcListCard(
                    borderColor: v.alert ? td.errorColor : null,
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Row(
                          children: [
                            Expanded(
                              child: TText(
                                v.indicatorName,
                                font: td.fontBodyLarge,
                                style: const TextStyle(fontWeight: FontWeight.w600),
                              ),
                            ),
                            if (v.alert)
                              qcTag('预警', color: TTagColorPreset.danger),
                          ],
                        ),
                        const SizedBox(height: 6),
                        TText(
                          [
                            '${v.numerator} / ${v.denominator}',
                            if (v.rate != null) '${v.rate}',
                            v.unitLabel,
                            v.sourceLabel,
                            if (v.targetValue != null) '目标 ${v.targetValue}',
                          ].join(' · '),
                          font: td.fontBodySmall,
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                        if (p.status != 'CONFIRMED')
                          Align(
                            alignment: Alignment.centerRight,
                            child: TButton(
                              size: TButtonSize.small,
                              variant: TButtonVariant.text,
                              onPressed: () => _adjust(context, ref, p, v),
                              child: const Text('调数'),
                            ),
                          ),
                      ],
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

