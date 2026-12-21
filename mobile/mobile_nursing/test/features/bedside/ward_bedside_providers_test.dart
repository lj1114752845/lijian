import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_providers.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

class _TestWardNotifier extends StateNotifier<String>
    implements WorkingWardNotifier {
  _TestWardNotifier(super.initial);

  @override
  Future<void> setWard(String code) async {
    state = code;
  }
}

class _BedsideRepository extends NursingRepository {
  _BedsideRepository() : super(ApiClient(Dio()));

  final calls = <bool>[];

  @override
  Future<List<Map<String, dynamic>>> listMedWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add(myPatients);
    return [
      {
        'id': 'med-a',
        'category': 'MED_ORAL',
        'status': -1,
        'cureNo': 'CURE-A',
        'title': '药 A',
      },
      {
        'id': 'med-b',
        'category': 'MED_ORAL',
        'status': -1,
        'cureNo': 'CURE-B',
        'title': '药 B',
      },
    ];
  }

  @override
  Future<List<Map<String, dynamic>>> listInfusionWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add(myPatients);
    return const [];
  }

  @override
  Future<List<Map<String, dynamic>>> listSkinWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add(myPatients);
    return const [];
  }

  @override
  Future<List<Map<String, dynamic>>> listLabWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add(myPatients);
    return const [];
  }

  @override
  Future<List<Map<String, dynamic>>> listCareOpWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add(myPatients);
    return const [];
  }
}

BedPatient _patient(String bedNo, String cureNo) => BedPatient(
      id: 'id-$cureNo',
      patientId: 'patient-$cureNo',
      bedNo: bedNo,
      name: '病人 $cureNo',
      age: '60',
      gender: '男',
      cureNo: cureNo,
      diagnosis: '',
      admitDate: '',
      doctors: const [],
      nurses: const [],
      wardId: 'W01',
      stayStatus: 'in',
      careLevel: '一级',
      careLevelCode: '1',
    );

ProviderContainer _container(_BedsideRepository repository) {
  final container = ProviderContainer(
    overrides: [
      nursingRepositoryProvider.overrideWithValue(repository),
      workingWardProvider.overrideWith((ref) => _TestWardNotifier('W01')),
      patientsProvider.overrideWith(
        (ref) async => [_patient('01', 'CURE-A'), _patient('02', 'CURE-B')],
      ),
    ],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  test('病人详情床旁忽略我的管辖并按诊疗号过滤', () async {
    final repository = _BedsideRepository();
    final container = _container(repository);
    final provider = patientBedsideRowsProvider('CURE-A');
    final subscription = container.listen(provider, (_, _) {});
    addTearDown(subscription.close);

    final rows = await container.read(provider.future);

    expect(rows.map((row) => row.cureNo), ['CURE-A']);
    expect(repository.calls, isNotEmpty);
    expect(repository.calls.every((myPatients) => !myPatients), isTrue);
  });
}
