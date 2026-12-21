import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/transfusion/ward_transfusion_view_model.dart';

class _TestWardNotifier extends StateNotifier<String>
    implements WorkingWardNotifier {
  _TestWardNotifier(super.initial);

  @override
  Future<void> setWard(String code) async {
    state = code;
  }
}

class _TransfusionRepository extends NursingRepository {
  _TransfusionRepository() : super(ApiClient(Dio()));

  List<Map<String, dynamic>> bags = const [];
  List<Map<String, dynamic>> checks = const [];
  final calls = <({String? wardCode, bool myPatients})>[];
  final checkCalls = <({String? wardCode, int? status, String? checkType})>[];

  @override
  Future<List<Map<String, dynamic>>> listBloodChecks({
    String? wardCode,
    String? cureNo,
    int? status,
    String? checkType,
  }) async {
    checkCalls.add((wardCode: wardCode, status: status, checkType: checkType));
    return checks;
  }

  @override
  Future<List<Map<String, dynamic>>> listTransfusions({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add((wardCode: wardCode, myPatients: myPatients));
    return bags;
  }
}

Map<String, dynamic> _bag(
  String id, {
  String transfusionId = 'T1',
  String cureNo = 'C001',
  String bedNo = '01',
  String bagNo = 'B01',
  Object status = WorkStatus.pending,
  String nextAction = '',
  String issueTime = '2026-11-20T08:00:00',
}) => {
  'id': id,
  'transfusionId': transfusionId,
  'cureNo': cureNo,
  'bedNo': bedNo,
  'bagNo': bagNo,
  'status': status,
  'nextAction': nextAction,
  'issueTime': issueTime,
};

ProviderContainer _container(
  _TransfusionRepository repository, {
  String ward = 'W01',
}) {
  final container = ProviderContainer(
    overrides: [
      nursingRepositoryProvider.overrideWithValue(repository),
      workingWardProvider.overrideWith((ref) => _TestWardNotifier(ward)),
    ],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('默认待执行包含取消血袋，并按待执行、床号、血袋号排序', () async {
    final repository = _TransfusionRepository()
      ..bags = [
        _bag('ended', status: WorkStatus.done),
        _bag(
          'cancelled',
          bedNo: '01',
          bagNo: 'B01',
          status: WorkStatus.cancelled,
        ),
        _bag('action-02', bedNo: '02', bagNo: 'B02', nextAction: 'START'),
        _bag('action-01', bedNo: '01', bagNo: 'B03', nextAction: 'RECEIVE'),
      ];
    final container = _container(repository);
    final subscription = container.listen(
      wardTransfusionBagsProvider,
      (_, _) {},
    );
    addTearDown(subscription.close);

    final bags = await container.read(wardTransfusionBagsProvider.future);

    expect(bags.map((bag) => bag['id']), [
      'action-01',
      'action-02',
      'cancelled',
    ]);
    expect(repository.calls.single.wardCode, 'W01');
    expect(repository.calls.single.myPatients, isTrue);
  });

  test('已结束筛选排除取消血袋并保留病人与全病区参数', () async {
    final repository = _TransfusionRepository()
      ..bags = [
        _bag('done-other', cureNo: 'C001', status: WorkStatus.done),
        _bag('done-selected', cureNo: 'C002', status: WorkStatus.done),
        _bag('cancelled-selected', cureNo: 'C002', status: WorkStatus.voided),
        _bag('pending-selected', cureNo: 'C002', nextAction: 'END'),
      ];
    final container = _container(repository);
    final subscription = container.listen(
      wardTransfusionBagsProvider,
      (_, _) {},
    );
    addTearDown(subscription.close);
    await container.read(wardTransfusionBagsProvider.future);

    container.read(wardTransfusionStatusFilterProvider.notifier).state = 'done';
    container.read(wardTransfusionPatientFilterProvider.notifier).state =
        'C002';
    container.read(wardTransfusionMyPatientsProvider.notifier).state = false;
    final bags = await container.read(wardTransfusionBagsProvider.future);

    expect(bags.map((bag) => bag['id']), ['done-selected']);
    expect(repository.calls.last.wardCode, 'W01');
    expect(repository.calls.last.myPatients, isFalse);
  });

  test('批量核对先校验病区与待核数据，成功打开后刷新列表', () async {
    final repository = _TransfusionRepository()
      ..checks = [
        {'id': 'check-1', 'checkType': 'ISSUE', 'status': WorkStatus.pending},
      ];
    final container = _container(repository);
    List<Map<String, dynamic>>? opened;

    await container
        .read(wardTransfusionViewModelProvider)
        .runBatchCheck(openScanner: (checks) async => opened = checks);

    expect(opened, repository.checks);
    expect(repository.checkCalls.single, (
      wardCode: 'W01',
      status: WorkStatus.pending,
      checkType: 'ISSUE',
    ));
    expect(repository.calls, [(wardCode: 'W01', myPatients: true)]);

    final noWard = _container(_TransfusionRepository(), ward: '');
    await expectLater(
      noWard
          .read(wardTransfusionViewModelProvider)
          .runBatchCheck(openScanner: (_) async {}),
      throwsA(isA<StateError>().having((e) => e.message, 'message', '请先选择病区')),
    );

    final empty = _container(_TransfusionRepository());
    await expectLater(
      empty
          .read(wardTransfusionViewModelProvider)
          .runBatchCheck(openScanner: (_) async {}),
      throwsA(isA<StateError>().having((e) => e.message, 'message', '暂无未核用血')),
    );
  });

  test('按输血归组并优先排列组内待执行血袋', () {
    final groups = groupTransfusionBags([
      _bag('ended', bagNo: 'B01'),
      _bag(
        'later',
        bagNo: 'B03',
        nextAction: 'END',
        issueTime: '2026-11-20T10:00:00',
      ),
      _bag(
        'earlier',
        bagNo: 'B02',
        nextAction: 'START',
        issueTime: '2026-11-20T09:00:00',
      ),
      _bag('single', transfusionId: '', bagNo: 'B09'),
    ]);

    expect(groups, hasLength(2));
    expect(groups.first.bags.map((bag) => bag['id']), [
      'earlier',
      'later',
      'ended',
    ]);
    expect(groups.first.pendingCount, 2);
    expect(groups.last.first['id'], 'single');
  });
}
