import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';

/// 高危个案详情异步数据（SSE bump 时刷新）。
final riskDetailProvider = FutureProvider.autoDispose.family<QcRiskCase, int>((
  ref,
  id,
) {
  ref.watch(qcRiskRealtimeBumpProvider);
  return ref.watch(qcRepositoryProvider).getRiskCase(id);
});

final riskDetailVmProvider = NotifierProvider.autoDispose
    .family<RiskDetailVm, RiskDetailUi, int>(RiskDetailVm.new);

enum RiskMeasureFilter { pendingDone, all, pending, done, cancelled }

const riskMeasureFilterOptions = <(RiskMeasureFilter, String)>[
  (RiskMeasureFilter.pendingDone, '未执行 + 已执行'),
  (RiskMeasureFilter.all, '全部（含已取消）'),
  (RiskMeasureFilter.pending, '未执行'),
  (RiskMeasureFilter.done, '已执行'),
  (RiskMeasureFilter.cancelled, '已取消'),
];

String riskMeasureFilterLabel(RiskMeasureFilter filter) =>
    riskMeasureFilterOptions
        .firstWhere(
          (e) => e.$1 == filter,
          orElse: () => riskMeasureFilterOptions.first,
        )
        .$2;

bool riskLedgerMatchesFilter(QcRiskMeasure m, RiskMeasureFilter filter) {
  switch (filter) {
    case RiskMeasureFilter.all:
      return true;
    case RiskMeasureFilter.pending:
      return m.status == qcWorkPending;
    case RiskMeasureFilter.done:
      return m.status == qcWorkDone;
    case RiskMeasureFilter.cancelled:
      return m.status == qcWorkCancelled;
    case RiskMeasureFilter.pendingDone:
      return m.status == qcWorkPending || m.status == qcWorkDone;
  }
}

bool riskClinicalMatchesFilter(
  QcRiskClinicalMeasure m,
  RiskMeasureFilter filter,
) {
  switch (filter) {
    case RiskMeasureFilter.all:
      return true;
    case RiskMeasureFilter.pending:
      return m.status == 1 && !m.executed;
    case RiskMeasureFilter.done:
      return m.executed;
    case RiskMeasureFilter.cancelled:
      return m.status == 2;
    case RiskMeasureFilter.pendingDone:
      return m.status == 1;
  }
}

/// 仅用于触发 View 重建（busy / 措施筛选）。
class RiskDetailUi {
  const RiskDetailUi({
    this.busy = false,
    this.revision = 0,
    this.measureFilter = RiskMeasureFilter.pendingDone,
  });

  final bool busy;
  final int revision;
  final RiskMeasureFilter measureFilter;

  RiskDetailUi copyWith({
    bool? busy,
    int? revision,
    RiskMeasureFilter? measureFilter,
  }) => RiskDetailUi(
    busy: busy ?? this.busy,
    revision: revision ?? this.revision,
    measureFilter: measureFilter ?? this.measureFilter,
  );
}

const riskClearReasons = <(String, String)>[
  ('REASSESS_LOW', '复评降级'),
  ('MANUAL', '人工转归'),
  ('OTHER', '其他'),
];

/// 高危个案详情：仓储调用、责任人选项、措施元文案。
class RiskDetailVm extends AutoDisposeFamilyNotifier<RiskDetailUi, int> {
  int get caseId => arg;

  bool get busy => state.busy;

  @override
  RiskDetailUi build(int arg) => const RiskDetailUi();

  void notifyUi({bool? busy}) {
    state = state.copyWith(
      busy: busy ?? state.busy,
      revision: state.revision + 1,
    );
  }

  void setMeasureFilter(RiskMeasureFilter filter) {
    state = state.copyWith(measureFilter: filter, revision: state.revision + 1);
  }

  QcRepository get _repo => ref.read(qcRepositoryProvider);

  Future<List<QcAssigneeOption>> loadRiskAssignees(QcRiskCase c) async {
    final roles = await _repo.listRiskAssigneeRoles();
    final users = await _repo.listUserLookups(wardCode: c.wardCode);
    return buildAssigneeOptions(
      users,
      roles,
      keepEmpNo: c.ownerEmpNo,
      labelStyle: QcAssigneeLabelStyle.nameRoleEmp,
    );
  }

  Future<List<QcRiskTplItem>> listRiskTplItems() =>
      _repo.listRiskTplItems(caseId);

  Future<void> addRiskMeasure(Map<String, dynamic> body) =>
      _repo.addRiskMeasure(caseId, body);

  Future<AppendQcRiskTplMeasureResult> appendRiskTplMeasure(
    Map<String, dynamic> body,
  ) => _repo.appendRiskTplMeasure(caseId, body);

  Future<void> clearRiskCase(Map<String, dynamic> body) =>
      _repo.clearRiskCase(caseId, body);

  Future<void> cancelRiskCase() => _repo.cancelRiskCase(caseId);

  Future<void> deleteRiskMeasure(int measureId) =>
      _repo.deleteRiskMeasure(caseId, measureId);

  Future<void> cancelRiskClinicalMeasure(String itemId) =>
      _repo.cancelRiskClinicalMeasure(caseId, itemId);

  /// 措施结论码 → 文案（-1 待完成 / 1 已完成 / 2 已取消）。
  String measureStatusLabel(QcRiskMeasure m) {
    final label = m.statusLabel.trim();
    if (label.isNotEmpty && !RegExp(r'^[A-Z][A-Z0-9_]*$').hasMatch(label)) {
      return label;
    }
    switch (m.status) {
      case qcWorkDone:
        return '已完成';
      case qcWorkCancelled:
        return '已取消';
      default:
        return '待完成';
    }
  }

  String clinicalMeta(QcRiskClinicalMeasure m) {
    return [
      m.originLabel,
      if ((m.freq ?? '').trim().isNotEmpty) m.freq!.trim(),
    ].where((e) => e.trim().isNotEmpty).join(' · ');
  }

  String qcMeasureMeta(QcRiskMeasure m) {
    final hasEv = (m.evidenceForms?.length ?? 0) > 0;
    return [
      if (m.sourceLabel.trim().isNotEmpty) m.sourceLabel.trim(),
      if ((m.freq ?? '').trim().isNotEmpty) m.freq!.trim(),
      if ((m.ownerName ?? m.ownerEmpNo ?? '').trim().isNotEmpty)
        (m.ownerName ?? m.ownerEmpNo)!.trim(),
      if ((m.dueDate ?? '').trim().isNotEmpty) '完成日 ${m.dueDate!.trim()}',
      if (hasEv) '须交证',
    ].where((e) => e.trim().isNotEmpty).join(' · ');
  }
}
