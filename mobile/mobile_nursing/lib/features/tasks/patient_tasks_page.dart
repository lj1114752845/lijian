import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:mobile_nursing/features/tasks/patient_tasks_view_model.dart';
import 'package:mobile_nursing/features/tasks/task_complete_view_model.dart';
import 'package:mobile_nursing/features/tasks/task_filter_options.dart';
import 'package:mobile_nursing/features/tasks/widgets/task_tile.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

export 'package:mobile_nursing/features/tasks/patient_tasks_view_model.dart' show patientTasksProvider;

class PatientTasksPage extends ConsumerStatefulWidget {
  const PatientTasksPage({super.key, required this.cureNo});

  final String cureNo;

  @override
  ConsumerState<PatientTasksPage> createState() => _PatientTasksPageState();
}

class _PatientTasksPageState extends ConsumerState<PatientTasksPage> {
  @override
  Widget build(BuildContext context) {
    final async = ref.watch(patientTasksProvider(widget.cureNo));
    final ui = ref.watch(patientTasksViewModelProvider(widget.cureNo));
    final vm = ref.read(patientTasksViewModelProvider(widget.cureNo).notifier);
    final completeVm = ref.read(taskCompleteViewModelProvider);

    return Scaffold(
      appBar: NursingAppBar(
        title: '病人任务',
        filters: [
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
        ],
      ),
      body: async.when(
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
          final skin = ref.watch(skinProvider);
          return NursingPullRefresh(
            onRefresh: vm.refresh,
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 12),
              itemCount: list.length,
              itemBuilder: (context, i) {
                final t = list[i];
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
