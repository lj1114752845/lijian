import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';
import 'package:mob_nur_qc/core/utils/check_result.dart';
import 'package:mob_nur_qc/core/utils/format.dart';

export 'package:mob_nur_qc/core/utils/check_result.dart'
    show checkResultOpts, checkEvidencePartOpts, checkResultLabel, checkEvidencePartLabel;

/// 检查计划详情异步数据（SSE bump 时刷新）。
final checkPlanProvider =
    FutureProvider.autoDispose.family<QcCheckPlan, int>((ref, id) {
  ref.watch(qcCheckRealtimeBumpProvider);
  return ref.watch(qcRepositoryProvider).getCheckPlan(id);
});

final checkPlanDetailVmProvider = NotifierProvider.autoDispose
    .family<CheckPlanDetailVm, CheckPlanDetailUi, int>(CheckPlanDetailVm.new);

/// 仅用于触发 View 重建（草稿变更 / busy）。
class CheckPlanDetailUi {
  const CheckPlanDetailUi({this.busy = false, this.revision = 0});

  final bool busy;
  final int revision;

  CheckPlanDetailUi copyWith({bool? busy, int? revision}) => CheckPlanDetailUi(
        busy: busy ?? this.busy,
        revision: revision ?? this.revision,
      );
}

class CheckScoreDraft {
  CheckScoreDraft({this.result, this.remark = ''});
  String? result;
  String remark;
}

class CheckEvidenceReqDraft {
  CheckEvidenceReqDraft({
    required this.name,
    required this.parts,
    required this.label,
  });

  String name;
  Set<String> parts;
  String label;
}

class CheckIssueDraft {
  CheckIssueDraft({
    this.id,
    this.itemId,
    this.itemContent,
    required this.description,
    this.severity = 'MINOR',
    this.ownerEmpNo,
    this.ownerName,
    this.dueDate,
    this.cureNo = '',
    List<CheckEvidenceReqDraft>? evidenceReqs,
  }) : evidenceReqs = evidenceReqs ?? <CheckEvidenceReqDraft>[];

  int? id;
  int? itemId;
  String? itemContent;
  String description;
  String severity;
  String? ownerEmpNo;
  String? ownerName;
  String? dueDate;
  String cureNo;
  List<CheckEvidenceReqDraft> evidenceReqs;
}

/// 与 PC `ISSUE_SEVERITY_OPTIONS` 一致
const checkSeverityOpts = <(String, String)>[
  ('MINOR', '一般'),
  ('MAJOR', '较重'),
  ('CRITICAL', '严重'),
];

/// 页面会话级打分草稿缓存：key=planId。
/// VM 为 autoDispose，熄屏/路由切换/SSE 重建间隙会销毁重建，内存草稿随之清空
/// （「打分草稿滚动丢失」根因）。草稿写入时同步到此缓存，VM 重建后按 itemId 恢复；
/// 提交/取消成功后清除，避免下一轮检查串用旧草稿。
final Map<int, Map<int, CheckScoreDraft>> _sessionScoreDrafts = {};

/// 检查计划详情：草稿、提交、交证本地拼装、SSE keepLocal。
class CheckPlanDetailVm
    extends AutoDisposeFamilyNotifier<CheckPlanDetailUi, int> {
  late final TextEditingController summary;
  final scoreDrafts = <int, CheckScoreDraft>{};
  final issueDrafts = <CheckIssueDraft>[];

  /// 交证已落库后本地标记 done，避免整单重拉冲掉未保存评定。key = `$scoreOrIssueId:$formKey`
  final localEvidenceDone = <String>{};

  int? _hydratedRecordId;
  String? _hydratedFp;

  int get planId => arg;

  bool get busy => state.busy;

  @override
  CheckPlanDetailUi build(int arg) {
    summary = TextEditingController();
    ref.onDispose(summary.dispose);
    // autoDispose 重建后按 itemId 恢复未保存草稿（会话级缓存）
    final cached = _sessionScoreDrafts[arg];
    if (cached != null) {
      scoreDrafts.addAll(
        cached.map((k, v) => MapEntry(k, CheckScoreDraft(result: v.result, remark: v.remark))),
      );
    }
    return const CheckPlanDetailUi();
  }

  void _persistScoreDrafts() {
    _sessionScoreDrafts[planId] = scoreDrafts.map(
      (k, v) => MapEntry(k, CheckScoreDraft(result: v.result, remark: v.remark)),
    );
  }

  /// 页面卡片 putIfAbsent 初始化草稿后调用，保证会话缓存与内存一致。
  void syncScoreDraftCache() => _persistScoreDrafts();

  void notifyUi({bool? busy}) {
    state = state.copyWith(
      busy: busy ?? state.busy,
      revision: state.revision + 1,
    );
  }

  String planFingerprint(QcCheckPlan p) {
    final rec = p.record;
    if (rec == null) return '${p.status}|0';
    final scores = [
      for (final s in rec.scores) '${s.itemId}:${s.result}:${s.score}',
    ].join('|');
    final issues = [
      for (final i in rec.issues)
        '${i.id}:${i.status}:${i.ownerEmpNo}:${i.followupResult}',
    ].join('|');
    return '${p.status}|${p.updateTime}|${rec.id}|$scores|$issues';
  }

  /// [force]：保存后必须按本次直拉结果重灌。
  /// 非 force 时用指纹跳过；执行中打分保留本地草稿，不被 SSE 静默重拉冲掉。
  void hydrate(
    QcCheckPlan p, {
    bool force = false,
    bool keepLocalScores = false,
  }) {
    final rec = p.record;
    if (rec == null) {
      _hydratedRecordId = null;
      _hydratedFp = null;
      return;
    }
    final fp = planFingerprint(p);
    if (!force && _hydratedFp == fp) return;
    if (!force && keepLocalScores && _hydratedRecordId == rec.id) {
      // 仅同步服务端问题；保留未保存打分草稿（问题均由 createCheckIssue 落库，无本地新增）
      issueDrafts
        ..clear()
        ..addAll(rec.issues.map(_issueDraftFromServer));
      _hydratedFp = fp;
      return;
    }
    _hydratedRecordId = rec.id;
    _hydratedFp = fp;
    // force 时：保留本地已交证标记，并并入服务端已交证键；禁止无条件 clear
    if (force) {
      for (final issue in rec.issues) {
        for (final form in issue.evidenceForms ?? const <QcCheckEvidenceForm>[]) {
          if (form.done == true || form.status == 2) {
            localEvidenceDone.add(evidenceDoneKey(issue.id, form.key));
          }
        }
      }
      for (final score in rec.scores) {
        for (final form in score.evidenceForms ?? const <QcCheckEvidenceForm>[]) {
          if (form.done == true || form.status == 2) {
            localEvidenceDone.add(evidenceDoneKey(score.id, form.key));
          }
        }
      }
    }
    summary.text = rec.summary ?? '';
    // 修复「打分草稿丢失」：force 重灌（下拉刷新/保存后刷新）不得用服务端 null
    // 覆盖未保存的本地打分/备注；服务端已保存（非 null）结果优先。
    final prevDrafts = Map<int, CheckScoreDraft>.of(scoreDrafts);
    scoreDrafts
      ..clear()
      ..addEntries(rec.scores.map((s) {
        final prev = prevDrafts[s.itemId];
        return MapEntry(
          s.itemId,
          CheckScoreDraft(
            result: s.result ?? prev?.result,
            remark: (s.remark ?? '').isNotEmpty ? (s.remark ?? '') : (prev?.remark ?? ''),
          ),
        );
      }));
    issueDrafts
      ..clear()
      ..addAll(rec.issues.map(_issueDraftFromServer));
    _persistScoreDrafts();
  }

  CheckIssueDraft _issueDraftFromServer(QcCheckIssue i) => CheckIssueDraft(
        id: i.id,
        itemId: i.itemId,
        itemContent: i.itemContent,
        description: i.description,
        severity: i.severity.isEmpty ? 'MINOR' : i.severity,
        ownerEmpNo: i.ownerEmpNo,
        ownerName: i.ownerName,
        dueDate: i.dueDate,
        cureNo: i.cureNo ?? '',
        evidenceReqs: subsFromForms(i.evidenceForms),
      );

  List<CheckEvidenceReqDraft> subsFromForms(List<QcCheckEvidenceForm>? forms) {
    final out = <CheckEvidenceReqDraft>[];
    for (final form in forms ?? const <QcCheckEvidenceForm>[]) {
      final labels = form.labels ?? const <String>[];
      final parts = <String>{};
      for (final lb in labels) {
        if (lb.contains('说明')) {
          parts.add('note');
        } else if (lb.contains('拍照') || lb.contains('照片')) {
          parts.add('photo');
        } else if (lb.contains('视频')) {
          parts.add('video');
        } else if (lb.contains('附件')) {
          parts.add('file');
        } else {
          parts.add('note');
        }
      }
      if (parts.isEmpty) parts.add('note');
      final name = form.name.trim();
      final partLabels = [
        for (final o in checkEvidencePartOpts)
          if (parts.contains(o.$1)) o.$2,
      ];
      out.add(
        CheckEvidenceReqDraft(
          name: name,
          parts: parts,
          label: name.isEmpty
              ? '证据（${partLabels.join('、')}）'
              : '$name（${partLabels.isEmpty ? '证据' : partLabels.join('、')}）',
        ),
      );
    }
    return out;
  }

  /// 执行中只保存/提交打分；整改问题走 createCheckIssue。
  Map<String, dynamic> buildPayload() {
    return {
      'summary': summary.text.trim().isEmpty ? null : summary.text.trim(),
      'scores': [
        for (final e in scoreDrafts.entries)
          {
            'itemId': e.key,
            'result': e.value.result,
            'remark': e.value.remark.trim().isEmpty
                ? null
                : e.value.remark.trim(),
          },
      ],
      'issues': <Map<String, dynamic>>[],
    };
  }

  bool canClose(QcCheckPlan p) {
    if (p.status != 'IMPROVING') return false;
    final list = p.record?.issues ?? const <QcCheckIssue>[];
    return list.isEmpty ||
        list.every(
          (i) => i.status == qcWorkDone && i.followupResult == 'EFFECTIVE',
        );
  }

  List<Map<String, dynamic>> encodeEvidenceReqs(
    List<CheckEvidenceReqDraft> reqs,
  ) {
    return [
      for (final e in reqs)
        {
          'name': e.name.trim().isEmpty ? '整改证据' : e.name.trim(),
          'requireNote': e.parts.contains('note'),
          'requirePhoto': e.parts.contains('photo'),
          'requireVideo': e.parts.contains('video'),
          'requireFile': e.parts.contains('file'),
        },
    ];
  }

  /// 失败上抛，由 View 弹 Toast，避免把网络故障伪装成「角色配置不匹配」。
  Future<List<QcAssigneeOption>> loadCheckAssignees(
    QcCheckPlan p, {
    String? keepEmpNo,
  }) async {
    final ward = (p.wardCode ?? '').trim();
    if (ward.isEmpty) return const [];
    final repo = ref.read(qcRepositoryProvider);
    final roles = await repo.listCheckAssigneeRoles();
    final users = await repo.listUserLookups(wardCode: ward);
    return buildAssigneeOptions(
      users,
      roles,
      keepEmpNo: keepEmpNo ?? p.assigneeEmpNo,
    );
  }

  /// 关联条目展示用：优先草稿打分，否则服务端结果。
  String scoreResultLabel(QcCheckPlan p, int itemId) {
    final draft = scoreDrafts[itemId]?.result;
    String? server;
    for (final s in p.record?.scores ?? const <QcCheckScore>[]) {
      if (s.itemId == itemId) {
        server = s.result;
        break;
      }
    }
    final raw = (draft ?? server ?? '').trim();
    if (raw.isEmpty) return '未评';
    final label = checkResultLabel(raw);
    return label == '—' ? '未评' : label;
  }

  String itemLabel(QcCheckPlan p, int? itemId, {bool withResult = true}) {
    if (itemId == null) return '';
    String content = '条目 #$itemId';
    for (final s in p.record?.scores ?? const <QcCheckScore>[]) {
      if (s.itemId == itemId) {
        final t = s.itemContent.trim();
        content = t.isEmpty
            ? content
            : (t.length > 36 ? t.substring(0, 36) : t);
        break;
      }
    }
    if (!withResult) return content;
    return '【${scoreResultLabel(p, itemId)}】$content';
  }

  /// 与后端一致：仅待执行 / 执行中可取消；整改中及终态不展示。
  bool canCancelPlan(String status) =>
      status == 'PLANNED' || status == 'IN_PROGRESS';

  String evidenceDoneKey(int actionId, String formKey) =>
      '$actionId:$formKey';

  List<QcCheckEvidenceForm> mergedEvidenceForms(
    int actionId,
    List<QcCheckEvidenceForm>? forms,
  ) {
    return [
      for (final f in forms ?? const <QcCheckEvidenceForm>[])
        localEvidenceDone.contains(evidenceDoneKey(actionId, f.key))
            ? f.copyWith(
                done: true,
                status: 2,
                statusLabel: f.statusLabel ?? '已交',
                data: (f.data ?? '').trim().isNotEmpty ? f.data : '{}',
              )
            : f,
    ];
  }

  /// 交证成功后本地标记 done，禁止整单 force hydrate 冲草稿。
  void markEvidenceDone(int actionId, String formKey) {
    localEvidenceDone.add(evidenceDoneKey(actionId, formKey));
    notifyUi();
  }

  bool isSelfScore(QcCheckScore s) => s.itemRole.toUpperCase() == 'SELF';

  bool scoreEvidenceReady(QcCheckScore s) {
    final forms = mergedEvidenceForms(s.id, s.evidenceForms);
    if (forms.isEmpty) return true;
    return forms.every((f) => f.done == true);
  }

  /// 与后端 computeTotals 一致：合格计满分；不合格 / 未评 / 不适用均不计得分
  /// （NA 与未评也不计入分母，见 liveScoreTotals）。
  num pointsForResult(String? result, num maxScore) {
    return (result ?? '').trim().toUpperCase() == 'PASS' ? maxScore : 0;
  }

  /// 与后端 QcCheckRecordService.computeTotals 口径一致：
  /// 只有已评条目（PASS/FAIL）的满分计入分母；NA（不适用）与未评均不计分也不进分母。
  ({num got, num max}) liveScoreTotals(List<QcCheckScore> scores) {
    num got = 0;
    num max = 0;
    for (final s in scores) {
      final draft = scoreDrafts[s.itemId];
      final result = (draft?.result ?? s.result ?? '').trim().toUpperCase();
      if (result != 'PASS' && result != 'FAIL') continue;
      max += s.maxScore;
      got += pointsForResult(result, s.maxScore);
    }
    return (got: got, max: max);
  }

  String fmtScore(num n) {
    if (n == n.roundToDouble()) return '${n.toInt()}';
    return n.toString();
  }

  String itemScoreHint(String? result, num maxScore) {
    switch ((result ?? '').trim().toUpperCase()) {
      case 'PASS':
        return '本条得分 ${fmtScore(maxScore)} / ${fmtScore(maxScore)}';
      case 'FAIL':
        return '本条得分 0 / ${fmtScore(maxScore)}';
      case 'NA':
        return '本条不适用（不计入分母）';
      default:
        return '本条得分 — / ${fmtScore(maxScore)}（选结果后显示）';
    }
  }

  void setScoreResult(int itemId, String result) {
    scoreDrafts[itemId]?.result = result;
    _persistScoreDrafts();
    notifyUi();
  }

  void setScoreRemark(CheckScoreDraft d, String remark) {
    d.remark = remark;
    _persistScoreDrafts();
    notifyUi();
  }

  void removeLocalIssueAt(int index) {
    issueDrafts.removeAt(index);
    notifyUi();
  }

  /// 提交前校验；返回错误文案，null 表示可通过。
  String? validateSubmit(QcCheckPlan p) {
    final scores = p.record?.scores ?? const <QcCheckScore>[];
    for (final s in scores) {
      final forms = s.evidenceForms ?? const <QcCheckEvidenceForm>[];
      if (forms.isNotEmpty && !scoreEvidenceReady(s)) {
        return isSelfScore(s)
            ? '请先等病区交齐自查证据后再提交（自查由护理端责任人执行）'
            : '请先交齐条目证据（自查项由病区任务交证）';
      }
      if (!s.required) continue;
      final d = scoreDrafts[s.itemId];
      final result = (d?.result ?? s.result)?.trim() ?? '';
      if (result.isEmpty) {
        return '请先完成全部必填条目打分（含自查项）';
      }
    }
    return null;
  }

  String submitConfirmMessage(QcCheckPlan p) {
    final scores = p.record?.scores ?? const <QcCheckScore>[];
    final live = liveScoreTotals(scores);
    final notFull = live.max > 0 && live.got < live.max;
    if (notFull) {
      return '当前得分 ${fmtScore(live.got)} / ${fmtScore(live.max)}。提交后进入整改中，可再添加整改问题；无问题也可直接完成检查。确认？';
    }
    return '提交后不可再改打分，将进入整改中；无问题也可直接完成检查。确认？';
  }

  String closeConfirmMessage(QcCheckPlan p) {
    final noIssues = (p.record?.issues ?? const <QcCheckIssue>[]).isEmpty;
    return noIssues
        ? '当前无整改问题，确认完成本次检查？'
        : '整改问题均已完成并评为有效，确认完成本次检查？';
  }

  Map<String, dynamic> createIssueBody({
    required int? itemId,
    required String description,
    required String severity,
    required String? ownerEmpNo,
    required String? ownerName,
    required DateTime? dueDate,
    required List<CheckEvidenceReqDraft> evidenceReqs,
  }) {
    return {
      'itemId': itemId,
      'description': description,
      'severity': severity,
      'ownerEmpNo': ownerEmpNo,
      'ownerName': ownerName,
      'dueDate': dueDate == null ? null : formatDate(dueDate),
      'evidenceReqs': encodeEvidenceReqs(evidenceReqs),
    };
  }

  /// 业务写成功后：直拉最新 + force hydrate + invalidate；勿仅靠 invalidate。
  /// 写失败抛出（调用方提示失败）；写成功后的刷新失败仅返回 false，
  /// 不得把已落库的写误报为失败。
  Future<bool> runAndRefresh(Future<void> Function() op) async {
    if (state.busy) return false;
    notifyUi(busy: true);
    try {
      await op();
    } finally {
      notifyUi(busy: false);
    }
    // 写已成功：刷新失败只提示刷新，不掩盖写成功
    try {
      final fresh =
          await ref.read(qcRepositoryProvider).getCheckPlan(planId);
      // 写成功后保留本地交证标记与非 null 打分草稿，禁止无条件 force 冲掉。
      hydrate(fresh, force: false, keepLocalScores: true);
      ref.invalidate(checkPlanProvider(planId));
      await ref.read(checkPlanProvider(planId).future);
      return true;
    } catch (_) {
      return false;
    }
  }

  /// 下拉刷新：直拉服务端并以 force 重灌指纹；未保存打分/本地交证标记仍按 [hydrate] 规则保留。
  Future<void> refreshForce() async {
    final fresh = await ref.read(qcRepositoryProvider).getCheckPlan(planId);
    hydrate(fresh, force: true);
    ref.invalidate(checkPlanProvider(planId));
    await ref.read(checkPlanProvider(planId).future);
    notifyUi();
  }

  Future<void> saveDraftApi() =>
      ref.read(qcRepositoryProvider).saveCheckRecord(planId, buildPayload());

  Future<void> submitCheckApi() async {
    await ref.read(qcRepositoryProvider).submitCheckRecord(planId, buildPayload());
    _sessionScoreDrafts.remove(planId);
  }

  Future<void> closeCheckApi() =>
      ref.read(qcRepositoryProvider).closeCheckPlan(planId);

  Future<void> cancelPlanApi() async {
    await ref.read(qcRepositoryProvider).cancelCheckPlan(planId);
    _sessionScoreDrafts.remove(planId);
  }

  Future<void> startPlanApi({required bool notifyAssignee}) =>
      ref.read(qcRepositoryProvider).startCheckPlan(
            planId,
            notifyAssignee: notifyAssignee,
          );

  Future<StartQcCheckResult> startBatchApi({
    required String batchNo,
    required bool notifyAssignee,
  }) =>
      ref.read(qcRepositoryProvider).startCheckBatch(
            batchNo: batchNo,
            notifyAssignee: notifyAssignee,
          );

  Future<void> followupIssueApi({
    required int issueId,
    required String result,
    String? note,
  }) =>
      ref.read(qcRepositoryProvider).followupCheckIssue(
            planId,
            issueId,
            result: result,
            note: note,
          );

  Future<void> createIssueApi(Map<String, dynamic> body) =>
      ref.read(qcRepositoryProvider).createCheckIssue(planId, body);

  Future<void> deleteIssueApi(int issueId) =>
      ref.read(qcRepositoryProvider).deleteCheckIssue(planId, issueId);

  Future<void> assignIssueApi(int issueId, Map<String, dynamic> body) =>
      ref.read(qcRepositoryProvider).assignCheckIssue(planId, issueId, body);
}
