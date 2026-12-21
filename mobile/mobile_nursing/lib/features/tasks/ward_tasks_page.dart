import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/clinical/ward_selected_patient.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:mobile_nursing/features/tasks/task_complete_view_model.dart';
import 'package:mobile_nursing/features/tasks/task_filter_options.dart';
import 'package:mobile_nursing/features/tasks/ward_tasks_view_model.dart';
import 'package:mobile_nursing/features/tasks/widgets/task_tile.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

export 'package:mobile_nursing/features/tasks/ward_tasks_view_model.dart'
    show wardTasksProvider, wardTasksMyPatientsProvider;

class WardTasksPage extends ConsumerStatefulWidget {
  const WardTasksPage({super.key});

  @override
  ConsumerState<WardTasksPage> createState() => _WardTasksPageState();
}

class _WardTasksPageState extends ConsumerState<WardTasksPage> {
  @override
  Widget build(BuildContext context) {
    final tasksAsync = ref.watch(wardTasksProvider);
    final myPatientsOnly = ref.watch(wardTasksMyPatientsProvider);
    final ui = ref.watch(wardTasksViewModelProvider);
    final vm = ref.read(wardTasksViewModelProvider.notifier);
    final completeVm = ref.read(taskCompleteViewModelProvider);

    ref.listen(wardSelectedCureNoProvider, (prev, next) {
      vm.syncCureNoFromSelection(next);
    });
    ref.listen(workingWardProvider, (prev, next) {
      if (prev != next) vm.onWorkingWardChanged();
    });

    return Scaffold(
      appBar: NursingAppBar(
        title: '任务',
        filters: [
          AppBarDropdownButton(
            label: myPatientsOnly ? '我的管辖' : '全病区',
            onTap: vm.toggleMyPatients,
          ),
          AppBarDropdownButton(
            label: ui.statusLabel,
            onTap: () async {
              final picked = await showAppBarDropdown<int>(
                context: context,
                belowToolbarExtra: nursingFilterBarHeight,
                builder: (close) => ListView(
                  shrinkWrap: true,
                  padding: const EdgeInsets.symmetric(vertical: 6),
                  children: [
                    for (final opt in taskStatusFilterOptions)
                      _FilterTile(
                        title: opt.$2,
                        selected: opt.$1 == ui.statusFilter,
                        onTap: () => close(opt.$1 ?? -1),
                      ),
                  ],
                ),
              );
              if (picked == null) return;
              vm.setStatusFilter(picked < 0 ? null : picked);
            },
          ),
          AppBarDropdownButton(
            label: ui.typeLabel,
            onTap: () async {
              final picked = await showAppBarDropdown<String>(
                context: context,
                belowToolbarExtra: nursingFilterBarHeight,
                builder: (close) => ListView(
                  shrinkWrap: true,
                  padding: const EdgeInsets.symmetric(vertical: 6),
                  children: [
                    for (final opt in taskTypeFilterOptions)
                      _FilterTile(
                        title: opt.$2,
                        selected: opt.$1 == ui.typeFilter,
                        onTap: () => close(opt.$1 ?? ''),
                      ),
                  ],
                ),
              );
              if (picked == null) return;
              vm.setTypeFilter(picked.isEmpty ? null : picked);
            },
          ),
          tasksAsync.maybeWhen(
            data: (tasks) {
              final patients = vm.patientsFromTasks(tasks);
              final label = ui.cureNoFilter == null
                  ? '全部病人'
                  : patients.where((e) => e.cureNo == ui.cureNoFilter).map((e) => e.label).firstOrNull ??
                      '全部病人';
              return AppBarDropdownButton(
                label: label,
                onTap: () async {
                  final picked = await showAppBarDropdown<String>(
                    context: context,
                    belowToolbarExtra: nursingFilterBarHeight,
                    builder: (close) => ListView(
                      shrinkWrap: true,
                      padding: const EdgeInsets.symmetric(vertical: 6),
                      children: [
                        _FilterTile(
                          title: '全部病人',
                          selected: ui.cureNoFilter == null,
                          onTap: () => close(''),
                        ),
                        for (final p in patients)
                          _FilterTile(
                            title: p.label,
                            selected: p.cureNo == ui.cureNoFilter,
                            onTap: () => close(p.cureNo),
                          ),
                      ],
                    ),
                  );
                  if (picked == null) return;
                  vm.setCureNoFilter(picked.isEmpty ? null : picked);
                },
              );
            },
            orElse: () => const SizedBox.shrink(),
          ),
        ],
      ),
      body: tasksAsync.when(
        loading: () => const Center(child: TLoading(size: 24)),
        error: (e, _) => NursingPullRefresh(
          onRefresh: vm.refresh,
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            children: [
              SizedBox(
                height: MediaQuery.sizeOf(context).height * 0.5,
                child: Center(child: TEmpty(emptyText: '$e')),
              ),
            ],
          ),
        ),
        data: (tasks) {
          final list = vm.applyFilters(tasks);
          if (list.isEmpty) {
            return NursingPullRefresh(
              onRefresh: vm.refresh,
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: const [
                  SizedBox(height: 240, child: Center(child: TEmpty(emptyText: '暂无任务'))),
                ],
              ),
            );
          }
          final shown = list.take(ui.shownCount).toList();
          final hasMore = shown.length < list.length;
          final td = context.tTheme;
          final skin = ref.watch(skinProvider);
          return NursingPullRefresh(
            onRefresh: () async {
              vm.resetShownCount();
              await vm.refresh();
            },
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 12),
              itemCount: shown.length + 1,
              itemBuilder: (context, i) {
                if (i >= shown.length) {
                  return Padding(
                    padding: const EdgeInsets.fromLTRB(12, 8, 12, 4),
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        TText(
                          '已显示 ${shown.length} / ${list.length}',
                          font: td.fontBodySmall,
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                        if (hasMore) ...[
                          const SizedBox(width: 8),
                          TButton(
                            size: TButtonSize.small,
                            variant: TButtonVariant.text,
                            colorPreset: TButtonColorPreset.primary,
                            onPressed: () => vm.loadMore(list.length),
                            child: const Text('加载更多'),
                          ),
                        ],
                      ],
                    ),
                  );
                }
                final t = shown[i];
                final sheet = t.isSheetFill;
                return Padding(
                  padding: const EdgeInsets.only(bottom: 10),
                  child: DecoratedBox(
                    decoration: BoxDecoration(
                      color: Color(skin.surface),
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: Color(skin.border), width: 0.5),
                    ),
                    child: CompactTaskTile(
                      task: t,
                      showPatient: true,
                      showPlainStatus: ui.statusFilter == null,
                      onFill: sheet && t.canComplete ? () => vm.openSheetTask(context, t) : null,
                      onComplete: !sheet && t.canComplete
                          ? () => completeVm.complete(context, t, onDone: vm.onTaskDone)
                          : null,
                      onViewEvidence: t.isCareEvidence && t.hasCareEvidenceFilled
                          ? () => completeVm.viewEvidence(context, t)
                          : null,
                    ),
                  ),
                );
              },
            ),
          );
        },
      ),
    );
  }
}

class _FilterTile extends StatelessWidget {
  const _FilterTile({required this.title, required this.selected, required this.onTap});

  final String title;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return InkWell(
      onTap: onTap,
      child: Container(
        color: selected ? td.brandColorLight : null,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        child: Row(
          children: [
            Expanded(
              child: TText(
                title,
                font: td.fontBodyLarge,
                style: TextStyle(
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                  color: selected ? td.brandColor : td.textColorPrimary,
                ),
              ),
            ),
            if (selected) Icon(TIcons.check, size: 18, color: td.brandColor),
          ],
        ),
      ),
    );
  }
}
