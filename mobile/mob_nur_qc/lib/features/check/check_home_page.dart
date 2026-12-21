import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/api/api_types.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/features/check/check_home_view_model.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';
import 'package:mob_nur_qc/core/utils/format.dart';
import 'package:mob_nur_qc/core/widgets/qc_date_picker.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:mob_nur_qc/core/widgets/qc_api_error.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog_input.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:mob_nur_qc/core/widgets/qc_form_bottom_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_half_sheet.dart';
import 'package:mob_nur_qc/core/widgets/qc_list_card.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

part 'check_home_create_form.dart';

const _planStatusOpts = <(String?, String)>[
  (null, '全部状态'),
  ('PLANNED', '待执行'),
  ('IN_PROGRESS', '执行中'),
  ('IMPROVING', '整改中'),
  ('DONE', '已完成'),
  ('CLOSED', '检查完成'),
  ('CANCELLED', '已取消'),
];


String _todayYmd() {
  final d = DateTime.now();
  final m = d.month.toString().padLeft(2, '0');
  final day = d.day.toString().padLeft(2, '0');
  return '${d.year}-$m-$day';
}

bool _isOverdue(QcCheckPlan p) {
  if (p.status != 'PLANNED') return false;
  final day = p.plannedDate.trim();
  if (day.length < 10) return false;
  return day.substring(0, 10).compareTo(_todayYmd()) < 0;
}

bool _isEarlyStart(String plannedDate) {
  final day = plannedDate.trim();
  if (day.length < 10) return false;
  return day.substring(0, 10).compareTo(_todayYmd()) > 0;
}

class _PlanGroup {
  _PlanGroup({
    required this.key,
    required this.batchNo,
    required this.title,
    required this.plannedDate,
    required this.checklistName,
    required this.plans,
  });

  final String key;
  final String? batchNo;
  final String title;
  final String plannedDate;
  final String? checklistName;
  final List<QcCheckPlan> plans;

  List<QcCheckPlan> get plannedPlans =>
      plans.where((p) => p.status == 'PLANNED').toList();

  int get plannedCount => plannedPlans.length;

  int get overdueCount => plans.where(_isOverdue).length;

  String get statusSummary {
    final counts = <String, int>{};
    for (final p in plans) {
      final label = p.statusLabel.trim().isNotEmpty ? p.statusLabel : p.status;
      counts[label] = (counts[label] ?? 0) + 1;
    }
    return counts.entries.map((e) => '${e.key} ${e.value}').join(' · ');
  }
}

/// 与 PC 一致：同 [batchNo] 为一组；无批次号则单计划一组。
List<_PlanGroup> _groupPlans(List<QcCheckPlan> source) {
  final map = <String, List<QcCheckPlan>>{};
  for (final p in source) {
    final batch = (p.batchNo ?? '').trim();
    final key = batch.isEmpty ? 'solo-${p.id}' : batch;
    (map[key] ??= []).add(p);
  }
  final groups = <_PlanGroup>[];
  for (final e in map.entries) {
    final sorted = [...e.value]..sort((a, b) => a.id.compareTo(b.id));
    final head = sorted.first;
    final batch = (head.batchNo ?? '').trim();
    groups.add(
      _PlanGroup(
        key: e.key,
        batchNo: batch.isEmpty ? null : batch,
        title: head.title,
        plannedDate: head.plannedDate,
        checklistName: head.checklistName,
        plans: sorted,
      ),
    );
  }
  groups.sort((a, b) {
    final da = a.plannedDate;
    final db = b.plannedDate;
    if (da != db) return db.compareTo(da);
    return (b.batchNo ?? b.key).compareTo(a.batchNo ?? a.key);
  });
  return groups;
}

class CheckHomePage extends ConsumerStatefulWidget {
  const CheckHomePage({super.key});

  @override
  ConsumerState<CheckHomePage> createState() => _CheckHomePageState();
}

class _CheckHomePageState extends ConsumerState<CheckHomePage> {

  @override
  Widget build(BuildContext context) {
    final status = ref.watch(checkPlanStatusProvider);
    final overdueOnly = ref.watch(checkOverdueOnlyProvider);
    final statusLabel =
        _planStatusOpts.firstWhere((e) => e.$1 == status, orElse: () => (null, '全部状态')).$2;
    return Scaffold(
      appBar: QcAppBar(
        actions: [
          qcFilterChip(
            label: statusLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '状态',
                options: _planStatusOpts,
              );
              if (picked == null) return;
              ref.read(checkPlanStatusProvider.notifier).state = picked.value;
            },
          ),
          qcFilterChip(
            label: overdueOnly ? '仅逾期未开 ✓' : '仅逾期未开',
            onTap: () {
              ref.read(checkOverdueOnlyProvider.notifier).state = !overdueOnly;
            },
          ),
          qcTextAction(label: '新建', onTap: _createPlan),
        ],
      ),
      body: const _PlansTab(),
    );
  }
}

class _PlanTargetRow {
  QcDeptLookup? ward;
  QcAssigneeOption? assignee;
}

QcDeptLookup? _findWard(List<QcDeptLookup> wards, String code) {
  final c = code.trim();
  if (c.isEmpty) return null;
  for (final w in wards) {
    if (w.code == c) return w;
  }
  return null;
}

class _PlansTab extends ConsumerWidget {
  const _PlansTab();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(checkPlansProvider);
    final overdueOnly = ref.watch(checkOverdueOnlyProvider);
    return async.when(
      loading: () => const Center(child: TLoading(size: 28)),
      error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
      data: (rows) {
        final source = overdueOnly ? rows.where(_isOverdue).toList() : rows;
        final groups = _groupPlans(source);
        final emptyText = overdueOnly ? '暂无逾期未开计划' : '暂无计划';
        return NursingPullRefresh(
          onRefresh: () async => ref.invalidate(checkPlansProvider),
          child: groups.isEmpty
              ? ListView(
                  physics: const AlwaysScrollableScrollPhysics(),
                  children: [
                    SizedBox(
                      height: 160,
                      child: Center(child: TEmpty(emptyText: emptyText)),
                    ),
                  ],
                )
              : ListView.separated(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(8, 8, 8, 16),
                  itemCount: groups.length,
                  separatorBuilder: (_, _) => const SizedBox(height: 8),
                  itemBuilder: (context, i) => _PlanGroupCard(group: groups[i]),
                ),
        );
      },
    );
  }
}

class _PlanGroupCard extends ConsumerWidget {
  const _PlanGroupCard({required this.group});

  final _PlanGroup group;

  Future<void> _startGroup(BuildContext context, WidgetRef ref) async {
    final planned = group.plannedPlans;
    if (planned.isEmpty) {
      TToast.showText('该检查组没有待执行病区', context: context);
      return;
    }

    if (_isEarlyStart(group.plannedDate)) {
      final earlyOk = await qcShowDialog<bool>(
        context,
        dialog: TDialog(
          title: const Text('提前开始'),
          content: Text(
            '计划检查日为 ${group.plannedDate.length >= 10 ? group.plannedDate.substring(0, 10) : group.plannedDate}，今天尚未到日。确认提前开始？',
          ),
          actions: const [
            TDialogAction(child: Text('取消'), result: false),
            TDialogAction(
              child: Text('提前开始'),
              role: TDialogActionRole.primary,
              result: true,
            ),
          ],
        ),
      );
      if (earlyOk != true || !context.mounted) return;
    }

    final batch = (group.batchNo ?? '').trim();
    final isBatch = batch.isNotEmpty && planned.length > 1;
    final wardLabels = planned
        .map((p) => (p.wardName ?? p.wardCode ?? '—').trim())
        .where((s) => s.isNotEmpty)
        .join('、');

    // 右上角关闭 → null；不通知 → false；通知并启动 → true
    final notify = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: Text(isBatch ? '整组开始' : '开始检查'),
        content: Text(
          isBatch
              ? '将启动同批（$batch）共 ${planned.length} 个病区：$wardLabels\n是否通知执行人？'
              : '开始「${group.title}」（$wardLabels）？\n是否通知执行人？',
        ),
        actions: const [
          TDialogAction(child: Text('不通知'), result: false),
          TDialogAction(
            child: Text('通知并启动'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    );
    if (notify == null || !context.mounted) return;

    try {
      final vm = ref.read(checkHomeVmProvider.notifier);
      if (batch.isNotEmpty) {
        final r = await vm.startCheckBatch(
          batchNo: batch,
          notifyAssignee: notify,
        );
        if (!context.mounted) return;
        TToast.showSuccess(
          notify
              ? '已开始 ${r.startedPlanIds.length} 个病区并通知执行人'
              : '已开始 ${r.startedPlanIds.length} 个病区检查',
          context: context,
        );
      } else {
        final only = planned.first;
        await vm.startCheckPlan(planId: only.id, notifyAssignee: notify);
        if (!context.mounted) return;
        TToast.showSuccess(
          notify ? '已开始检查并通知执行人' : '已开始检查',
          context: context,
        );
        context.push('/check/plans/${only.id}');
      }
      ref.invalidate(checkPlansProvider);
    } on ApiException catch (e) {
      if (context.mounted) qcShowApiError(context, e);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final td = context.tTheme;
    final overdueN = group.overdueCount;
    final plannedN = group.plannedCount;
    return QcListCard(
      borderColor: overdueN > 0 ? td.errorColor : null,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Expanded(
                child: TText(
                  group.title,
                  font: td.fontTitleSmall,
                  style: const TextStyle(fontWeight: FontWeight.w600),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              if (overdueN > 0) ...[
                const SizedBox(width: 6),
                qcTag('逾期未开 $overdueN', color: TTagColorPreset.danger),
              ],
              if (plannedN > 0) ...[
                const SizedBox(width: 6),
                GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: () => _startGroup(context, ref),
                  child: TText(
                    plannedN > 1 ? '整组开始（$plannedN）' : '开始',
                    font: td.fontBodyMedium,
                    style: TextStyle(color: td.brandColor),
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 4),
          TText(
            [
              if (group.batchNo != null) '组 ${group.batchNo}',
              group.plannedDate,
              group.checklistName ?? '',
              '${group.plans.length} 个病区',
              group.statusSummary,
            ].where((s) => s.trim().isNotEmpty).join(' · '),
            font: td.fontBodySmall,
            style: TextStyle(color: td.textColorSecondary),
          ),
          const SizedBox(height: 8),
          for (var i = 0; i < group.plans.length; i++) ...[
            if (i > 0) Divider(height: 1, thickness: 0.5, color: td.componentStroke),
            _PlanWardRow(plan: group.plans[i]),
          ],
        ],
      ),
    );
  }
}

class _PlanWardRow extends StatelessWidget {
  const _PlanWardRow({required this.plan});

  final QcCheckPlan plan;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final overdue = _isOverdue(plan);
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => context.push('/check/plans/${plan.id}'),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 10),
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  TText(
                    plan.wardName ?? plan.wardCode ?? '—',
                    font: td.fontBodyMedium,
                    style: const TextStyle(fontWeight: FontWeight.w500),
                  ),
                  const SizedBox(height: 2),
                  TText(
                    [
                      plan.planNo,
                      if ((plan.assigneeName ?? '').isNotEmpty) plan.assigneeName!,
                    ].join(' · '),
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                ],
              ),
            ),
            Wrap(
              spacing: 4,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                if (overdue) qcTag('逾期', color: TTagColorPreset.danger),
                qcTag(plan.statusLabel, color: qcCheckStatusColor(plan.status)),
                Icon(
                  Icons.chevron_right,
                  size: 18,
                  color: td.textColorPlaceholder,
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

