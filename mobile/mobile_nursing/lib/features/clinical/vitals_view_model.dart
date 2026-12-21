import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

final vitalsVmProvider = NotifierProvider.autoDispose
    .family<VitalsViewModel, void, String>(VitalsViewModel.new);

/// 体征页：加载周/时点/日数据与写操作，View 只绑表单与 Toast。
class VitalsViewModel extends AutoDisposeFamilyNotifier<void, String> {
  @override
  void build(String arg) {}

  String get cureNo => arg;

  NursingRepository get _repo => ref.read(nursingRepositoryProvider);

  /// 全局模板配置，页面会话内只拉一次；失败则清缓存以便下次重试
  Future<List<VitalSignItem>>? _signItemsCache;
  Future<List<VitalDayItem>>? _dayItemCache;

  Future<List<VitalSignItem>> _signItems() async {
    final cached = _signItemsCache;
    if (cached != null) return cached;
    final future = _repo.fetchVitalSignItems();
    _signItemsCache = future;
    try {
      return await future;
    } catch (_) {
      _signItemsCache = null;
      rethrow;
    }
  }

  Future<List<VitalDayItem>> _dayItems() async {
    final cached = _dayItemCache;
    if (cached != null) return cached;
    final future = _repo.fetchVitalDayItems();
    _dayItemCache = future;
    try {
      return await future;
    } catch (_) {
      _dayItemCache = null;
      rethrow;
    }
  }

  Future<
      ({
        TempSheetWeek week,
        List<VitalGroup> slotHistory,
        List<VitalGroup> dayHistory,
        List<VitalSignItem> signItems,
        List<VitalDayItem> dayItems,
      })> loadDayBundle({
    required String weekStart,
    required String ymd,
  }) async {
    final (week, slot, day, signItems, dayItems) = await (
      _repo.fetchVitalWeek(cureNo: cureNo, startDate: weekStart),
      _repo.fetchVitalGroups(cureNo: cureNo, kind: 'SLOT', date: ymd),
      _repo.fetchVitalGroups(cureNo: cureNo, kind: 'DAY', date: ymd),
      _signItems(),
      _dayItems(),
    ).wait;
    return (
      week: week,
      slotHistory: slot,
      dayHistory: day,
      signItems: signItems,
      dayItems: dayItems,
    );
  }

  Future<BedPatient?> loadPatient() =>
      ref.read(patientByCureNoProvider(cureNo).future);

  Future<void> createVital(Map<String, dynamic> body) =>
      _repo.createVital(body);

  Future<void> upsertVitalDay(Map<String, dynamic> body) =>
      _repo.upsertVitalDay(body);
}
