import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/models/qc_todo_models.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

part 'qc_task_blocks.dart';
part 'qc_task_cards.dart';
part 'qc_task_adverse_cards.dart';
part 'qc_tasks_view_model.dart';

class QcTasksPage extends ConsumerStatefulWidget {
  const QcTasksPage({super.key});

  @override
  ConsumerState<QcTasksPage> createState() => _QcTasksPageState();
}

class _QcTasksPageState extends ConsumerState<QcTasksPage> {
  Future<void> _reload() => ref.read(qcTasksProvider.notifier).refresh();

  Future<bool> _openQcSheet(QcSheetRequest request) => openSheetPage(
    context,
    sheetCode: request.sheetCode,
    sheetName: request.sheetName,
    cureNo: request.cureNo,
    accessPermission: request.accessPermission,
    mode: request.mode ?? 'new',
    archiveOnly: request.archiveOnly,
    sheetConfig: request.sheetConfig,
    initialRecord: request.initialRecord,
    checkIssueId: request.checkIssueId,
    adverseActionId: request.adverseActionId,
    evidenceKey: request.evidenceKey,
    submitKind: request.submitKind,
    wardCode: request.wardCode,
  );

  void _showOutcome(QcTaskRunOutcome outcome) {
    if (mounted && outcome.completed) TToast.showText('已完成', context: context);
  }

  Future<void> _runCheck(QcCheckPendingLine line) async {
    try {
      _showOutcome(
        await ref
            .read(qcTasksProvider.notifier)
            .runCheck(line, openSheet: _openQcSheet),
      );
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
    }
  }

  Future<void> _runCheckSelf(QcCheckItemPendingLine line) async {
    try {
      await ref
          .read(qcTasksProvider.notifier)
          .runCheckSelf(line, openSheet: _openQcSheet);
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
    }
  }

  Future<void> _runAdverse(QcAdversePendingLine line) async {
    try {
      _showOutcome(
        await ref
            .read(qcTasksProvider.notifier)
            .runAdverse(line, openSheet: _openQcSheet),
      );
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
    }
  }

  @override
  Widget build(BuildContext context) {
    final user = ref.watch(currentUserProvider);
    final canCheck = user?.hasPermission(Perm.qcCheck) ?? false;
    final canAdverse = user?.hasPermission(Perm.qcAdverse) ?? false;
    final async = ref.watch(qcTasksProvider);
    final kind = ref.watch(qcTasksKindProvider);
    final busyKey = ref.watch(qcTasksBusyKeyProvider);

    return Scaffold(
      appBar: NursingAppBar(
        title: '质控任务',
        filters: [
          if (canCheck || canAdverse)
            AppBarDropdownButton(
              label: qcTaskKindLabel(kind),
              onTap: () async {
                final options = <(QcTaskKind, String)>[
                  (QcTaskKind.all, '全部'),
                  if (canCheck) (QcTaskKind.check, '检查'),
                  if (canAdverse) (QcTaskKind.adverse, '不良措施'),
                ];
                final picked = await pickFromActionSheet<QcTaskKind>(
                  context: context,
                  subtitle: '筛选质控任务',
                  options: options,
                );
                if (picked != null) {
                  ref.read(qcTasksKindProvider.notifier).state = picked;
                }
              },
            ),
        ],
      ),
      body: NursingPullRefresh(
        onRefresh: _reload,
        child: async.when(
          loading: () => const Center(child: TLoading(size: 28)),
          error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
          data: (all) {
            final blocks = all.where((r) {
              return switch (kind) {
                QcTaskKind.all => true,
                QcTaskKind.check => r is QcCheckPlanBlock,
                QcTaskKind.adverse => r is QcAdverseEventBlock,
              };
            }).toList();
            if (blocks.isEmpty) {
              return ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: const [
                  SizedBox(height: 120),
                  Center(child: TEmpty(emptyText: '暂无质控待办')),
                ],
              );
            }
            return ListView.separated(
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
              itemCount: blocks.length,
              separatorBuilder: (context, index) => const SizedBox(height: 10),
              itemBuilder: (context, i) {
                final block = blocks[i];
                return switch (block) {
                  QcCheckPlanBlock(
                    :final planNo,
                    :final planTitle,
                    :final patient,
                    :final wardCode,
                    :final dueDate,
                    :final groups,
                    :final selfCount,
                    :final issueCount,
                    :final lineCount,
                    :final pendingLineCount,
                  ) =>
                    () {
                      final parts = <String>[
                        if (selfCount > 0) '$selfCount 项自查',
                        if (issueCount > 0) '$issueCount 项问题',
                      ];
                      final progress = lineCount > 0 && pendingLineCount == 0
                          ? '${parts.join(' · ')} · 已全部完成'
                          : '${parts.join(' · ')} · $pendingLineCount/$lineCount 待办';
                      return _CheckPlanCard(
                        title: '$planNo $planTitle'.trim(),
                        meta: [
                          if (patient.isNotEmpty) patient,
                          if ((wardCode ?? '').isNotEmpty &&
                              patient != wardCode)
                            wardCode!,
                          if ((dueDate ?? '').isNotEmpty) '完成日 $dueDate',
                          progress,
                        ].join(' · '),
                        kindLabel: selfCount > 0 && issueCount == 0
                            ? '质控检查:病区自查'
                            : selfCount > 0
                            ? '质控检查:检查与自查'
                            : '质控检查:检查整改',
                        groups: groups,
                        allDone: lineCount > 0 && pendingLineCount == 0,
                        busyKey: busyKey,
                        onRun: _runCheck,
                        onRunSelf: _runCheckSelf,
                      );
                    }(),
                  QcAdverseEventBlock(
                    :final eventNo,
                    :final eventTitle,
                    :final patient,
                    :final wardCode,
                    :final dueDate,
                    :final measures,
                  ) =>
                    () {
                      final total = measures.fold<int>(
                        0,
                        (n, g) => n + g.lines.length,
                      );
                      final pending = measures.fold<int>(
                        0,
                        (n, g) => n + g.lines.where((l) => !l.done).length,
                      );
                      final progress = total > 0 && pending == 0
                          ? '${measures.length} 项措施 · 已全部完成'
                          : '${measures.length} 项措施 · $pending/$total 待办';
                      return _AdverseEventCard(
                        title: '$eventNo $eventTitle'.trim(),
                        meta: [
                          if (patient.isNotEmpty) patient,
                          if ((wardCode ?? '').isNotEmpty &&
                              patient != wardCode)
                            wardCode!,
                          if ((dueDate ?? '').isNotEmpty) '完成日 $dueDate',
                          progress,
                        ].join(' · '),
                        measures: measures,
                        allDone: total > 0 && pending == 0,
                        busyKey: busyKey,
                        onRun: _runAdverse,
                      );
                    }(),
                };
              },
            );
          },
        ),
      ),
    );
  }
}
