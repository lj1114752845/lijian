import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/utils/assignee_options.dart';
import 'package:mob_nur_qc/core/utils/parse_evidence_json.dart';

/// 不良事件详情异步数据（SSE bump 时刷新）。
final adverseDetailProvider =
    FutureProvider.autoDispose.family<AdverseEvent, int>((ref, id) {
  ref.watch(qcAdverseRealtimeBumpProvider);
  return ref.watch(qcRepositoryProvider).getAdverseEvent(id);
});

final adverseDetailVmProvider = NotifierProvider.autoDispose
    .family<AdverseDetailVm, AdverseDetailUi, int>(AdverseDetailVm.new);

/// 仅用于触发 View 重建（草稿变更 / busy）。
class AdverseDetailUi {
  const AdverseDetailUi({this.busy = false, this.revision = 0});

  final bool busy;
  final int revision;

  AdverseDetailUi copyWith({bool? busy, int? revision}) => AdverseDetailUi(
        busy: busy ?? this.busy,
        revision: revision ?? this.revision,
      );
}

/// 子措施行（与 PC `actionSubLines` 一致；仅证据）。
class AdverseSubLine {
  const AdverseSubLine({
    required this.key,
    required this.label,
    required this.kind,
    this.formKey,
    this.status,
    required this.canView,
  });

  final String key;
  final String label;
  final String kind; // evidence
  final String? formKey;
  final int? status;
  final bool canView;
}

const adverseRespOptions = <(String, String)>[
  ('WARD', '病区'),
  ('PROCESS', '流程'),
  ('PERSON', '个人'),
  ('MIXED', '综合'),
];

Map<String, dynamic>? decodeAdverseConfig(String? raw) =>
    parseEvidenceJson(raw);

/// 不良事件详情：RCA 草稿、交证本地拼装、仓储调用、SSE keepLocal。
class AdverseDetailVm
    extends AutoDisposeFamilyNotifier<AdverseDetailUi, int> {
  late final TextEditingController review;
  late final TextEditingController direct;
  late final TextEditingController root;

  /// 分类 → 已添加因素（与 PC 鱼骨一致：逐条添加）
  final fishbone = <String, List<String>>{};
  final fishboneDrafts = <String, TextEditingController>{};
  String responsibility = 'WARD';
  var rcaHydrated = false;

  int get eventId => arg;

  bool get busy => state.busy;

  QcRepository get _repo => ref.read(qcRepositoryProvider);

  @override
  AdverseDetailUi build(int arg) {
    review = TextEditingController();
    direct = TextEditingController();
    root = TextEditingController();
    ref.onDispose(() {
      review.dispose();
      direct.dispose();
      root.dispose();
      for (final c in fishboneDrafts.values) {
        c.dispose();
      }
    });
    return const AdverseDetailUi();
  }

  void notifyUi({bool? busy}) {
    state = state.copyWith(
      busy: busy ?? state.busy,
      revision: state.revision + 1,
    );
  }

  String respLabel(String code) {
    for (final o in adverseRespOptions) {
      if (o.$1 == code) return o.$2;
    }
    return code;
  }

  /// 质控端证据只读查看，无本地交证标记。
  List<AdverseEvidenceForm> mergedEvidenceForms(
    int actionId,
    List<AdverseEvidenceForm>? forms,
  ) =>
      forms ?? const <AdverseEvidenceForm>[];

  /// [force]：保存 RCA / 显式下拉刷新后按服务端重灌。
  /// 非 force 时若已 hydrate 则保留本地草稿（SSE 静默重拉 keepLocal）。
  /// 文本字段与鱼骨 cfg 解耦：cfg 未到也按 `rca.fishbone` 的 key 灌入，避免 force 后空 map 覆盖。
  void hydrateRca(
    AdverseEvent e,
    AdverseFishboneConfig? cfg, {
    bool force = false,
  }) {
    final rca = e.rca;
    if (force || !rcaHydrated) {
      review.text = rca?.reviewSummary ?? '';
      direct.text = rca?.directCause ?? '';
      root.text = rca?.rootCause ?? '';
      final resp = (rca?.responsibility ?? '').trim();
      responsibility = resp.isEmpty ? 'WARD' : resp;
      if (force) {
        fishbone.clear();
      }
      rcaHydrated = true;
    }
    final bone = rca?.fishbone ?? const <String, dynamic>{};
    final codes = <String>{
      if (cfg != null) ...cfg.categories.map((c) => c.code),
      ...bone.keys.map((k) => k.toString()),
    };
    for (final code in codes) {
      if (code.isEmpty) continue;
      fishboneDrafts.putIfAbsent(code, TextEditingController.new);
      if (!force && fishbone.containsKey(code)) continue;
      final raw = bone[code];
      if (raw is List) {
        fishbone[code] = raw
            .map((e) => '$e'.trim())
            .where((s) => s.isNotEmpty)
            .toList();
      } else if (raw != null && '$raw'.trim().isNotEmpty) {
        fishbone[code] = ['$raw'.trim()];
      } else if (cfg != null) {
        // cfg 类别无服务端因素时占位空列表，便于 UI 展示输入框
        fishbone.putIfAbsent(code, () => <String>[]);
      }
    }
  }

  Map<String, dynamic> rcaBody({required bool finalize}) {
    final bone = <String, List<String>>{};
    for (final e in fishbone.entries) {
      final lines =
          e.value.map((s) => s.trim()).where((s) => s.isNotEmpty).toList();
      if (lines.isNotEmpty) bone[e.key] = lines;
    }
    return {
      'reviewSummary': review.text.trim(),
      'directCause': direct.text.trim(),
      'rootCause': root.text.trim(),
      'responsibility': responsibility,
      'fishbone': bone,
      'finalize': finalize,
    };
  }

  /// 定稿前校验；返回错误文案，null 表示可通过。
  String? validateFinalizeRca() {
    if (direct.text.trim().isEmpty || root.text.trim().isEmpty) {
      return '定稿须填写直接原因与根本原因';
    }
    return null;
  }

  void addFishboneFactor(String code) {
    final draft = fishboneDrafts[code];
    final text = (draft?.text ?? '').trim();
    if (text.isEmpty) return;
    final list = fishbone.putIfAbsent(code, () => <String>[]);
    if (list.contains(text)) {
      draft?.clear();
      return;
    }
    list.add(text);
    if (list.length > 20) list.removeRange(0, list.length - 20);
    draft?.clear();
    notifyUi();
  }

  void removeFishboneFactor(String code, int index) {
    fishbone[code]?.removeAt(index);
    notifyUi();
  }

  void addFishbonePreset(String code, String pre) {
    fishbone.putIfAbsent(code, () => <String>[]).add(pre);
    notifyUi();
  }

  void setResponsibility(String code) {
    responsibility = code;
    notifyUi();
  }

  void applyFishboneToRoot(AdverseFishboneConfig cfg) {
    // 对齐 PC fishboneToRootCauseText：类别：因素；类别：因素
    final lines = <String>[];
    for (final cat in cfg.categories) {
      for (final f in fishbone[cat.code] ?? const <String>[]) {
        final x = f.trim();
        if (x.isNotEmpty) lines.add('${cat.name}：$x');
      }
    }
    root.text = lines.join('；');
    notifyUi();
  }

  List<String> presetFactors(AdverseFishboneConfig cfg, String code) {
    final raw = cfg.presets[code];
    if (raw is! List) return const [];
    return raw.map((e) => '$e'.trim()).where((s) => s.isNotEmpty).toList();
  }

  Future<AdverseFishboneConfig>? _fishboneFuture;

  /// 鱼骨配置缓存：避免 FutureBuilder 每次 rebuild 重发请求。
  Future<AdverseFishboneConfig> getFishboneConfig({bool force = false}) {
    if (force) _fishboneFuture = null;
    return _fishboneFuture ??= _repo.getAdverseFishboneConfig();
  }

  /// 预览接口 SheetAssessmentVo → 引擎 RecordData（与 nurqctl 一致）
  Map<String, dynamic>? assessmentToEngineRecord(dynamic raw) {
    if (raw is! Map) return null;
    final m = Map<String, dynamic>.from(raw);
    if (m['record'] is Map && m.containsKey('details')) {
      return m;
    }
    return {
      'record': {
        'id': m['id'],
        'sheetCode': m['sheetCode'],
        'patientId': m['patientId'],
        'visitId': m['visitId'],
        'recordTime': m['recordTime'],
        'submitTime': m['submitTime'],
        'score': m['score'],
        'status': m['status'],
      },
      'details': m['details'] is Map
          ? Map<String, dynamic>.from(m['details'] as Map)
          : <String, dynamic>{},
    };
  }

  Future<Map<String, dynamic>> getSourceSheetPreview() =>
      _repo.getAdverseSourceSheetPreview(eventId);

  Future<void> saveRcaApi({required bool finalize}) =>
      _repo.saveAdverseRca(eventId, rcaBody(finalize: finalize));

  Future<void> startAnalysisApi() =>
      _repo.startAnalysisAdverseEvent(eventId);

  Future<void> returnEventApi(String comment) =>
      _repo.returnAdverseEvent(eventId, comment);

  Future<void> closeEventApi() => _repo.closeAdverseEvent(eventId);

  Future<void> addActionApi(Map<String, dynamic> body) =>
      _repo.addAdverseAction(eventId, body);

  Future<void> deleteActionApi(int actionId) =>
      _repo.deleteAdverseAction(eventId, actionId);

  Future<void> followupActionApi(int actionId, Map<String, dynamic> body) =>
      _repo.followupAdverseAction(eventId, actionId, body);

  /// 添加措施弹窗所需 lookups（责任人 / 预设）。失败上抛，由 View 提示。
  Future<
      ({
        List<QcUserLookup> rawUsers,
        List<String> actionPresets,
        List<String> assigneeRoles,
      })> loadAddActionLookups({String? wardCode}) async {
    final rawUsers = await _repo.listUserLookups(wardCode: wardCode);
    final cfg = await _repo.getAdverseFishboneConfig();
    return (
      rawUsers: rawUsers,
      actionPresets: cfg.actionPresets ?? const [],
      assigneeRoles: cfg.assigneeRoles ?? const [],
    );
  }

  List<QcAssigneeOption> buildAddActionAssignees(
    List<QcUserLookup> rawUsers,
    List<String> assigneeRoles,
  ) {
    return buildAssigneeOptions(
      rawUsers,
      assigneeRoles,
      labelStyle: QcAssigneeLabelStyle.nameRoleEmp,
    );
  }

  /// 与 PC `onAddAction` 对齐：始终带 evidenceReqs / dueDate。
  /// Jackson3 对 Kotlin 构造缺省值不稳，缺字段易变成「请求参数不正确」。
  Map<String, dynamic> buildAddActionBody({
    required String content,
    required String ownerEmpNo,
    required String ownerName,
    String? dueDate,
    required List<Map<String, dynamic>> pendingSubs,
  }) {
    final evidenceReqs = [
      for (final s in pendingSubs.where((e) => e['kind'] == 'evidence'))
        {
          'name': '${s['name'] ?? ''}'.trim(),
          'requireNote': (s['parts'] as List?)?.contains('note') == true,
          'requirePhoto': (s['parts'] as List?)?.contains('photo') == true,
          'requireVideo': (s['parts'] as List?)?.contains('video') == true,
          'requireFile': (s['parts'] as List?)?.contains('file') == true,
        },
    ];
    return {
      'content': content,
      'ownerEmpNo': ownerEmpNo,
      'ownerName': ownerName,
      'dueDate': dueDate,
      'evidenceReqs': evidenceReqs,
    };
  }

  List<String> evidencePartLabels(AdverseEvidenceForm f) {
    final fromApi = (f.labels ?? const <String>[])
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .toList();
    if (fromApi.isNotEmpty) return fromApi;
    final cfg = decodeAdverseConfig(f.config);
    final items = cfg?['items'];
    if (items is! List) return const [];
    return [
      for (final it in items)
        if (it is Map) '${it['caption'] ?? ''}'.trim(),
    ].where((s) => s.isNotEmpty).toList();
  }

  /// 与 PC `actionSubLines` 一致：质控端只展示/查看，不填写证据。
  List<AdverseSubLine> actionSubLines(AdverseAction a) {
    final lines = <AdverseSubLine>[];
    final forms = mergedEvidenceForms(a.id, a.evidenceForms);
    for (final f in forms) {
      final parts = evidencePartLabels(f);
      final name = f.name.trim();
      final fallback =
          parts.isNotEmpty ? '证据（${parts.join('、')}）' : '证据${f.key}';
      final status = f.status ?? 0;
      final label = name.isEmpty
          ? fallback
          : (parts.isNotEmpty ? '$name（${parts.join('、')}）' : name);
      lines.add(
        AdverseSubLine(
          key: 'evidence:${f.key}',
          label: label,
          kind: 'evidence',
          formKey: f.key,
          status: status,
          canView:
              (f.data ?? '').trim().isNotEmpty || status == 1 || status == 2,
        ),
      );
    }
    return lines;
  }

  /// 业务写成功后：invalidate 并可选重灌 RCA（交证勿走此路径）。
  ///
  /// 重灌必须在拿到**新**事件后再 `force`：禁止先把 [rcaHydrated] 置 false，
  /// 否则 build 可能用旧 AsyncData（首次保存前 rca 为空）把输入框灌空，
  /// 新数据到达时又因已 hydrated 跳过覆盖（仅第一次保存草稿会清空）。
  Future<void> refresh({bool resetRcaDraft = true}) async {
    if (resetRcaDraft) {
      _fishboneFuture = null;
    }
    ref.invalidate(adverseDetailProvider(eventId));
    final e = await ref.read(adverseDetailProvider(eventId).future);
    if (resetRcaDraft) {
      hydrateRca(e, null, force: true);
    }
    notifyUi();
  }
}
