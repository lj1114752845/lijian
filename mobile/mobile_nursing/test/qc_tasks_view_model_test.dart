import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/qc_todo_models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/qc/qc_tasks_page.dart';

class _QcRepository extends NursingRepository {
  _QcRepository() : super(ApiClient(Dio()));

  int issueListCalls = 0;
  int adverseListCalls = 0;
  int scoreListCalls = 0;
  int issueCompleteCalls = 0;
  int adverseCompleteCalls = 0;

  List<QcCheckIssueTodo> issues = const [];
  List<QcAdverseActionTodo> adverseActions = const [];
  List<QcCheckItemTodo> scores = const [];

  @override
  Future<List<QcCheckIssueTodo>> listMyCheckIssues({String? status}) async {
    issueListCalls++;
    return issues;
  }

  @override
  Future<List<QcAdverseActionTodo>> listMyAdverseActions() async {
    adverseListCalls++;
    return adverseActions;
  }

  @override
  Future<List<QcCheckItemTodo>> listMyCheckScores() async {
    scoreListCalls++;
    return scores;
  }

  @override
  Future<void> completeMyCheckIssue(
    int issueId, {
    String? doneNote,
    String? evidenceKey,
    Map<String, dynamic>? evidenceData,
  }) async {
    issueCompleteCalls++;
  }

  @override
  Future<void> completeMyAdverseAction(
    int actionId, {
    String? evidenceKey,
    Map<String, dynamic>? evidenceData,
    String? sheetCode,
    String? recordId,
  }) async {
    adverseCompleteCalls++;
  }
}

CurrentUser _qcUser() => CurrentUser(
  id: 1,
  empNo: 'N001',
  name: '测试护士',
  reserved: false,
  roles: const [],
  permissions: const [Perm.qcCheck, Perm.qcAdverse],
  dataScope: DataScopeData(all: false, wards: const [], depts: const []),
);

QcCheckIssueTodo _issue(int id) => QcCheckIssueTodo(
  id: id,
  planId: 10,
  planNo: 'QC-$id',
  planTitle: '质控计划',
  description: '整改项 $id',
  status: WorkStatus.pending,
);

QcAdverseActionTodo _adverse(int id) => QcAdverseActionTodo(
  id: id,
  eventId: 20,
  eventNo: 'AE-1',
  eventTitle: '不良事件',
  content: '整改措施 $id',
  status: WorkStatus.pending,
);

QcCheckPendingLine _issueLine(QcTaskBlock block, int id) =>
    (block as QcCheckPlanBlock).groups
        .whereType<QcCheckIssueGroup>()
        .expand((group) => group.lines)
        .firstWhere((line) => line.todo.id == id);

QcAdversePendingLine _adverseLine(QcTaskBlock block, int id) =>
    (block as QcAdverseEventBlock).measures
        .firstWhere((measure) => measure.actionId == id)
        .lines
        .first;

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  late _QcRepository repository;
  late ProviderContainer container;

  setUp(() {
    repository = _QcRepository();
    container = ProviderContainer(
      overrides: [
        nursingRepositoryProvider.overrideWithValue(repository),
        currentUserProvider.overrideWithValue(_qcUser()),
      ],
    );
    addTearDown(container.dispose);
  });

  test('确认整改只更新对应行，不重拉质控列表', () async {
    repository.issues = [_issue(1), _issue(2)];
    final future = container.read(qcTasksProvider.future);
    final initial = await future;
    final second = _issueLine(initial[0], 2);
    expect(second.done, isFalse);

    await container
        .read(qcTasksProvider.notifier)
        .completeCheckIssue(1, lineKey: 'check-1-CONFIRM');

    final blocks = container.read(qcTasksProvider).requireValue;
    expect(_issueLine(blocks[0], 1).done, isTrue);
    expect(_issueLine(blocks[0], 2).done, isFalse);
    expect(repository.issueCompleteCalls, 1);
    expect(repository.issueListCalls, 1);
    expect(repository.adverseListCalls, 1);
    expect(repository.scoreListCalls, 1);
  });

  test('确认不良事件措施只更新对应行，不重拉列表', () async {
    repository.adverseActions = [_adverse(3), _adverse(4)];
    await container.read(qcTasksProvider.future);

    await container
        .read(qcTasksProvider.notifier)
        .completeAdverseAction(3, lineKey: 'adverse-3-CONFIRM');

    final block = container
        .read(qcTasksProvider)
        .requireValue
        .whereType<QcAdverseEventBlock>()
        .single;
    expect(_adverseLine(block, 3).done, isTrue);
    expect(_adverseLine(block, 4).done, isFalse);
    expect(repository.adverseCompleteCalls, 1);
    expect(repository.adverseListCalls, 1);
  });

  test('检查用例在 ViewModel 内准备证据文书并局部点亮', () async {
    repository.issues = [
      const QcCheckIssueTodo(
        id: 7,
        planId: 10,
        planNo: 'QC-7',
        planTitle: '质控计划',
        description: '整改项',
        status: WorkStatus.pending,
        cureNo: 'C007',
        wardCode: 'W01',
        evidenceForms: [
          QcEvidenceForm(
            key: 'photo',
            name: '整改照片',
            config: {'items': <dynamic>[]},
          ),
        ],
      ),
    ];
    final initial = await container.read(qcTasksProvider.future);
    final line = _issueLine(initial[0], 7);
    container.listen(qcTasksBusyKeyProvider, (_, _) {});
    QcSheetRequest? request;

    final outcome = await container
        .read(qcTasksProvider.notifier)
        .runCheck(
          line,
          openSheet: (value) async {
            request = value;
            return true;
          },
        );

    expect(outcome.evidenceSaved, isTrue);
    expect(request?.sheetCode, 'QC_CHECK_EVIDENCE');
    expect(request?.submitKind, 'check-evidence');
    expect(request?.cureNo, 'C007');
    expect(request?.checkIssueId, 7);
    expect(
      _issueLine(container.read(qcTasksProvider).requireValue[0], 7).done,
      isTrue,
    );
    expect(repository.issueListCalls, 1);
    expect(container.read(qcTasksBusyKeyProvider), isNull);
  });

  test('查看已交证但快照缺失时返回错误并释放忙碌状态', () async {
    repository.issues = [
      const QcCheckIssueTodo(
        id: 8,
        planId: 10,
        planNo: 'QC-8',
        planTitle: '质控计划',
        description: '整改项',
        status: WorkStatus.pending,
        evidenceForms: [
          QcEvidenceForm(
            key: 'photo',
            name: '整改照片',
            config: {'items': <dynamic>[]},
          ),
        ],
      ),
    ];
    final initial = await container.read(qcTasksProvider.future);
    final line = _issueLine(initial[0], 8);
    container.read(qcTasksProvider.notifier).markEvidenceSaved(line.key);
    container.listen(qcTasksBusyKeyProvider, (_, _) {});

    await expectLater(
      container
          .read(qcTasksProvider.notifier)
          .runCheck(
            _issueLine(container.read(qcTasksProvider).requireValue[0], 8),
            openSheet: (_) async => true,
          ),
      throwsA(isA<StateError>().having((e) => e.message, 'message', '该证据尚未填写')),
    );
    expect(container.read(qcTasksBusyKeyProvider), isNull);
  });

  test('证据保存只点亮对应行，查看时才补该行快照', () async {
    repository.issues = [
      const QcCheckIssueTodo(
        id: 5,
        planId: 10,
        planNo: 'QC-5',
        planTitle: '质控计划',
        description: '整改项',
        status: WorkStatus.pending,
        evidenceForms: [
          QcEvidenceForm(
            key: 'photo',
            name: '整改照片',
            config: {'items': <dynamic>[]},
          ),
        ],
      ),
    ];
    await container.read(qcTasksProvider.future);
    const lineKey = 'check-5-EVIDENCE-photo';

    container.read(qcTasksProvider.notifier).markEvidenceSaved(lineKey);
    var line = _issueLine(container.read(qcTasksProvider).requireValue[0], 5);
    expect(line.done, isTrue);
    expect(line.evidence?.data, isNull);
    expect(repository.issueListCalls, 1);

    repository.issues = [
      const QcCheckIssueTodo(
        id: 5,
        planId: 10,
        planNo: 'QC-5',
        planTitle: '质控计划',
        description: '整改项',
        status: WorkStatus.pending,
        evidenceForms: [
          QcEvidenceForm(
            key: 'photo',
            name: '整改照片',
            config: {'items': <dynamic>[]},
            data: {'url': '/uploads/qc-5.jpg'},
            done: true,
          ),
        ],
      ),
    ];
    final evidence = await container
        .read(qcTasksProvider.notifier)
        .evidenceFor(lineKey);

    expect(evidence?.data, {'url': '/uploads/qc-5.jpg'});
    expect(repository.issueListCalls, 2);
    expect(repository.adverseListCalls, 1);
    expect(repository.scoreListCalls, 1);
    line = _issueLine(container.read(qcTasksProvider).requireValue[0], 5);
    expect(line.done, isTrue);
    expect(line.evidence?.data, {'url': '/uploads/qc-5.jpg'});
  });
}
