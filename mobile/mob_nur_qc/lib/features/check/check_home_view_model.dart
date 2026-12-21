import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/utils/format.dart';

final checkPlanStatusProvider = StateProvider<String?>((ref) => null);
final checkOverdueOnlyProvider = StateProvider<bool>((ref) => false);

final checkPlansProvider =
    FutureProvider.autoDispose<List<QcCheckPlan>>((ref) {
  ref.watch(qcCheckRealtimeBumpProvider);
  final status = ref.watch(checkPlanStatusProvider);
  return ref.watch(qcRepositoryProvider).listCheckPlans(status: status);
});

final checkHomeVmProvider = NotifierProvider.autoDispose<CheckHomeViewModel,
    void>(CheckHomeViewModel.new);

/// 检查首页：计划列表写操作与创建 payload 组装。
class CheckHomeViewModel extends AutoDisposeNotifier<void> {
  @override
  void build() {}

  QcRepository get _repo => ref.read(qcRepositoryProvider);

  Future<List<QcChecklist>> listChecklists({bool? enabledOnly}) =>
      _repo.listChecklists(enabledOnly: enabledOnly);

  Future<List<QcDeptLookup>> listDeptLookups() => _repo.listDeptLookups();

  Future<List<QcCheckAssigneeTpl>> listCheckAssigneeTpls() =>
      _repo.listCheckAssigneeTpls();

  Future<List<String>> listCheckAssigneeRoles() =>
      _repo.listCheckAssigneeRoles();

  Future<List<QcUserLookup>> listUserLookups({String? wardCode}) =>
      _repo.listUserLookups(wardCode: wardCode);

  Future<QcCheckAssigneeTpl> getCheckAssigneeTpl(int id) =>
      _repo.getCheckAssigneeTpl(id);

  /// 创建计划请求体（表单校验通过后由 View 调用）。
  Map<String, dynamic> createPlanBody({
    required int checklistId,
    required String title,
    required DateTime plannedDate,
    required List<Map<String, dynamic>> targets,
    String remark = '',
  }) {
    return {
      'checklistId': checklistId,
      'title': title,
      'plannedDate': formatDate(plannedDate),
      'targets': targets,
      if (remark.trim().isNotEmpty) 'remark': remark.trim(),
    };
  }

  Future<CreateQcCheckPlanResult> createCheckPlan(Map<String, dynamic> body) =>
      _repo.createCheckPlan(body);

  Future<StartQcCheckResult> startCheckBatch({
    required String batchNo,
    required bool notifyAssignee,
  }) =>
      _repo.startCheckBatch(
        batchNo: batchNo,
        notifyAssignee: notifyAssignee,
      );

  Future<void> startCheckPlan({
    required int planId,
    required bool notifyAssignee,
  }) =>
      _repo.startCheckPlan(planId, notifyAssignee: notifyAssignee);
}
