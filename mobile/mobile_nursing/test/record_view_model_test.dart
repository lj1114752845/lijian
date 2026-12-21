import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/assess/record_view_model.dart';

class _RecordRepository extends NursingRepository {
  _RecordRepository() : super(ApiClient(Dio()));

  List<SheetLookup> sheets = const [];
  Object? sheetError;
  final assessmentCalls =
      <
        ({
          String cureNo,
          String? sheetCode,
          String? from,
          String? to,
          String? scope,
        })
      >[];
  final pending = <Completer<List<SheetAssessmentSummary>>>[];

  @override
  Future<List<SheetLookup>> listSheets({String? scope}) async {
    expect(scope, 'RECORD');
    if (sheetError != null) throw sheetError!;
    return sheets;
  }

  @override
  Future<List<SheetAssessmentSummary>> listAssessments({
    required String cureNo,
    String? sheetCode,
    int? status,
    String? from,
    String? to,
    String? scope,
  }) {
    assessmentCalls.add((
      cureNo: cureNo,
      sheetCode: sheetCode,
      from: from,
      to: to,
      scope: scope,
    ));
    final completer = Completer<List<SheetAssessmentSummary>>();
    pending.add(completer);
    return completer.future;
  }
}

SheetAssessmentSummary _row(String id) => SheetAssessmentSummary.fromJson({
  'id': id,
  'sheetCode': 'NURSE_RECORD',
  'cureNo': 'C001',
  'patientId': 'P001',
  'status': 2,
});

ProviderContainer _container(_RecordRepository repository) {
  final container = ProviderContainer(
    overrides: [nursingRepositoryProvider.overrideWithValue(repository)],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('加载记录文书时过滤、排序并优先选择护理记录', () async {
    final repository = _RecordRepository();
    repository.sheets = [
      SheetLookup(code: 'OTHER', name: '其他记录', category: 'RECORD'),
      SheetLookup(code: 'NURSE_RECORD', name: '护理记录', category: 'RECORD'),
    ];
    final container = _container(repository);
    final provider = recordViewModelProvider('C001');
    container.listen(provider, (_, _) {});

    await container.read(provider.notifier).loadSheets();

    final state = container.read(provider);
    expect(state.sheets.map((s) => s.code), ['OTHER', 'NURSE_RECORD']);
    expect(state.sheetCode, 'NURSE_RECORD');
    expect(state.loadingSheets, isFalse);
    expect(repository.assessmentCalls.single.cureNo, 'C001');
    expect(repository.assessmentCalls.single.sheetCode, 'NURSE_RECORD');
    expect(repository.assessmentCalls.single.scope, 'RECORD');
    repository.pending.single.complete([_row('1')]);
    await Future<void>.delayed(Duration.zero);
    expect(container.read(provider).rows.requireValue.single.id, '1');
  });

  test('旧查询晚返回不会覆盖新查询结果', () async {
    final repository = _RecordRepository();
    repository.sheets = [
      SheetLookup(code: 'NURSE_RECORD', name: '护理记录', category: 'RECORD'),
    ];
    final container = _container(repository);
    final provider = recordViewModelProvider('C001');
    container.listen(provider, (_, _) {});
    final viewModel = container.read(provider.notifier);

    await viewModel.loadSheets();
    viewModel.selectSheet('NURSE_RECORD');
    expect(repository.pending, hasLength(2));

    repository.pending[1].complete([_row('new')]);
    await Future<void>.delayed(Duration.zero);
    repository.pending[0].complete([_row('old')]);
    await Future<void>.delayed(Duration.zero);

    expect(container.read(provider).rows.requireValue.single.id, 'new');
  });

  test('旧刷新晚于新查询返回时不得覆盖新结果', () async {
    final repository = _RecordRepository();
    repository.sheets = [
      SheetLookup(code: 'NURSE_RECORD', name: '护理记录', category: 'RECORD'),
      SheetLookup(code: 'OTHER', name: '其他记录', category: 'RECORD'),
    ];
    final container = _container(repository);
    final provider = recordViewModelProvider('C001');
    container.listen(provider, (_, _) {});
    final viewModel = container.read(provider.notifier);

    await viewModel.loadSheets();
    repository.pending[0].complete([_row('initial')]);
    await Future<void>.delayed(Duration.zero);

    final oldRefresh = viewModel.refresh();
    viewModel.selectSheet('OTHER');
    expect(repository.pending, hasLength(3));
    repository.pending[2].complete([_row('new')]);
    await Future<void>.delayed(Duration.zero);
    repository.pending[1].complete([_row('old-refresh')]);
    await oldRefresh;
    await Future<void>.delayed(Duration.zero);

    expect(container.read(provider).rows.requireValue.single.id, 'new');
  });

  test('连续刷新时仅最后一次响应生效', () async {
    final repository = _RecordRepository();
    repository.sheets = [
      SheetLookup(code: 'NURSE_RECORD', name: '护理记录', category: 'RECORD'),
    ];
    final container = _container(repository);
    final provider = recordViewModelProvider('C001');
    container.listen(provider, (_, _) {});
    final viewModel = container.read(provider.notifier);

    await viewModel.loadSheets();
    repository.pending[0].complete([_row('initial')]);
    await Future<void>.delayed(Duration.zero);

    final first = viewModel.refresh();
    final second = viewModel.refresh();
    repository.pending[2].complete([_row('latest')]);
    await second;
    repository.pending[1].complete([_row('stale')]);
    await first;
    await Future<void>.delayed(Duration.zero);

    expect(container.read(provider).rows.requireValue.single.id, 'latest');
  });

  test('保存后按当前筛选重查，实时事件刷新已应用查询', () async {
    final repository = _RecordRepository();
    repository.sheets = [
      SheetLookup(code: 'NURSE_RECORD', name: '护理记录', category: 'RECORD'),
    ];
    final container = _container(repository);
    final provider = recordViewModelProvider('C001');
    container.listen(provider, (_, _) {});
    final viewModel = container.read(provider.notifier);

    await viewModel.loadSheets();
    repository.pending.single.complete([_row('1')]);
    await Future<void>.delayed(Duration.zero);

    final picked = DateTime(2026, 11, 20);
    viewModel.setFrom(picked);
    await viewModel.onSaved();
    expect(repository.assessmentCalls, hasLength(2));
    expect(
      repository.assessmentCalls.last.from,
      picked.toUtc().toIso8601String(),
    );

    repository.pending[1].complete([_row('2')]);
    await Future<void>.delayed(Duration.zero);
    container.read(recordRealtimeEpochProvider.notifier).state++;
    await Future<void>.delayed(Duration.zero);
    expect(repository.assessmentCalls, hasLength(3));
    repository.pending[2].complete([_row('3')]);
    await Future<void>.delayed(Duration.zero);
    expect(container.read(provider).rows.requireValue.single.id, '3');
  });

  test('文书加载失败暴露错误且不发起列表查询', () async {
    final repository = _RecordRepository()..sheetError = Exception('加载失败');
    final container = _container(repository);
    final provider = recordViewModelProvider('C001');

    await container.read(provider.notifier).loadSheets();

    expect(container.read(provider).sheetError, contains('加载失败'));
    expect(container.read(provider).loadingSheets, isFalse);
    expect(repository.assessmentCalls, isEmpty);
  });
}
