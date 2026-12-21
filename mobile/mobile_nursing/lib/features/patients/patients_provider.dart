import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';

class WorkingWardNotifier extends StateNotifier<String> {
  WorkingWardNotifier() : super(AppPrefs.instance.getString(AppPrefs.wardCodeKey) ?? '');

  Future<void> setWard(String code) async {
    state = code;
    await AppPrefs.instance.setString(AppPrefs.wardCodeKey, code);
  }
}

final workingWardProvider =
    StateNotifierProvider<WorkingWardNotifier, String>((ref) => WorkingWardNotifier());

final wardsProvider = FutureProvider.autoDispose<List<WardTab>>((ref) async {
  return ref.watch(nursingRepositoryProvider).listWards();
});

final patientsProvider = FutureProvider.autoDispose<List<BedPatient>>((ref) async {
  final ward = ref.watch(workingWardProvider);
  if (ward.isEmpty) return const [];
  return ref.watch(nursingRepositoryProvider).listPatients(wardCode: ward);
});

/// 按诊疗号取单个病人。
///
/// `/api/beds?cureNo=` 现在只返回该条；这里仍做一次精确匹配并**不回落首行**，
/// 避免接口语义回退或缓存串号时把 A 床的文书/体征归到 B 床。
final patientByCureNoProvider =
    FutureProvider.autoDispose.family<BedPatient?, String>((ref, cureNo) async {
  final key = cureNo.trim();
  if (key.isEmpty) return null;
  final list = await ref.watch(nursingRepositoryProvider).listPatients(cureNo: key);
  for (final p in list) {
    if (p.cureNo == key) return p;
  }
  return null;
});
