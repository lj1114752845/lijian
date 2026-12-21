import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/features/assess/sheet_page_args.dart';
import 'package:mobile_nursing/features/assess/sheet_view_model.dart';

const _baseArgs = SheetPageArgs(
  sheetCode: 'ASSESS',
  sheetName: '评估单',
  cureNo: 'C001',
  accessPermission: 'clinical:assess',
);

AuthSession _session() => AuthSession(
  accessToken: 'native-token',
  refreshToken: 'refresh-token',
  tokenType: 'Bearer',
  expiresIn: 3600,
  user: CurrentUser(
    id: 1,
    empNo: 'N001',
    name: '测试护士',
    reserved: false,
    roles: const [],
    permissions: const [],
    dataScope: DataScopeData(all: false, wards: const [], depts: const []),
  ),
);

ProviderContainer _container() {
  final container = ProviderContainer(
    overrides: [apiBaseProvider.overrideWith((ref) => 'http://127.0.0.1:8080')],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('准备文书不向 WebView 暴露令牌并保留完整外部参数', () async {
    final container = _container();
    const args = SheetPageArgs(
      sheetCode: 'QC_CHECK_EVIDENCE',
      sheetName: '整改证据',
      cureNo: 'C007',
      accessPermission: 'clinical:qc-check',
      checkIssueId: 7,
      evidenceKey: 'photo',
      submitKind: 'check-evidence',
      wardCode: 'W01',
      extraParams: {'PlanNo': 'QC-7', 'IgnoreEmpty': ''},
    );

    final origin = await container
        .read(sheetViewModelProvider(args).notifier)
        .prepare(
          null,
          readSession: _session,
          serverOrigin: (_) async => 'http://127.0.0.1:34567',
        );

    expect(origin, 'http://127.0.0.1:34567');
    final payload = container
        .read(sheetViewModelProvider(args).notifier)
        .preparedPayload!;
    expect(payload['accessToken'], isEmpty);
    expect(payload['submitKind'], 'check-evidence');
    expect(payload['actionId'], 7);
    expect(payload['evidenceKey'], 'photo');
    expect(payload['wardCode'], 'W01');
    expect(payload['externalParams'], {'CureNo': 'C007', 'PlanNo': 'QC-7'});
  });

  test('评估归档返回保存反馈和护理措施提示', () {
    final container = _container();
    final viewModel = container.read(
      sheetViewModelProvider(_baseArgs).notifier,
    );

    final feedback = viewModel.onSaved({
      'action': 'submit',
      'id': 'R100',
      'measurePrompt': {
        'ruleCode': 'RULE-1',
        'tplCode': 'TPL-1',
        'tplName': '护理措施',
        'items': [
          {'itemCode': 'M1', 'itemName': '巡视'},
        ],
      },
    });

    expect(feedback.message, '已归档');
    expect(feedback.submit, isTrue);
    expect(feedback.recordId, 'R100');
    expect(feedback.shouldOpenMeasurePrompt, isTrue);
    expect(feedback.measurePrompt?.items.single.itemCode, 'M1');
    expect(container.read(sheetViewModelProvider(_baseArgs)).changed, isTrue);
  });

  test('任务归档不提供草稿和护理措施提示', () {
    final container = _container();
    const args = SheetPageArgs(
      sheetCode: 'RECORD',
      cureNo: 'C001',
      accessPermission: 'clinical:tasks',
      nurseTaskId: 'T1',
    );
    final viewModel = container.read(sheetViewModelProvider(args).notifier);

    final draft = viewModel.onSaved({'action': 'draft'});
    final submit = viewModel.onSaved({
      'action': 'submit',
      'measurePrompt': {
        'items': [
          {'itemCode': 'M1', 'itemName': '巡视'},
        ],
      },
    });

    expect(viewModel.hideDraft, isTrue);
    expect(draft.message, '已暂存草稿');
    expect(submit.message, '已归档并完成任务');
    expect(submit.shouldOpenMeasurePrompt, isFalse);
  });

  test('鉴权错误可恢复，刷新失败时退出登录', () async {
    final container = _container();
    const args = SheetPageArgs(
      sheetCode: 'QC_CHECK_EVIDENCE',
      cureNo: '',
      accessPermission: 'clinical:qc-check',
      checkIssueId: 9,
    );
    final viewModel = container.read(sheetViewModelProvider(args).notifier);
    await viewModel.prepare(
      null,
      readSession: _session,
      serverOrigin: (_) async => 'http://127.0.0.1:34567',
    );

    final error = viewModel.handleError({'message': 'HTTP 401：登录已过期'});
    expect(error.authExpired, isTrue);
    expect(container.read(sheetViewModelProvider(args)).saving, isFalse);

    String? logoutReason;
    final result = await viewModel.recoverAuth(
      refresh: () async => false,
      logout: (reason) async => logoutReason = reason,
    );

    expect(result, SheetAuthRecovery.loggedOut);
    expect(logoutReason, '登录已过期，请重新登录');
  });

  test('鉴权刷新成功后更新原生代理令牌', () async {
    final container = _container();
    final viewModel = container.read(
      sheetViewModelProvider(_baseArgs).notifier,
    );
    await viewModel.prepare(
      null,
      readSession: _session,
      serverOrigin: (_) async => 'http://127.0.0.1:34567',
    );

    final result = await viewModel.recoverAuth(
      refresh: () async => true,
      readToken: () => 'new-native-token',
    );

    expect(result, SheetAuthRecovery.refreshed);
  });

  test('失败重试重置 WebView 与引导状态并允许重新准备', () async {
    final container = _container();
    final viewModel = container.read(
      sheetViewModelProvider(_baseArgs).notifier,
    );
    await viewModel.prepare(
      null,
      readSession: _session,
      serverOrigin: (_) async => 'http://127.0.0.1:34567',
    );
    var bootstrapCalls = 0;
    viewModel.markWebReady();
    await viewModel.bootstrap((_) async => bootstrapCalls++);
    expect(bootstrapCalls, 1);
    expect(
      container.read(sheetViewModelProvider(_baseArgs)).bootstrapped,
      isTrue,
    );
    viewModel.failWeb('加载失败');

    viewModel.retry();

    final state = container.read(sheetViewModelProvider(_baseArgs));
    expect(state.error, isNull);
    expect(state.webReady, isFalse);
    expect(state.bootstrapped, isFalse);
    expect(viewModel.preparedPayload, isNull);

    final origin = await viewModel.prepare(
      null,
      readSession: _session,
      serverOrigin: (_) async => 'http://127.0.0.1:34568',
    );
    expect(origin, 'http://127.0.0.1:34568');
    expect(viewModel.preparedPayload, isNotNull);

    viewModel.markWebReady();
    await viewModel.bootstrap((_) async => bootstrapCalls++);
    expect(bootstrapCalls, 2);
    expect(
      container.read(sheetViewModelProvider(_baseArgs)).bootstrapped,
      isTrue,
    );
  });
}
