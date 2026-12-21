import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/bedside/bedside_list_mapper.dart';
import 'package:mobile_nursing/features/bedside/bedside_row.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

final bedsideStatusFilterProvider =
    StateProvider.autoDispose<BedsideStatusFilter>((ref) => BedsideStatusFilter.pending);

final bedsideCategoryFilterProvider = StateProvider.autoDispose<BedsideCategory?>((ref) => null);

/// 与护理任务一致：默认仅看自己管辖病人
final bedsideMyPatientsProvider = StateProvider.autoDispose<bool>((ref) => true);

typedef _BedsidePack = ({
  List<Map<String, dynamic>> meds,
  List<Map<String, dynamic>> infusions,
  List<Map<String, dynamic>> skins,
  List<Map<String, dynamic>> labs,
  List<Map<String, dynamic>> careOps,
});

Future<_BedsidePack> _fetchBedsideWorks({
  required NursingRepository repo,
  required String ward,
  required BedsideStatusFilter statusFilter,
  required bool myPatients,
}) async {
  Future<_BedsidePack> byStatus(String status) async {
    final meds = repo.listMedWorks(wardCode: ward, status: status, myPatients: myPatients);
    final infusions = repo.listInfusionWorks(wardCode: ward, status: status, myPatients: myPatients);
    final skins = repo.listSkinWorks(wardCode: ward, status: status, myPatients: myPatients);
    final labs = repo.listLabWorks(wardCode: ward, status: status, myPatients: myPatients);
    final careOps = repo.listCareOpWorks(wardCode: ward, status: status, myPatients: myPatients);
    return (
      meds: await meds,
      infusions: await infusions,
      skins: await skins,
      labs: await labs,
      careOps: await careOps,
    );
  }

  // 三个桶都由服务端按「有无终态」解释：PENDING=占位态，DONE=已执行，CANCELLED=含作废三态
  if (statusFilter == BedsideStatusFilter.pending) return byStatus('PENDING');
  if (statusFilter == BedsideStatusFilter.cancelled) return byStatus('CANCELLED');
  if (statusFilter == BedsideStatusFilter.done) return byStatus('DONE');

  final pendingPack = byStatus('PENDING');
  final donePack = byStatus('DONE');
  final cancelledPack = byStatus('CANCELLED');
  final a = await pendingPack;
  final b = await donePack;
  final c = await cancelledPack;
  return (
    meds: [...a.meds, ...b.meds, ...c.meds],
    infusions: [...a.infusions, ...b.infusions, ...c.infusions],
    skins: [...a.skins, ...b.skins, ...c.skins],
    labs: [...a.labs, ...b.labs, ...c.labs],
    careOps: [...a.careOps, ...b.careOps, ...c.careOps],
  );
}

Future<List<BedsideRow>> _loadBedsideRows(Ref ref, {required bool myPatients}) async {
  final ward = ref.watch(workingWardProvider);
  if (ward.isEmpty) return const [];
  final statusFilter = ref.watch(bedsideStatusFilterProvider);
  final repo = ref.watch(nursingRepositoryProvider);
  final patients = ref.watch(patientsProvider).valueOrNull ?? const <BedPatient>[];
  final pack = await _fetchBedsideWorks(
    repo: repo,
    ward: ward,
    statusFilter: statusFilter,
    myPatients: myPatients,
  );
  return mapWardBedsideRows(
    statusFilter: statusFilter,
    patients: patients,
    meds: pack.meds,
    infusions: pack.infusions,
    skins: pack.skins,
    labs: pack.labs,
    careOps: pack.careOps,
  );
}

final wardBedsideRowsProvider = FutureProvider.autoDispose<List<BedsideRow>>((ref) {
  return _loadBedsideRows(ref, myPatients: ref.watch(bedsideMyPatientsProvider));
});

/// 病人详情进入：忽略“我的管辖”，按病区拉取后再锁定该病人。
final patientBedsideRowsProvider =
    FutureProvider.autoDispose.family<List<BedsideRow>, String>((ref, cureNo) async {
  final cure = cureNo.trim();
  if (cure.isEmpty) return const [];
  final rows = await _loadBedsideRows(ref, myPatients: false);
  return rows.where((row) => row.cureNo == cure).toList();
});
