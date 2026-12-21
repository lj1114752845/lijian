import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/med/ward_med_view_model.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

class _TestWardNotifier extends StateNotifier<String>
    implements WorkingWardNotifier {
  _TestWardNotifier(super.initial);

  @override
  Future<void> setWard(String code) async {
    state = code;
  }
}

class _MedRepository extends NursingRepository {
  _MedRepository() : super(ApiClient(Dio()));

  List<Map<String, dynamic>> works = const [];
  final calls = <({String? wardCode, String? status})>[];

  @override
  Future<List<Map<String, dynamic>>> listMedWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) async {
    calls.add((wardCode: wardCode, status: status));
    return works;
  }
}

Map<String, dynamic> _work(String id, String category, Object status) => {
  'id': id,
  'category': category,
  'status': status,
};

ProviderContainer _container(_MedRepository repository, {String ward = 'W01'}) {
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

  test('用药待办只保留未完成的口服与注射任务', () async {
    final repository = _MedRepository()
      ..works = [
        _work('oral', 'MED_ORAL', WorkStatus.pending),
        _work('inject', ' med_inject ', '${WorkStatus.pending}'),
        _work('skin', 'SKIN', WorkStatus.pending),
        _work('done', 'MED_ORAL', WorkStatus.done),
        _work('cancelled', 'MED_INJECT', WorkStatus.cancelled),
      ];
    final container = _container(repository);

    final works = await container.read(wardMedWorksProvider.future);

    expect(works.map((work) => work['id']), ['oral', 'inject']);
    expect(repository.calls.single.wardCode, 'W01');
    expect(repository.calls.single.status, 'PENDING');
  });

  test('未选择病区时不请求用药仓储', () async {
    final repository = _MedRepository();
    final container = _container(repository, ward: '');

    final works = await container.read(wardMedWorksProvider.future);

    expect(works, isEmpty);
    expect(repository.calls, isEmpty);
  });
}
