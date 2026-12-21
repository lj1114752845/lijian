import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/tasks/open_sheet_task.dart';
import 'package:mobile_nursing/features/tasks/task_list_sort.dart';
import 'package:mobile_nursing/features/tasks/task_filter_options.dart';

final patientTasksProvider =
    FutureProvider.autoDispose.family<List<NurseTask>, String>((ref, cureNo) async {
  return ref.watch(nursingRepositoryProvider).listTasks(cureNo: cureNo);
});

class PatientTasksUiState {
  const PatientTasksUiState({
    this.statusFilter = WorkStatus.pending,
    this.typeFilter,
  });

  final int? statusFilter;
  final String? typeFilter;

  String get statusLabel =>
      taskStatusFilterOptions.firstWhere((e) => e.$1 == statusFilter, orElse: () => (WorkStatus.pending, '待办')).$2;

  String get typeLabel =>
      taskTypeFilterOptions.firstWhere((e) => e.$1 == typeFilter, orElse: () => (null, '全部类型')).$2;

  PatientTasksUiState copyWith({
    int? statusFilter,
    bool clearStatusFilter = false,
    String? typeFilter,
    bool clearTypeFilter = false,
  }) {
    return PatientTasksUiState(
      statusFilter: clearStatusFilter ? null : (statusFilter ?? this.statusFilter),
      typeFilter: clearTypeFilter ? null : (typeFilter ?? this.typeFilter),
    );
  }
}

class PatientTasksViewModel extends StateNotifier<PatientTasksUiState> {
  PatientTasksViewModel(this._ref, this.cureNo) : super(const PatientTasksUiState());

  final Ref _ref;
  final String cureNo;

  void setStatusFilter(int? value) {
    state = state.copyWith(
      statusFilter: value,
      clearStatusFilter: value == null,
    );
  }

  void setTypeFilter(String? value) {
    state = state.copyWith(
      typeFilter: value,
      clearTypeFilter: value == null,
    );
  }

  Future<void> refresh() async {
    _ref.invalidate(patientTasksProvider(cureNo));
    await _ref.read(patientTasksProvider(cureNo).future);
  }

  void onTaskDone() => _ref.invalidate(patientTasksProvider(cureNo));

  List<NurseTask> applyFilters(List<NurseTask> tasks) {
    var list = filterTasksForPending(tasks, state.statusFilter);
    final type = state.typeFilter;
    if (type != null && type.isNotEmpty) {
      list = list.where((t) => t.taskType == type).toList();
    }
    return list;
  }

  Future<void> openSheetTask(BuildContext context, NurseTask task) =>
      openNurseSheetTask(context, task, onSaved: onTaskDone);
}

final patientTasksViewModelProvider = StateNotifierProvider.autoDispose
    .family<PatientTasksViewModel, PatientTasksUiState, String>((ref, cureNo) {
  return PatientTasksViewModel(ref, cureNo);
});
