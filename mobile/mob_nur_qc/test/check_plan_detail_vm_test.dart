import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/features/check/check_plan_detail_view_model.dart';

QcCheckScore _score({
  required int id,
  required int itemId,
  required num maxScore,
  String? result,
  bool required = true,
  List<QcCheckEvidenceForm>? evidenceForms,
}) {
  return QcCheckScore(
    id: id,
    recordId: 1,
    itemId: itemId,
    itemContent: '条目$itemId',
    itemRole: 'PEER',
    itemRoleLabel: '互查',
    maxScore: maxScore,
    required: required,
    sortOrder: itemId,
    result: result,
    score: 0,
    evidenceForms: evidenceForms,
  );
}

QcCheckPlan _plan({
  required String status,
  List<QcCheckScore> scores = const [],
  List<QcCheckIssue> issues = const [],
}) {
  return QcCheckPlan(
    id: 1,
    planNo: 'P1',
    checklistId: 1,
    title: '测试计划',
    plannedDate: '2026-01-01',
    status: status,
    statusLabel: status,
    record: QcCheckRecord(
      id: 1,
      planId: 1,
      checklistId: 1,
      status: 'DRAFT',
      statusLabel: '草稿',
      scoreGot: 0,
      scoreMax: 10,
      scores: scores,
      issues: issues,
    ),
  );
}

QcCheckIssue _issue({
  required int id,
  required int status,
  String? followupResult,
}) {
  return QcCheckIssue(
    id: id,
    recordId: 1,
    description: '问题$id',
    severity: 'MINOR',
    severityLabel: '一般',
    status: status,
    followupResult: followupResult,
  );
}

void main() {
  late ProviderContainer container;
  late CheckPlanDetailVm vm;

  setUp(() {
    container = ProviderContainer();
    vm = container.read(checkPlanDetailVmProvider(1).notifier);
  });

  tearDown(() => container.dispose());

  group('pointsForResult', () {
    test('PASS 计满分', () {
      expect(vm.pointsForResult('PASS', 10), 10);
      expect(vm.pointsForResult('pass', 5), 5);
    });
    test('非 PASS 不计分', () {
      expect(vm.pointsForResult('FAIL', 10), 0);
      expect(vm.pointsForResult(null, 10), 0);
      expect(vm.pointsForResult('', 10), 0);
    });
  });

  group('liveScoreTotals', () {
    test('草稿 PASS 计入得分', () {
      final scores = [
        _score(id: 1, itemId: 11, maxScore: 10, result: null),
        _score(id: 2, itemId: 12, maxScore: 5, result: 'FAIL'),
      ];
      vm.scoreDrafts[11] = CheckScoreDraft(result: 'PASS');
      final live = vm.liveScoreTotals(scores);
      expect(live.max, 15);
      expect(live.got, 10);
    });
    test('无草稿时用服务端结果', () {
      final scores = [
        _score(id: 1, itemId: 11, maxScore: 10, result: 'PASS'),
      ];
      final live = vm.liveScoreTotals(scores);
      expect(live.got, 10);
      expect(live.max, 10);
    });
    test('NA 与未评不计入分母（与后端 computeTotals 一致）', () {
      final scores = [
        _score(id: 1, itemId: 11, maxScore: 10, result: 'PASS'),
        _score(id: 2, itemId: 12, maxScore: 5, result: 'NA'),
        _score(id: 3, itemId: 13, maxScore: 8, result: null),
      ];
      final live = vm.liveScoreTotals(scores);
      expect(live.max, 10);
      expect(live.got, 10);
    });
    test('草稿改 NA 后该条退出分母', () {
      final scores = [
        _score(id: 1, itemId: 11, maxScore: 10, result: 'FAIL'),
        _score(id: 2, itemId: 12, maxScore: 5, result: 'PASS'),
      ];
      vm.scoreDrafts[11] = CheckScoreDraft(result: 'NA');
      final live = vm.liveScoreTotals(scores);
      expect(live.max, 5);
      expect(live.got, 5);
    });
    test('NA 文案为「不计入分母」', () {
      expect(vm.itemScoreHint('NA', 5), '本条不适用（不计入分母）');
    });
  });

  group('validateSubmit', () {
    test('必填未评返回错误', () {
      final p = _plan(
        status: 'IN_PROGRESS',
        scores: [_score(id: 1, itemId: 11, maxScore: 10)],
      );
      expect(vm.validateSubmit(p), isNotNull);
    });
    test('必填已评通过', () {
      final p = _plan(
        status: 'IN_PROGRESS',
        scores: [_score(id: 1, itemId: 11, maxScore: 10, result: 'PASS')],
      );
      vm.scoreDrafts[11] = CheckScoreDraft(result: 'PASS');
      expect(vm.validateSubmit(p), isNull);
    });
  });

  group('hydrate 草稿保留（打分草稿丢失缺陷回归）', () {
    test('force 重灌（下拉刷新/保存后刷新）保留未保存本地打分', () {
      final p = _plan(
        status: 'IN_PROGRESS',
        scores: [
          _score(id: 1, itemId: 11, maxScore: 10, result: null),
          _score(id: 2, itemId: 12, maxScore: 10, result: null),
        ],
      );
      vm.hydrate(p);
      vm.setScoreResult(11, 'PASS');
      vm.setScoreResult(12, 'FAIL');
      // 下拉刷新/保存后刷新走 force:true，服务端仍 null，不得清掉本地选择
      vm.hydrate(p, force: true);
      expect(vm.scoreDrafts[11]?.result, 'PASS');
      expect(vm.scoreDrafts[12]?.result, 'FAIL');
    });
    test('force 重灌时服务端已保存结果优先于本地旧草稿', () {
      final p = _plan(
        status: 'IN_PROGRESS',
        scores: [_score(id: 1, itemId: 11, maxScore: 10, result: null)],
      );
      vm.hydrate(p);
      vm.setScoreResult(11, 'PASS');
      final saved = _plan(
        status: 'IN_PROGRESS',
        scores: [_score(id: 1, itemId: 11, maxScore: 10, result: 'FAIL')],
      );
      vm.hydrate(saved, force: true);
      expect(vm.scoreDrafts[11]?.result, 'FAIL');
    });
    test('非 force 指纹变化（SSE）保留本地打分', () {
      final p = _plan(
        status: 'IN_PROGRESS',
        scores: [_score(id: 1, itemId: 11, maxScore: 10, result: null)],
      );
      vm.hydrate(p);
      vm.setScoreResult(11, 'PASS');
      final bumped = _plan(
        status: 'IN_PROGRESS',
        scores: [_score(id: 1, itemId: 11, maxScore: 10, result: null)],
      );
      vm.hydrate(bumped, keepLocalScores: true);
      expect(vm.scoreDrafts[11]?.result, 'PASS');
    });
  });

  group('VM 重建草稿保留（autoDispose 生命周期回归）', () {
    test('autoDispose 释放监听后 VM 重建，未保存打分不得丢失', () async {
      final p = _plan(
        status: 'IN_PROGRESS',
        scores: [
          _score(id: 1, itemId: 11, maxScore: 10, result: null),
          _score(id: 2, itemId: 12, maxScore: 10, result: null),
        ],
      );
      final sub = container.listen(checkPlanDetailVmProvider(1), (_, __) {});
      vm.hydrate(p);
      vm.setScoreResult(11, 'PASS');
      vm.setScoreResult(12, 'FAIL');
      // 模拟页面短暂失去监听（熄屏/路由切换/SSE 重建间隙）→ autoDispose 销毁 VM
      sub.close();
      await Future<void>.delayed(Duration.zero);
      final vm2 = container.read(checkPlanDetailVmProvider(1).notifier);
      vm2.hydrate(p);
      expect(vm2.scoreDrafts[11]?.result, 'PASS');
      expect(vm2.scoreDrafts[12]?.result, 'FAIL');
    });
  });

  group('canClose', () {
    test('整改中且无问题可关', () {
      final p = _plan(status: 'IMPROVING');
      expect(vm.canClose(p), isTrue);
    });
    test('非整改中不可关', () {
      final p = _plan(status: 'IN_PROGRESS');
      expect(vm.canClose(p), isFalse);
    });
    test('问题未有效随访不可关', () {
      final p = _plan(
        status: 'IMPROVING',
        issues: [_issue(id: 1, status: 1, followupResult: 'INEFFECTIVE')],
      );
      expect(vm.canClose(p), isFalse);
    });
  });
}
