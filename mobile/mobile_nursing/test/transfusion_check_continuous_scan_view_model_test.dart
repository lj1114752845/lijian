import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/scan/hardware_scan.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_check_continuous_scan_view_model.dart';
import 'package:mobile_nursing/core/models/work_status.dart';

class _ScanRepository extends NursingRepository {
  _ScanRepository() : super(ApiClient(Dio()));

  final completed = <({String id, List<Map<String, String>>? proofs})>[];
  bool failCompletion = false;

  @override
  Future<void> completeBloodCheck(
    String id, {
    List<Map<String, String>>? proofs,
  }) async {
    if (failCompletion) throw ApiException('核对提交失败');
    completed.add((id: id, proofs: proofs));
  }
}

TransfusionCheckScanArgs _args(List<Map<String, dynamic>> checks) =>
    (initialChecks: checks, typeFilter: 'ISSUE');

ProviderContainer _container(
  _ScanRepository repository, {
  List<BedPatient> patients = const [],
}) {
  final container = ProviderContainer(
    overrides: [
      nursingRepositoryProvider.overrideWithValue(repository),
      patientsProvider.overrideWith((ref) async => patients),
    ],
  );
  addTearDown(container.dispose);
  return container;
}

Future<void> _ready(
  ProviderContainer container,
  TransfusionCheckScanArgs args, {
  bool hardware = false,
}) async {
  final provider = transfusionCheckContinuousScanViewModelProvider(args);
  container.listen(provider, (_, _) {});
  await container
      .read(provider.notifier)
      .bootstrap(
        (_) {},
        probe: () async => HardwareScanProbe(
          manufacturer: '',
          brand: '',
          model: '',
          hardware: hardware,
          provider: hardware ? 'ubx' : 'none',
        ),
        start: (_) async => hardware,
      );
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('初始化失败进入错误态，重试后可进入空候选就绪态', () async {
    final container = _container(_ScanRepository());
    final args = _args([]);
    final provider = transfusionCheckContinuousScanViewModelProvider(args);
    container.listen(provider, (_, _) {});

    expect(container.read(provider).phase, TransfusionCheckScanPhase.loading);
    await container
        .read(provider.notifier)
        .bootstrap((_) {}, probe: () async => throw StateError('扫码桥不可用'));
    expect(container.read(provider).phase, TransfusionCheckScanPhase.error);
    expect(container.read(provider).initializationError, contains('扫码桥不可用'));

    await container
        .read(provider.notifier)
        .bootstrap((_) {}, probe: () async => HardwareScanProbe.none);
    expect(container.read(provider).phase, TransfusionCheckScanPhase.ready);
    expect(container.read(provider).openChecks, isEmpty);
    expect(container.read(provider).initializationError, isNull);
  });

  test('匹配血袋码后提交 proof 并仅移除已完成候选', () async {
    final repository = _ScanRepository();
    final patient = BedPatient.fromJson({
      'id': 'bed-1',
      'bedNo': '08',
      'name': '测试患者',
      'cureNo': 'C001',
    });
    final container = _container(repository, patients: [patient]);
    container.listen(patientsProvider, (_, _) {});
    await container.read(patientsProvider.future);
    final args = _args([
      {
        'id': 'check-1',
        'barcode': 'BAG-001',
        'title': '红细胞',
        'checkType': 'ISSUE',
        'status': WorkStatus.pending,
        'cureNo': 'C001',
      },
      {
        'id': 'check-2',
        'barcode': 'BAG-002',
        'checkType': 'ISSUE',
        'status': WorkStatus.pending,
      },
    ]);
    final provider = transfusionCheckContinuousScanViewModelProvider(args);

    await _ready(container, args, hardware: true);
    final outcome = await container.read(provider.notifier).accept(' BAG-001 ');

    expect(outcome, TransfusionCheckScanOutcome.success);
    expect(repository.completed.single.id, 'check-1');
    expect(repository.completed.single.proofs, [
      {'expect': 'plan.barcode', 'value': 'BAG-001'},
    ]);
    final state = container.read(provider);
    expect(state.openChecks.map((e) => e['id']), ['check-2']);
    expect(state.doneCount, 1);
    expect(state.busy, isFalse);
    expect(state.result?.ok, isTrue);
    expect(state.result?.subtitle, contains('08床 测试患者'));
  });

  test('未知条码与重复候选不提交，接口失败保留候选', () async {
    final repository = _ScanRepository();
    final container = _container(repository);
    final args = _args([
      {
        'id': '1',
        'barcode': 'DUP',
        'checkType': 'ISSUE',
        'status': WorkStatus.pending,
      },
      {
        'id': '2',
        'barcode': 'DUP',
        'checkType': 'ISSUE',
        'status': WorkStatus.pending,
      },
    ]);
    final provider = transfusionCheckContinuousScanViewModelProvider(args);
    await _ready(container, args);

    expect(
      await container.read(provider.notifier).accept('UNKNOWN'),
      TransfusionCheckScanOutcome.failure,
    );
    expect(
      await container.read(provider.notifier).accept('DUP'),
      TransfusionCheckScanOutcome.failure,
    );
    expect(repository.completed, isEmpty);

    repository.failCompletion = true;
    final singleArgs = _args([
      {
        'id': '3',
        'barcode': 'BAG-003',
        'checkType': 'ISSUE',
        'status': WorkStatus.pending,
      },
    ]);
    final single = transfusionCheckContinuousScanViewModelProvider(singleArgs);
    await _ready(container, singleArgs);
    expect(
      await container.read(single.notifier).accept('BAG-003'),
      TransfusionCheckScanOutcome.failure,
    );
    final state = container.read(single);
    expect(state.openChecks.single['id'], '3');
    expect(state.doneCount, 0);
    expect(state.result?.subtitle, contains('核对提交失败'));
  });
}
