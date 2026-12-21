import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/clinical/ward_selected_patient.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/tasks/open_sheet_task.dart';
import 'package:mobile_nursing/features/tasks/task_list_sort.dart';
import 'package:mobile_nursing/features/tasks/task_filter_options.dart';

final wardTasksMyPatientsProvider = StateProvider<bool>((ref) => true);

final wardTasksProvider = FutureProvider.autoDispose<List<NurseTask>>((ref) async {
  final ward = ref.watch(workingWardProvider);
  final myPatients = ref.watch(wardTasksMyPatientsProvider);
  if (ward.isEmpty) return const [];
  return ref.watch(nursingRepositoryProvider).listTasks(
        wardCode: ward,
        myPatients: myPatients,
      );
});

class WardTasksUiState {
  const WardTasksUiState({
    this.statusFilter = WorkStatus.pending,
    this.cureNoFilter,
    this.typeFilter,
    this.shownCount = WardTasksViewModel.loadChunk,
  });

  final int? statusFilter;
  final String? cureNoFilter;
  final String? typeFilter;
  final int shownCount;

  String get statusLabel =>
      taskStatusFilterOptions.firstWhere((e) => e.$1 == statusFilter, orElse: () => (WorkStatus.pending, '待办')).$2;

  String get typeLabel =>
      taskTypeFilterOptions.firstWhere((e) => e.$1 == typeFilter, orElse: () => (null, '全部类型')).$2;

  WardTasksUiState copyWith({
    int? statusFilter,
    bool clearStatusFilter = false,
    String? cureNoFilter,
    bool clearCureNoFilter = false,
    String? typeFilter,
    bool clearTypeFilter = false,
    int? shownCount,
  }) {
    return WardTasksUiState(
      statusFilter: clearStatusFilter ? null : (statusFilter ?? this.statusFilter),
      cureNoFilter: clearCureNoFilter ? null : (cureNoFilter ?? this.cureNoFilter),
      typeFilter: clearTypeFilter ? null : (typeFilter ?? this.typeFilter),
      shownCount: shownCount ?? this.shownCount,
    );
  }
}

class WardTasksViewModel extends StateNotifier<WardTasksUiState> {
  WardTasksViewModel(this._ref) : super(const WardTasksUiState());

  final Ref _ref;

  static const loadChunk = 30;

  void toggleMyPatients() {
    final cur = _ref.read(wardTasksMyPatientsProvider);
    _ref.read(wardTasksMyPatientsProvider.notifier).state = !cur;
  }

  void setStatusFilter(int? value) {
    state = state.copyWith(
      statusFilter: value,
      clearStatusFilter: value == null,
      shownCount: loadChunk,
    );
  }

  void setTypeFilter(String? value) {
    state = state.copyWith(
      typeFilter: value,
      clearTypeFilter: value == null,
      shownCount: loadChunk,
    );
  }

  void setCureNoFilter(String? value, {bool syncSelection = true}) {
    state = state.copyWith(
      cureNoFilter: value,
      clearCureNoFilter: value == null,
      shownCount: loadChunk,
    );
    if (syncSelection) {
      _ref.read(wardSelectedCureNoProvider.notifier).state = value;
    }
  }

  void syncCureNoFromSelection(String? next) {
    if (next != state.cureNoFilter) {
      state = state.copyWith(
        cureNoFilter: next,
        clearCureNoFilter: next == null,
      );
    }
  }

  void onWorkingWardChanged() {
    state = state.copyWith(clearCureNoFilter: true);
    _ref.read(wardSelectedCureNoProvider.notifier).state = null;
  }

  void loadMore(int total) {
    state = state.copyWith(
      shownCount: (state.shownCount + loadChunk).clamp(0, total),
    );
  }

  void resetShownCount() {
    state = state.copyWith(shownCount: loadChunk);
  }

  Future<void> refresh() async {
    _ref.invalidate(wardTasksProvider);
    await _ref.read(wardTasksProvider.future);
  }

  void onTaskDone() => _ref.invalidate(wardTasksProvider);

  List<NurseTask> applyFilters(List<NurseTask> tasks) {
    var list = filterTasksForPending(tasks, state.statusFilter);
    final type = state.typeFilter;
    if (type != null && type.isNotEmpty) {
      list = list.where((t) => t.taskType == type).toList();
    }
    final cure = state.cureNoFilter;
    if (cure != null && cure.isNotEmpty) {
      list = list.where((t) => t.cureNo == cure).toList();
    }
    return list;
  }

  List<({String cureNo, String label})> patientsFromTasks(List<NurseTask> tasks) {
    final map = <String, String>{};
    for (final t in tasks) {
      if (t.cureNo.isEmpty || map.containsKey(t.cureNo)) continue;
      final bed = (t.bedNo ?? '').trim();
      final name = (t.patientName ?? '').trim();
      map[t.cureNo] = [if (bed.isNotEmpty) '$bed床', if (name.isNotEmpty) name else t.cureNo].join(' ');
    }
    final list = map.entries.map((e) => (cureNo: e.key, label: e.value)).toList()
      ..sort((a, b) => a.label.compareTo(b.label));
    return list;
  }

  Future<void> openSheetTask(BuildContext context, NurseTask task) =>
      openNurseSheetTask(context, task, onSaved: onTaskDone);
}

final wardTasksViewModelProvider =
    StateNotifierProvider.autoDispose<WardTasksViewModel, WardTasksUiState>((ref) {
  return WardTasksViewModel(ref);
});
