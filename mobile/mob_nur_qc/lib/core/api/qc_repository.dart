import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_client.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';

final qcRepositoryProvider = Provider<QcRepository>((ref) {
  return QcRepository(ref.watch(apiClientProvider));
});

class QcRepository {
  QcRepository(this._api);

  final ApiClient _api;

  static List<T> _listMap<T>(dynamic d, T Function(Map<String, dynamic>) map) {
    return (d as List)
        .whereType<Map>()
        .map((e) => map(e.cast<String, dynamic>()))
        .toList();
  }

  static Map<String, dynamic> _asMap(dynamic d) =>
      d is Map ? d.cast<String, dynamic>() : <String, dynamic>{};

  // —— Adverse ——

  Future<List<AdverseEvent>> listAdverseEvents({
    String? status,
    String? wardCode,
    String? keyword,
    String? eventType,
    String? occurrenceKind,
    String? deptCode,
  }) {
    return _api.get(
      '/qc/adverse-events',
      query: {
        if (status != null && status.isNotEmpty) 'status': status,
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (keyword != null && keyword.isNotEmpty) 'keyword': keyword,
        if (eventType != null && eventType.isNotEmpty) 'eventType': eventType,
        if (occurrenceKind != null && occurrenceKind.isNotEmpty) 'occurrenceKind': occurrenceKind,
        if (deptCode != null && deptCode.isNotEmpty) 'deptCode': deptCode,
      },
      parse: (d) => _listMap(d, AdverseEvent.fromJson),
    );
  }

  Future<AdverseEvent> getAdverseEvent(int id) {
    return _api.get(
      '/qc/adverse-events/$id',
      parse: (d) => AdverseEvent.fromJson(_asMap(d)),
    );
  }

  Future<Map<String, dynamic>> getAdverseSourceSheetPreview(int id) {
    return _api.get(
      '/qc/adverse-events/$id/source-sheet/preview',
      parse: _asMap,
    );
  }

  Future<void> startAnalysisAdverseEvent(int id, {String? comment}) {
    return _api.post(
      '/qc/adverse-events/$id/start-analysis',
      body: {'comment': comment},
    );
  }

  Future<void> returnAdverseEvent(int id, String comment) {
    return _api.post(
      '/qc/adverse-events/$id/return',
      body: {'comment': comment},
    );
  }

  Future<void> saveAdverseRca(int id, Map<String, dynamic> body) {
    return _api.put('/qc/adverse-events/$id/rca', body: body);
  }

  Future<AdverseFishboneConfig> getAdverseFishboneConfig() {
    return _api.get(
      '/qc/adverse-events/fishbone-config',
      parse: (d) => AdverseFishboneConfig.fromJson(_asMap(d)),
    );
  }

  Future<int> addAdverseAction(int id, Map<String, dynamic> body) {
    return _api.post(
      '/qc/adverse-events/$id/actions',
      body: body,
      parse: (d) => (d as num).toInt(),
    );
  }

  Future<void> updateAdverseAction(int id, int actionId, Map<String, dynamic> body) {
    return _api.put('/qc/adverse-events/$id/actions/$actionId', body: body);
  }

  Future<void> deleteAdverseAction(int id, int actionId) {
    return _api.delete('/qc/adverse-events/$id/actions/$actionId');
  }

  Future<void> followupAdverseAction(int id, int actionId, Map<String, dynamic> body) {
    return _api.post(
      '/qc/adverse-events/$id/actions/$actionId/followup',
      body: body,
    );
  }

  Future<void> closeAdverseEvent(int id, {String? comment}) {
    return _api.post(
      '/qc/adverse-events/$id/close',
      body: {'comment': comment},
    );
  }

  Future<void> completeMyAdverseAction(
    int actionId, {
    String? evidenceKey,
    Map<String, dynamic>? evidenceData,
  }) {
    return _api.post(
      '/qc/adverse-actions/$actionId/complete',
      body: {
        'evidenceKey': evidenceKey,
        'evidenceData': evidenceData,
      },
    );
  }

  // —— Check ——

  Future<List<QcChecklist>> listChecklists({bool? enabledOnly}) {
    return _api.get(
      '/qc/checklists',
      query: {
        if (enabledOnly != null) 'enabledOnly': enabledOnly,
      },
      parse: (d) => _listMap(d, QcChecklist.fromJson),
    );
  }

  Future<QcChecklist> getChecklist(int id) {
    return _api.get(
      '/qc/checklists/$id',
      parse: (d) => QcChecklist.fromJson(_asMap(d)),
    );
  }

  Future<int> createChecklist(Map<String, dynamic> body) {
    return _api.post(
      '/qc/checklists',
      body: body,
      parse: (d) => (d as num).toInt(),
    );
  }

  Future<void> updateChecklist(int id, Map<String, dynamic> body) {
    return _api.put('/qc/checklists/$id', body: body);
  }

  Future<void> deleteChecklist(int id) {
    return _api.delete('/qc/checklists/$id');
  }

  Future<List<QcCheckPlan>> listCheckPlans({String? status}) {
    return _api.get(
      '/qc/check-plans',
      query: {
        if (status != null && status.trim().isNotEmpty) 'status': status.trim(),
      },
      parse: (d) => _listMap(d, QcCheckPlan.fromJson),
    );
  }

  Future<QcCheckPlan> getCheckPlan(int id) {
    return _api.get(
      '/qc/check-plans/$id',
      parse: (d) => QcCheckPlan.fromJson(_asMap(d)),
    );
  }

  Future<CreateQcCheckPlanResult> createCheckPlan(Map<String, dynamic> body) {
    return _api.post(
      '/qc/check-plans',
      body: body,
      parse: (d) => CreateQcCheckPlanResult.fromJson(_asMap(d)),
    );
  }

  Future<void> updateCheckPlan(int id, Map<String, dynamic> body) {
    return _api.put('/qc/check-plans/$id', body: body);
  }

  Future<StartQcCheckResult> startCheckPlan(int id, {bool notifyAssignee = false}) {
    return _api.post(
      '/qc/check-plans/$id/start',
      body: {'notifyAssignee': notifyAssignee},
      parse: (d) => StartQcCheckResult.fromJson(_asMap(d)),
    );
  }

  Future<StartQcCheckResult> startCheckBatch({
    required String batchNo,
    bool notifyAssignee = false,
  }) {
    return _api.post(
      '/qc/check-plans/batches/start',
      body: {
        'batchNo': batchNo,
        'notifyAssignee': notifyAssignee,
      },
      parse: (d) => StartQcCheckResult.fromJson(_asMap(d)),
    );
  }

  Future<void> cancelCheckPlan(int id) {
    return _api.post('/qc/check-plans/$id/cancel', body: <String, dynamic>{});
  }

  Future<List<QcCheckAssigneeTpl>> listCheckAssigneeTpls() {
    return _api.get(
      '/qc/check-assignee-tpls',
      parse: (d) => _listMap(d, QcCheckAssigneeTpl.fromJson),
    );
  }

  Future<QcCheckAssigneeTpl> getCheckAssigneeTpl(int id) {
    return _api.get(
      '/qc/check-assignee-tpls/$id',
      parse: (d) => QcCheckAssigneeTpl.fromJson(_asMap(d)),
    );
  }

  Future<int> createCheckAssigneeTpl(Map<String, dynamic> body) {
    return _api.post(
      '/qc/check-assignee-tpls',
      body: body,
      parse: (d) => (d as num).toInt(),
    );
  }

  Future<void> updateCheckAssigneeTpl(int id, Map<String, dynamic> body) {
    return _api.put('/qc/check-assignee-tpls/$id', body: body);
  }

  Future<void> deleteCheckAssigneeTpl(int id) {
    return _api.delete('/qc/check-assignee-tpls/$id');
  }

  /// Bulk save scores + issues (nurqctl `saveCheckRecord`).
  Future<void> saveCheckRecord(int planId, Map<String, dynamic> body) {
    return _api.put('/qc/check-plans/$planId/record', body: body);
  }

  /// Submit scores → always IMPROVING (nurqctl `submitCheckRecord`).
  Future<void> submitCheckRecord(int planId, Map<String, dynamic> body) {
    return _api.post('/qc/check-plans/$planId/submit', body: body);
  }

  Future<void> closeCheckPlan(int planId) {
    return _api.post('/qc/check-plans/$planId/close', body: <String, dynamic>{});
  }

  /// 整改中新增问题（nurqctl `createCheckIssue`）。
  Future<void> createCheckIssue(int planId, Map<String, dynamic> body) async {
    await _api.post<dynamic>('/qc/check-plans/$planId/issues', body: body);
  }

  /// 整改中删除待整改问题。
  Future<void> deleteCheckIssue(int planId, int issueId) {
    return _api.delete('/qc/check-plans/$planId/issues/$issueId');
  }

  Future<void> saveCheckScoreEvidence(
    int planId,
    int scoreId,
    Map<String, dynamic> body,
  ) {
    return _api.post(
      '/qc/check-plans/$planId/scores/$scoreId/evidence',
      body: body,
    );
  }

  Future<void> assignCheckIssue(int planId, int issueId, Map<String, dynamic> body) {
    return _api.put('/qc/check-plans/$planId/issues/$issueId/assign', body: body);
  }

  Future<void> completeCheckIssue(int planId, int issueId, {String? doneNote}) {
    return _api.post(
      '/qc/check-plans/$planId/issues/$issueId/complete',
      body: {'doneNote': doneNote},
    );
  }

  Future<void> followupCheckIssue(
    int planId,
    int issueId, {
    required String result,
    String? note,
  }) {
    return _api.post(
      '/qc/check-plans/$planId/issues/$issueId/followup',
      body: {'result': result, 'note': note},
    );
  }

  // —— Risk ——

  Future<List<QcRiskCase>> listRiskCases({String? status, String? riskCode}) {
    return _api.get(
      '/qc/risk-cases',
      query: {
        if (status != null && status.isNotEmpty) 'status': status,
        if (riskCode != null && riskCode.isNotEmpty) 'riskCode': riskCode,
      },
      parse: (d) => _listMap(d, QcRiskCase.fromJson),
    );
  }

  Future<QcRiskCase> getRiskCase(int id) {
    return _api.get(
      '/qc/risk-cases/$id',
      parse: (d) => QcRiskCase.fromJson(_asMap(d)),
    );
  }

  Future<void> clearRiskCase(int id, Map<String, dynamic> body) {
    return _api.post('/qc/risk-cases/$id/clear', body: body);
  }

  Future<void> cancelRiskCase(int id) {
    return _api.post('/qc/risk-cases/$id/cancel');
  }

  Future<List<QcRiskTplItem>> listRiskTplItems(int caseId) {
    return _api.get(
      '/qc/risk-cases/$caseId/tpl-items',
      parse: (d) => _listMap(d, QcRiskTplItem.fromJson),
    );
  }

  Future<AppendQcRiskTplMeasureResult> appendRiskTplMeasure(
    int caseId,
    Map<String, dynamic> body,
  ) {
    return _api.post(
      '/qc/risk-cases/$caseId/measures/from-tpl',
      body: body,
      parse: (d) => AppendQcRiskTplMeasureResult.fromJson(_asMap(d)),
    );
  }

  Future<int> addRiskMeasure(int caseId, Map<String, dynamic> body) {
    return _api.post(
      '/qc/risk-cases/$caseId/measures',
      body: body,
      parse: (d) => (d as num).toInt(),
    );
  }

  Future<void> deleteRiskMeasure(int caseId, int measureId) {
    return _api.delete('/qc/risk-cases/$caseId/measures/$measureId');
  }

  Future<void> cancelRiskClinicalMeasure(int caseId, String itemId) {
    return _api.post(
      '/qc/risk-cases/$caseId/clinical-measures/${Uri.encodeComponent(itemId)}/cancel',
    );
  }

  // —— KPI ——

  Future<List<QcKpiIndicator>> listKpiIndicators({bool includeDisabled = false}) {
    return _api.get(
      '/qc/kpi/indicators',
      query: {
        if (includeDisabled) 'includeDisabled': true,
      },
      parse: (d) => _listMap(d, QcKpiIndicator.fromJson),
    );
  }

  Future<List<QcKpiPeriod>> listKpiPeriods({String? periodType, String? periodKey}) {
    return _api.get(
      '/qc/kpi/periods',
      query: {
        if (periodType != null && periodType.trim().isNotEmpty) 'periodType': periodType.trim(),
        if (periodKey != null && periodKey.trim().isNotEmpty) 'periodKey': periodKey.trim(),
      },
      parse: (d) => _listMap(d, QcKpiPeriod.fromJson),
    );
  }

  Future<int> ensureKpiPeriod(Map<String, dynamic> body) {
    return _api.post(
      '/qc/kpi/periods',
      body: body,
      parse: (d) => (d as num).toInt(),
    );
  }

  Future<QcKpiPeriod> getKpiPeriod(int id) {
    return _api.get(
      '/qc/kpi/periods/$id',
      parse: (d) => QcKpiPeriod.fromJson(_asMap(d)),
    );
  }

  Future<void> recalcKpiPeriod(int id) {
    return _api.post('/qc/kpi/periods/$id/recalc');
  }

  Future<void> adjustKpiValue(
    int periodId,
    String indicatorCode,
    Map<String, dynamic> body,
  ) {
    return _api.put(
      '/qc/kpi/periods/$periodId/values/${Uri.encodeComponent(indicatorCode)}',
      body: body,
    );
  }

  Future<void> confirmKpiPeriod(int id) {
    return _api.post('/qc/kpi/periods/$id/confirm');
  }

  Future<void> reopenKpiPeriod(int id) {
    return _api.post('/qc/kpi/periods/$id/reopen');
  }

  Future<List<QcKpiTarget>> listKpiTargets() {
    return _api.get(
      '/qc/kpi/targets',
      parse: (d) => _listMap(d, QcKpiTarget.fromJson),
    );
  }

  Future<void> upsertKpiTarget(Map<String, dynamic> body) {
    return _api.put('/qc/kpi/targets', body: body);
  }

  // —— Lookups ——

  Future<List<QcDeptLookup>> listDeptLookups() {
    return _api.get(
      '/lookups/depts',
      parse: (d) => _listMap(d, QcDeptLookup.fromJson),
    );
  }

  Future<List<QcUserLookup>> listUserLookups({String? wardCode}) {
    return _api.get(
      '/lookups/users',
      query: {
        if (wardCode != null && wardCode.trim().isNotEmpty) 'wardCode': wardCode.trim(),
      },
      parse: (d) => _listMap(d, QcUserLookup.fromJson),
    );
  }

  /// 质控检查执行人可见角色编码（`QC.CHECK_ASSIGNEE_ROLES`）；空=不限制。
  Future<List<String>> listCheckAssigneeRoles() {
    return _api.get(
      '/lookups/qc-check-assignee-roles',
      parse: (d) {
        if (d is! List) return const <String>[];
        return d.map((e) => '$e'.trim()).where((e) => e.isNotEmpty).toList();
      },
    );
  }

  /// 高危加码措施责任人角色编码（`QC.RISK_ASSIGNEE_ROLES`）；空=不限制。
  Future<List<String>> listRiskAssigneeRoles() {
    return _api.get(
      '/lookups/qc-risk-assignee-roles',
      parse: (d) {
        if (d is! List) return const <String>[];
        return d.map((e) => '$e'.trim()).where((e) => e.isNotEmpty).toList();
      },
    );
  }

  Future<List<QcMetadataLookup>> listMetadataLookups(String category) {
    return _api.get(
      '/lookups/metadata',
      query: {'category': category},
      parse: (d) => _listMap(d, QcMetadataLookup.fromJson),
    );
  }

  Future<List<QcSheetLookup>> listSheetLookups({String? scope}) {
    return _api.get(
      '/lookups/sheets',
      query: {
        if (scope != null && scope.trim().isNotEmpty) 'scope': scope.trim(),
      },
      parse: (d) => _listMap(d, QcSheetLookup.fromJson),
    );
  }

  // —— Upload ——

  /// Multipart photo upload for QC evidence (`/api/upload-resources`).
  Future<String> uploadQcPhoto(
    String filePath, {
    String category = 'QC_ADVERSE_PHOTO',
    String? wardCode,
  }) async {
    final name = filePath.split(RegExp(r'[\\/]')).last;
    final form = FormData.fromMap({
      'file': await MultipartFile.fromFile(filePath, filename: name),
    });
    final q = <String, dynamic>{'category': category};
    if (wardCode != null && wardCode.isNotEmpty) q['wardCode'] = wardCode;
    final vo = await _api.upload<Map<String, dynamic>>(
      '/upload-resources',
      formData: form,
      query: q,
      parse: (d) => (d as Map).cast<String, dynamic>(),
    );
    return '${vo['url'] ?? ''}';
  }
}
