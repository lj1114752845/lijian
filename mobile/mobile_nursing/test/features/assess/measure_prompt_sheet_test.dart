import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/assess/measure_prompt_sheet.dart';
import 'package:mobile_nursing/features/assess/measure_prompt_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class _MeasureRepository extends NursingRepository {
  _MeasureRepository() : super(ApiClient(Dio()));

  List<Map<String, dynamic>>? submittedItems;
  String? patientId;
  String? cureNo;
  String? visitId;
  String? tplCode;
  String? sourceRuleCode;
  String? sourceRecordId;
  String? sourceSheetCode;
  String? reason;
  Future<List<String>> Function()? onApply;
  int applyCalls = 0;

  @override
  Future<List<String>> applyCareMeasures({
    required String patientId,
    required String cureNo,
    String? visitId,
    required String tplCode,
    required List<Map<String, dynamic>> items,
    String? sourceRuleCode,
    String? sourceRecordId,
    String? sourceSheetCode,
    String? reason,
  }) {
    this.patientId = patientId;
    this.cureNo = cureNo;
    this.visitId = visitId;
    this.tplCode = tplCode;
    this.sourceRuleCode = sourceRuleCode;
    this.sourceRecordId = sourceRecordId;
    this.sourceSheetCode = sourceSheetCode;
    this.reason = reason;
    submittedItems = items;
    applyCalls += 1;
    return onApply?.call() ?? Future.value(['ITEM_A', 'ITEM_B']);
  }
}

CareMeasurePrompt _prompt() => CareMeasurePrompt(
  ruleCode: 'RULE_A',
  tplCode: 'TPL_A',
  tplName: '高危措施',
  reason: '高危',
  items: [
    CareMeasureItem.fromJson({
      'itemCode': 'ITEM_A',
      'itemName': '巡视',
      'freq': 'q2h',
      'execType': 'patrol',
      'execLimit': 3,
      'exists': true,
      'executed': true,
    }),
    CareMeasureItem.fromJson({
      'itemCode': 'ITEM_B',
      'itemName': '复核',
      'freq': 'ST',
      'execType': 'patrol',
      'execLimit': null,
      'exists': false,
      'executed': false,
    }),
  ],
);

MeasurePromptArgs _args() => MeasurePromptArgs(
  prompt: _prompt(),
  patientId: 'P001',
  cureNo: 'C001',
  visitId: 'V001',
  sourceRecordId: 'REC001',
  sourceSheetCode: 'SHEET_A',
);

ProviderContainer _container(
  _MeasureRepository repository,
  MeasurePromptArgs args,
) {
  final container = ProviderContainer(
    overrides: [nursingRepositoryProvider.overrideWithValue(repository)],
  );
  container.listen(measurePromptViewModelProvider(args), (_, _) {});
  addTearDown(container.dispose);
  return container;
}

Widget _host(_MeasureRepository repository, {CareMeasurePrompt? prompt}) {
  return ProviderScope(
    overrides: [nursingRepositoryProvider.overrideWithValue(repository)],
    child: MaterialApp(
      home: Scaffold(
        body: Builder(
          builder: (context) => TButton(
            onPressed: () => openMeasurePromptSheet(
              context,
              prompt: prompt ?? _prompt(),
              patientId: 'P001',
              cureNo: 'C001',
              visitId: 'V001',
              sourceRecordId: 'REC001',
            ),
            child: const Text('打开措施'),
          ),
        ),
      ),
    ),
  );
}

Future<void> _openPrompt(
  WidgetTester tester,
  _MeasureRepository repository, {
  CareMeasurePrompt? prompt,
}) async {
  await tester.pumpWidget(_host(repository, prompt: prompt));
  await tester.tap(find.text('打开措施'));
  await tester.pumpAndSettle();
}

Future<void> _selectExisting(WidgetTester tester) async {
  await tester.tap(find.byType(TCheckbox).first);
  await tester.pumpAndSettle();
  expect(find.text('确认重新开立措施'), findsOneWidget);
  await tester.tap(find.text('确认并勾选'));
  await tester.pumpAndSettle();
}

Future<void> _confirmSubmission(WidgetTester tester) async {
  await tester.tap(find.text('确定'));
  await tester.pumpAndSettle();
  await tester.tap(find.text('确定').last);
  await tester.pumpAndSettle();
}

void main() {
  test('措施提示解析并只显示是否已有与是否已执行', () {
    final item = CareMeasureItem.fromJson({
      'itemCode': 'ITEM',
      'itemName': '巡视',
      'freq': 'q2h',
      'execType': 'patrol',
      'execLimit': 3,
      'exists': true,
      'executed': true,
    });

    expect(item.execLimit, 3);
    expect(item.exists, isTrue);
    expect(item.executed, isTrue);
    expect(measureExecutionText(item), '已有该措施：是｜已有执行记录：是');
    expect(
      measureExecutionText(
        CareMeasureItem.fromJson({
          ...{
            'itemCode': 'ITEM',
            'itemName': '巡视',
            'freq': 'q2h',
            'execType': 'patrol',
            'execLimit': 3,
            'exists': true,
            'executed': true,
          },
          'active': true,
        }),
      ),
      '已有该措施：是｜已有执行记录：是｜生效中，勾选将重开',
    );
  });

  test('间隔项默认模板次数且 ST 不提交次数', () {
    final args = _args();
    final container = _container(_MeasureRepository(), args);
    final provider = measurePromptViewModelProvider(args);
    final viewModel = container.read(provider.notifier);

    expect(container.read(provider).generateCountByCode, {'ITEM_A': 3});
    expect(viewModel.submissionItems, isEmpty);

    viewModel.toggle('ITEM_A');
    viewModel.toggle('ITEM_B');

    expect(viewModel.submissionItems, [
      {'itemCode': 'ITEM_A', 'freq': 'q2h', 'generateCount': 3},
      {'itemCode': 'ITEM_B', 'freq': 'ST'},
    ]);
    expect(viewModel.invalidCountCode, isNull);
    expect(viewModel.confirmationText, contains('巡视（q2h，生成 3 次）'));
    expect(viewModel.confirmationText, contains('复核（ST）'));
    expect(viewModel.confirmationText, isNot(contains('复核（ST，不限次数）')));
  });

  test('生效措施默认不勾选且可按本次配置重新开立', () async {
    final repository = _MeasureRepository();
    final activeItem = CareMeasureItem.fromJson({
      'itemCode': 'ITEM_ACTIVE',
      'itemName': '巡视',
      'freq': 'q2h',
      'execType': 'patrol',
      'execLimit': 3,
      'exists': true,
      'executed': true,
      'active': true,
      'activeFreq': 'q4h',
      'activeExecLimit': 7,
    });
    final historyItem = CareMeasureItem.fromJson({
      'itemCode': 'ITEM_HISTORY',
      'itemName': '历史巡视',
      'freq': 'q2h',
      'execType': 'patrol',
      'execLimit': 3,
      'exists': true,
      'executed': true,
    });
    final args = MeasurePromptArgs(
      prompt: CareMeasurePrompt(
        ruleCode: 'RULE_A',
        tplCode: 'TPL_A',
        tplName: '高危措施',
        items: [activeItem, historyItem],
      ),
      patientId: 'P001',
      cureNo: 'C001',
      sourceRecordId: 'REC001',
    );
    final container = _container(repository, args);
    final provider = measurePromptViewModelProvider(args);
    final viewModel = container.read(provider.notifier);

    expect(container.read(provider).selected, isEmpty);
    expect(container.read(provider).freqByCode['ITEM_ACTIVE'], 'q2h');
    expect(container.read(provider).generateCountByCode['ITEM_ACTIVE'], 3);
    expect(viewModel.replacementNotice('ITEM_ACTIVE'), contains('保留完成记录'));
    expect(viewModel.replacementNotice('ITEM_HISTORY'), contains('保留历史记录'));

    viewModel.toggle('ITEM_ACTIVE');
    viewModel.setFrequency('ITEM_ACTIVE', 'q4h');
    viewModel.setGenerateCount('ITEM_ACTIVE', 2);
    expect(viewModel.submissionItems, [
      {'itemCode': 'ITEM_ACTIVE', 'freq': 'q4h', 'generateCount': 2},
    ]);
    expect(viewModel.invalidCountCode, isNull);
    expect(viewModel.confirmationText, contains('本次新开 1 项措施'));
    expect(viewModel.confirmationText, contains('巡视（q4h，生成 2 次）'));

    expect(await viewModel.submit(), ['ITEM_A', 'ITEM_B']);
    expect(repository.submittedItems, [
      {'itemCode': 'ITEM_ACTIVE', 'freq': 'q4h', 'generateCount': 2},
    ]);
  });

  test('空确认表示不新增措施且保留已生效措施', () {
    final args = _args();
    final container = _container(_MeasureRepository(), args);

    expect(
      container
          .read(measurePromptViewModelProvider(args).notifier)
          .confirmationText,
      '未新开措施，确定后将保留已生效措施与默认项（如风险标）。是否继续？',
    );
  });

  test('次数允许 -1，拒绝 0 和空值', () async {
    final repository = _MeasureRepository();
    final args = _args();
    final container = _container(repository, args);
    final viewModel = container.read(
      measurePromptViewModelProvider(args).notifier,
    );
    viewModel.toggle('ITEM_A');

    viewModel.setGenerateCount('ITEM_A', -1);
    expect(viewModel.invalidCountCode, isNull);
    expect(viewModel.confirmationText, contains('不限次数'));

    viewModel.setGenerateCount('ITEM_A', 0);
    expect(viewModel.invalidCountCode, 'ITEM_A');
    expect(await viewModel.submit(), isNull);
    expect(
      container.read(measurePromptViewModelProvider(args)).error,
      '请选择不限次数，或输入大于等于 1 的整数',
    );
    expect(repository.submittedItems, isNull);

    viewModel.setGenerateCount('ITEM_A', null);
    expect(viewModel.invalidCountCode, 'ITEM_A');
    expect(await viewModel.submit(), isNull);
    expect(repository.submittedItems, isNull);
  });

  test('频次切换不提交 ST 次数且保留间隔次数快照', () {
    final args = _args();
    final container = _container(_MeasureRepository(), args);
    final viewModel = container.read(
      measurePromptViewModelProvider(args).notifier,
    );
    viewModel.toggle('ITEM_A');
    viewModel.setGenerateCount('ITEM_A', 5);

    viewModel.setFrequency('ITEM_A', 'ST');
    expect(viewModel.submissionItems.single, {
      'itemCode': 'ITEM_A',
      'freq': 'ST',
    });

    viewModel.setFrequency('ITEM_A', 'q4h');
    expect(viewModel.submissionItems.single, {
      'itemCode': 'ITEM_A',
      'freq': 'q4h',
      'generateCount': 5,
    });
  });

  test('提交透传次数快照与归档来源', () async {
    final repository = _MeasureRepository();
    final args = _args();
    final container = _container(repository, args);
    final provider = measurePromptViewModelProvider(args);
    final viewModel = container.read(provider.notifier);
    viewModel.toggle('ITEM_A');
    viewModel.setGenerateCount('ITEM_A', -1);

    final applied = await viewModel.submit();

    expect(applied, ['ITEM_A', 'ITEM_B']);
    expect(repository.submittedItems, [
      {'itemCode': 'ITEM_A', 'freq': 'q2h', 'generateCount': -1},
    ]);
    expect(repository.patientId, 'P001');
    expect(repository.cureNo, 'C001');
    expect(repository.visitId, 'V001');
    expect(repository.tplCode, 'TPL_A');
    expect(repository.sourceRuleCode, 'RULE_A');
    expect(repository.sourceRecordId, 'REC001');
    expect(repository.sourceSheetCode, 'SHEET_A');
    expect(repository.reason, '高危');
    expect(container.read(provider).applying, isFalse);
  });

  test('提交期间拒绝修改选择频次和次数并保持提交快照', () async {
    final repository = _MeasureRepository();
    final args = _args();
    final container = _container(repository, args);
    final provider = measurePromptViewModelProvider(args);
    final viewModel = container.read(provider.notifier);
    viewModel.toggle('ITEM_A');
    final retry = Completer<List<String>>();
    repository.onApply = () => retry.future;

    final submitting = viewModel.submit();
    final snapshot = viewModel.submissionItems;
    viewModel.toggle('ITEM_A');
    viewModel.setFrequency('ITEM_A', 'ST');
    viewModel.setGenerateCount('ITEM_A', 0);

    expect(viewModel.submissionItems, snapshot);
    expect(container.read(provider).applying, isTrue);

    retry.complete(['ITEM_A']);
    expect(await submitting, ['ITEM_A']);
    expect(repository.submittedItems, snapshot);
    expect(container.read(provider).applying, isFalse);
  });

  test('接口异常进入错误态，重试成功后清除错误', () async {
    final repository = _MeasureRepository();
    final args = _args();
    final provider = measurePromptViewModelProvider(args);
    final container = _container(repository, args);
    final viewModel = container.read(provider.notifier);
    viewModel.toggle('ITEM_A');
    repository.onApply = () =>
        Future<List<String>>.error(ApiException('该病人已有措施，不能重复应用'));

    expect(await viewModel.submit(), isNull);
    expect(container.read(provider).error, '该病人已有措施，不能重复应用');
    expect(container.read(provider).applying, isFalse);

    repository.onApply = () => Future.value(['ITEM_A']);
    expect(await viewModel.submit(), ['ITEM_A']);
    expect(container.read(provider).error, isNull);
    expect(container.read(provider).applying, isFalse);
    expect(repository.applyCalls, 2);
  });

  test('普通异常只暴露安全文案', () async {
    final repository = _MeasureRepository();
    final args = _args();
    final provider = measurePromptViewModelProvider(args);
    final container = _container(repository, args);
    final viewModel = container.read(provider.notifier);
    viewModel.toggle('ITEM_A');
    repository.onApply = () => Future<List<String>>.error(
      Exception('raw token should never reach the view'),
    );

    expect(await viewModel.submit(), isNull);
    expect(container.read(provider).error, '应用措施失败，请稍后重试');
    expect(container.read(provider).error, isNot(contains('raw token')));
    expect(container.read(provider).applying, isFalse);
  });

  testWidgets('提交失败展示 VM 错误态并提供重试', (tester) async {
    final repository = _MeasureRepository();
    final retry = Completer<List<String>>();
    var calls = 0;
    repository.onApply = () {
      calls += 1;
      if (calls == 1) {
        return Future<List<String>>.error(ApiException('措施应用业务失败'));
      }
      return retry.future;
    };
    await _openPrompt(tester, repository);
    await _selectExisting(tester);
    await _confirmSubmission(tester);

    expect(find.text('措施应用业务失败'), findsOneWidget);
    expect(find.text('重试'), findsOneWidget);
    expect(repository.applyCalls, 1);

    await tester.tap(find.text('重试'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('确定').last);
    await tester.pump();
    expect(repository.applyCalls, 2);
    expect(find.text('提交中…'), findsOneWidget);

    retry.complete(['ITEM_A']);
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });

  testWidgets('提交期间系统返回不关闭页面且迟到成功正常退出', (tester) async {
    final repository = _MeasureRepository();
    final retry = Completer<List<String>>();
    repository.onApply = () => retry.future;
    await _openPrompt(tester, repository);
    await _selectExisting(tester);
    await _confirmSubmission(tester);

    expect(find.text('提交中…'), findsOneWidget);
    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(find.text('高危措施'), findsOneWidget);

    retry.complete(['ITEM_A']);
    await tester.pumpAndSettle();
    expect(find.text('高危措施'), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('间隔措施只提供不限和自定义次数入口', (tester) async {
    await _openPrompt(tester, _MeasureRepository());
    await _selectExisting(tester);

    expect(find.text('生成次数：自定义 3 次'), findsOneWidget);
    await tester.tap(find.text('生成次数：自定义 3 次'));
    await tester.pumpAndSettle();
    expect(find.text('不限次数'), findsOneWidget);
    expect(find.text('自定义 3 次'), findsOneWidget);
    expect(find.text('自定义次数…'), findsOneWidget);
    expect(find.text('3 次'), findsNothing);
    expect(find.text('6 次'), findsNothing);
    expect(find.text('9 次'), findsNothing);

    await tester.tap(find.text('不限次数'));
    await tester.pumpAndSettle();
    expect(find.text('生成次数：不限次数'), findsOneWidget);
  });

  testWidgets('自定义生成次数输入正整数', (tester) async {
    await _openPrompt(tester, _MeasureRepository());
    await _selectExisting(tester);
    await tester.tap(find.text('生成次数：自定义 3 次'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('自定义次数…'));
    await tester.pumpAndSettle();

    expect(find.text('自定义生成次数'), findsOneWidget);
    await tester.enterText(find.byType(TInput), '5');
    await tester.tap(find.text('确定').last);
    await tester.pumpAndSettle();

    expect(find.text('生成次数：自定义 5 次'), findsOneWidget);
    expect(find.textContaining('-1'), findsNothing);
  });

  testWidgets('ST 措施选中后不渲染生成次数控件', (tester) async {
    await _openPrompt(tester, _MeasureRepository());
    await tester.tap(find.byType(TCheckbox).last);
    await tester.pump();

    expect(find.byType(TInput), findsNothing);
    expect(find.text('已有该措施：否｜已有执行记录：否'), findsOneWidget);
  });

  testWidgets('已有措施勾选前提示后果且取消后保持未勾选', (tester) async {
    await _openPrompt(tester, _MeasureRepository());
    final checkbox = tester.widget<TCheckbox>(find.byType(TCheckbox).first);

    expect(find.text('已有该措施：是｜已有执行记录：是'), findsOneWidget);
    expect(checkbox.onChanged, isNotNull);
    await tester.tap(find.byType(TCheckbox).first);
    await tester.pumpAndSettle();
    expect(find.text('确认重新开立措施'), findsOneWidget);
    expect(find.textContaining('保留历史记录'), findsOneWidget);
    await tester.tap(find.text('取消'));
    await tester.pumpAndSettle();
    expect(
      tester.widget<TCheckbox>(find.byType(TCheckbox).first).value,
      isFalse,
    );

    await _selectExisting(tester);
    expect(
      tester.widget<TCheckbox>(find.byType(TCheckbox).first).value,
      isTrue,
    );
  });

  testWidgets('生效措施默认不勾选并允许修改本次频次与次数', (tester) async {
    final prompt = CareMeasurePrompt(
      ruleCode: 'RULE_A',
      tplCode: 'TPL_A',
      tplName: '高危措施',
      items: [
        CareMeasureItem.fromJson({
          'itemCode': 'ITEM_ACTIVE',
          'itemName': '巡视',
          'freq': 'q2h',
          'execType': 'patrol',
          'execLimit': 3,
          'exists': true,
          'executed': true,
          'active': true,
          'activeFreq': 'q4h',
          'activeExecLimit': 7,
        }),
      ],
    );
    await _openPrompt(tester, _MeasureRepository(), prompt: prompt);

    final checkbox = tester.widget<TCheckbox>(find.byType(TCheckbox));
    expect(checkbox.value, isFalse);
    expect(checkbox.onChanged, isNotNull);
    expect(find.text('已有该措施：是｜已有执行记录：是｜生效中，勾选将重开'), findsOneWidget);
    expect(find.text('频次：q2h'), findsOneWidget);

    await _selectExisting(tester);
    expect(find.text('生成次数：自定义 3 次'), findsOneWidget);
    final frequency = tester.widget<TButton>(
      find.ancestor(of: find.text('频次：q2h'), matching: find.byType(TButton)),
    );
    final count = tester.widget<TButton>(
      find.ancestor(
        of: find.text('生成次数：自定义 3 次'),
        matching: find.byType(TButton),
      ),
    );
    expect(frequency.onPressed, isNotNull);
    expect(count.onPressed, isNotNull);
  });
}
