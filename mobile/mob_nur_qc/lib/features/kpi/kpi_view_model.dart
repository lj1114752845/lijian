import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';

final kpiFilterTypeProvider = StateProvider<String?>((ref) => null);
final kpiFilterKeyProvider = StateProvider<String?>((ref) => null);

final kpiPeriodsProvider = FutureProvider.autoDispose<List<QcKpiPeriod>>((ref) {
  ref.watch(qcKpiRealtimeBumpProvider);
  final type = ref.watch(kpiFilterTypeProvider);
  final key = ref.watch(kpiFilterKeyProvider);
  return ref.watch(qcRepositoryProvider).listKpiPeriods(
        periodType: type,
        periodKey: key,
      );
});

final kpiPeriodDetailProvider =
    FutureProvider.autoDispose.family<QcKpiPeriod, int>((ref, id) {
  ref.watch(qcKpiRealtimeBumpProvider);
  return ref.watch(qcRepositoryProvider).getKpiPeriod(id);
});

final kpiVmProvider =
    NotifierProvider.autoDispose<KpiViewModel, KpiUi>(KpiViewModel.new);

class KpiUi {
  const KpiUi({this.busy = false});

  final bool busy;

  KpiUi copyWith({bool? busy}) => KpiUi(busy: busy ?? this.busy);
}

/// KPI：仓储调用与 busy 防抖；弹窗表单仍在 View。
class KpiViewModel extends AutoDisposeNotifier<KpiUi> {
  @override
  KpiUi build() => const KpiUi();

  bool get busy => state.busy;

  QcRepository get _repo => ref.read(qcRepositoryProvider);

  void _setBusy(bool v) => state = state.copyWith(busy: v);

  Future<List<QcDeptLookup>> listDeptLookups() => _repo.listDeptLookups();

  Future<List<QcKpiIndicator>> listIndicators({bool includeDisabled = false}) =>
      _repo.listKpiIndicators(includeDisabled: includeDisabled);

  Future<int> ensurePeriod(Map<String, dynamic> body) =>
      _repo.ensureKpiPeriod(body);

  Future<void> adjustValue(
    int periodId,
    String indicatorCode,
    Map<String, dynamic> body,
  ) =>
      _repo.adjustKpiValue(periodId, indicatorCode, body);

  Future<void> recalc(int periodId) => _repo.recalcKpiPeriod(periodId);

  Future<void> confirm(int periodId) => _repo.confirmKpiPeriod(periodId);

  Future<void> reopen(int periodId) => _repo.reopenKpiPeriod(periodId);

  /// 写操作防抖；成功返回 true。
  Future<bool> runGuarded(Future<void> Function() op) async {
    if (state.busy) return false;
    _setBusy(true);
    try {
      await op();
      return true;
    } finally {
      _setBusy(false);
    }
  }
}
