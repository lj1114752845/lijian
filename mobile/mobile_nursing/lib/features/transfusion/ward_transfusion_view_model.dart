import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_exec_view_model.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_labels.dart';

/// pending=待执行（发血/核收/输注中）；done=已结束/已回收/已取消；all=全部。
final wardTransfusionStatusFilterProvider = StateProvider.autoDispose<String>(
  (ref) => 'pending',
);

/// 顶部病人筛选；空串=全部病人。
final wardTransfusionPatientFilterProvider = StateProvider.autoDispose<String>(
  (ref) => '',
);

/// 与床旁执行一致：默认仅看自己管辖病人（责护=本人；无责护兜底可见）。
final wardTransfusionMyPatientsProvider = StateProvider.autoDispose<bool>(
  (ref) => true,
);

/// 顶部病人选择范围：默认仅看自己管辖病人。
final wardTransfusionScopePatientsProvider =
    Provider.autoDispose<List<BedPatient>>((ref) {
      final patients =
          ref.watch(patientsProvider).valueOrNull ?? const <BedPatient>[];
      if (!ref.watch(wardTransfusionMyPatientsProvider)) return patients;
      final empNo = ref.watch(currentUserProvider)?.empNo.trim() ?? '';
      return patients.where((patient) => _isMyNurse(patient, empNo)).toList();
    });

/// 有 nextAction 才是待执行（ENDED 仍可能有结束后观察/回收/输血记录）。
bool _hasNextAction(Map<String, dynamic> bag) =>
    '${bag['nextAction'] ?? ''}'.trim().isNotEmpty;

/// 已取消/执行中作废：保留在列表里，仅打标，不再提供执行动作。
bool _isCancelled(Map<String, dynamic> bag) {
  final code = transfusionBagStatusCode(bag['status']);
  return code == WorkStatus.cancelled ||
      code == WorkStatus.voided ||
      code == WorkStatus.doneCancelled;
}

final wardTransfusionBagsProvider =
    FutureProvider.autoDispose<List<Map<String, dynamic>>>((ref) async {
      final ward = ref.watch(workingWardProvider);
      if (ward.isEmpty) return const [];
      final filter = ref.watch(wardTransfusionStatusFilterProvider).trim();
      final patientCureNo = ref
          .watch(wardTransfusionPatientFilterProvider)
          .trim();
      final myPatients = ref.watch(wardTransfusionMyPatientsProvider);
      final list = await ref
          .watch(nursingRepositoryProvider)
          .listTransfusions(wardCode: ward, myPatients: myPatients);
      final out = list.where((e) {
        if (patientCureNo.isNotEmpty &&
            '${e['cureNo'] ?? ''}'.trim() != patientCureNo) {
          return false;
        }
        if (filter == 'all') return true;
        if (filter == 'cancelled') return _isCancelled(e);
        // 待执行默认包含已取消记录，避免作废后从列表里消失；已结束则排除取消态。
        if (filter == 'done') return !_hasNextAction(e) && !_isCancelled(e);
        return _hasNextAction(e) || _isCancelled(e);
      }).toList();
      out.sort((a, b) {
        final ar = _hasNextAction(a) ? 0 : 1;
        final br = _hasNextAction(b) ? 0 : 1;
        if (ar != br) return ar.compareTo(br);
        final bedCmp = '${a['bedNo'] ?? ''}'.trim().compareTo(
          '${b['bedNo'] ?? ''}'.trim(),
        );
        if (bedCmp != 0) return bedCmp;
        return '${a['bagNo'] ?? ''}'.trim().compareTo(
          '${b['bagNo'] ?? ''}'.trim(),
        );
      });
      return out;
    });

final wardTransfusionGroupsProvider =
    FutureProvider.autoDispose<List<TransfusionBagGroup>>((ref) async {
      final bags = await ref.watch(wardTransfusionBagsProvider.future);
      return groupTransfusionBags(bags);
    });

const wardTransfusionStatusOptions = <(String, String)>[
  ('pending', '待执行'),
  ('cancelled', '已取消/作废'),
  ('done', '已结束'),
  ('all', '全部'),
];

/// 输血列表交互编排：筛选、批量核对数据准备和完成后局部刷新。
class WardTransfusionViewModel {
  WardTransfusionViewModel(this.ref);

  final Ref ref;

  void selectPatient(String cureNo) {
    ref.read(wardTransfusionPatientFilterProvider.notifier).state = cureNo;
  }

  void selectStatus(String status) {
    ref.read(wardTransfusionStatusFilterProvider.notifier).state = status;
  }

  void toggleMyPatients() {
    final next = !ref.read(wardTransfusionMyPatientsProvider);
    ref.read(wardTransfusionMyPatientsProvider.notifier).state = next;
    ref.read(wardTransfusionPatientFilterProvider.notifier).state = '';
  }

  Future<void> refresh() async {
    final _ = await ref.refresh(wardTransfusionBagsProvider.future);
  }

  Future<void> runBatchCheck({
    required Future<void> Function(List<Map<String, dynamic>> checks)
    openScanner,
  }) async {
    if (ref.read(workingWardProvider).trim().isEmpty) {
      throw StateError('请先选择病区');
    }
    final checks = await ref
        .read(transfusionExecViewModelProvider)
        .loadOpenIssueChecks();
    if (checks.isEmpty) throw StateError('暂无未核用血');
    await openScanner(checks);
    await refresh();
  }
}

final wardTransfusionViewModelProvider = Provider<WardTransfusionViewModel>((
  ref,
) {
  ref.listen(workingWardProvider, (previous, next) {
    if (previous == next) return;
    ref.read(wardTransfusionPatientFilterProvider.notifier).state = '';
    ref.invalidate(wardTransfusionBagsProvider);
  });
  return WardTransfusionViewModel(ref);
});

bool _isMyNurse(BedPatient patient, String empNo) {
  if (patient.nurses.isEmpty) return true;
  if (empNo.isEmpty) return false;
  return patient.nurses.any((n) => n.empNo.trim() == empNo);
}

class TransfusionBagGroup {
  TransfusionBagGroup(this.first, this.bags);

  final Map<String, dynamic> first;
  final List<Map<String, dynamic>> bags;

  int get pendingCount => bags.where(_hasNextAction).length;
}

/// 一次输血 = 一组；血袋列表按 transfusionId 归组，组顺序沿用后端待执行优先排序。
List<TransfusionBagGroup> groupTransfusionBags(
  List<Map<String, dynamic>> bags,
) {
  final map = <String, TransfusionBagGroup>{};
  for (final bag in bags) {
    final transfusionId = '${bag['transfusionId'] ?? ''}'.trim();
    final key = transfusionId.isEmpty
        ? '${bag['id'] ?? ''}'.trim()
        : transfusionId;
    final existing = map[key];
    if (existing == null) {
      map[key] = TransfusionBagGroup(bag, [bag]);
    } else {
      existing.bags.add(bag);
    }
  }
  for (final group in map.values) {
    group.bags.sort((a, b) {
      final byPending =
          (_hasNextAction(a) ? 0 : 1) - (_hasNextAction(b) ? 0 : 1);
      if (byPending != 0) return byPending;
      final byIssue = '${a['issueTime'] ?? ''}'.compareTo(
        '${b['issueTime'] ?? ''}',
      );
      if (byIssue != 0) return byIssue;
      return '${a['bagNo'] ?? ''}'.compareTo('${b['bagNo'] ?? ''}');
    });
  }
  return map.values.toList();
}
