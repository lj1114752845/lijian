import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/models/app_notice.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/models/qc_todo_models.dart';

final nursingRepositoryProvider = Provider<NursingRepository>((ref) {
  return NursingRepository(ref.watch(apiClientProvider));
});

class NursingRepository {
  NursingRepository(this._api);

  final ApiClient _api;

  Future<List<WardTab>> listWards() {
    return _api.get(
      '/beds/wards',
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => WardTab.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<List<BedPatient>> listPatients({String? wardCode, String? cureNo}) {
    return _api.get(
      '/beds',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => BedPatient.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<List<NurseTask>> listTasks({
    String? cureNo,
    String? wardCode,
    int? status,
    String? sourceType,
    bool myPatients = false,
  }) {
    return _api.get(
      '/nurse-tasks',
      query: {
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (status != null) 'status': status,
        if (sourceType != null && sourceType.isNotEmpty)
          'sourceType': sourceType,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => NurseTask.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  /// 危急值强制弹窗：当前护士在本病区应签收的开放危急值（责护=本人；无责护兜底全员）。
  Future<List<CriticalValue>> listCriticalAlerts(String wardCode) {
    return _api.get(
      '/critical-values/alerts',
      query: {'wardCode': wardCode},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => CriticalValue.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  /// 危急值签收：仅开放态；已被他端签收或 HIS 作废返回 409。
  Future<void> signCriticalValue(String id) {
    return _api.post('/critical-values/${Uri.encodeComponent(id)}/sign');
  }

  /// 重要通知待确认队列（强制弹窗数据源）。
  Future<List<AppNotice>> listPendingNotices(String wardCode) {
    return _api.get(
      '/notices/pending-ack',
      query: {'wardCode': wardCode},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => AppNotice.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  /// 重要通知确认：幂等，重复调用返回首次时间。
  Future<void> ackNotice(int id, String wardCode) {
    return _api.post(
      '/notices/$id/ack?wardCode=${Uri.encodeComponent(wardCode)}',
      body: const <String, dynamic>{},
    );
  }

  Future<void> completeTask(
    String id, {
    List<Map<String, String>>? proofs,
    bool? pharmBarcodeAck,
  }) {
    final body = <String, dynamic>{
      if (proofs != null && proofs.isNotEmpty) 'proofs': proofs,
      if (pharmBarcodeAck != null) 'pharmBarcodeAck': pharmBarcodeAck,
    };
    return _api.post(
      '/nurse-tasks/${Uri.encodeComponent(id)}/complete',
      body: body.isEmpty ? null : body,
    );
  }

  Future<List<Map<String, dynamic>>> listMedWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) {
    return _api.get(
      '/med/works',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null && status.isNotEmpty) 'status': status,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  /// [status] 为核对结论码（[WorkStatus.pending] 待核对 / done 已核对 / skipped 未通过 / cancelled 已取消）。
  Future<List<Map<String, dynamic>>> listBloodChecks({
    String? wardCode,
    String? cureNo,
    int? status,
    String? checkType,
  }) {
    return _api.get(
      '/blood/checks',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null) 'status': status,
        if (checkType != null && checkType.isNotEmpty) 'checkType': checkType,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  Future<void> completeBloodCheck(
    String id, {
    List<Map<String, String>>? proofs,
  }) {
    final body = (proofs == null || proofs.isEmpty) ? null : {'proofs': proofs};
    return _api.post(
      '/blood/checks/${Uri.encodeComponent(id)}/complete',
      body: body,
    );
  }

  Future<List<Map<String, dynamic>>> listLabWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) {
    return _api.get(
      '/lab/works',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null && status.isNotEmpty) 'status': status,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  /// 护理治疗两类（CARE_OP / CARE_OP_SCAN）作业列表。
  Future<List<Map<String, dynamic>>> listCareOpWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) {
    return _api.get(
      '/care-op/works',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null && status.isNotEmpty) 'status': status,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  Future<List<Map<String, dynamic>>> listInfusionWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) {
    return _api.get(
      '/infusion/works',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null && status.isNotEmpty) 'status': status,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  Future<List<Map<String, dynamic>>> listSkinWorks({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) {
    return _api.get(
      '/skin/works',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null && status.isNotEmpty) 'status': status,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  Future<List<Map<String, dynamic>>> listTransfusions({
    String? wardCode,
    String? cureNo,
    String? status,
    bool myPatients = false,
  }) {
    return _api.get(
      '/blood/transfusions',
      query: {
        if (wardCode != null && wardCode.isNotEmpty) 'wardCode': wardCode,
        if (cureNo != null && cureNo.isNotEmpty) 'cureNo': cureNo,
        if (status != null && status.isNotEmpty) 'status': status,
        if (myPatients) 'myPatients': true,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList(),
    );
  }

  Future<Map<String, dynamic>> getTransfusionDetail(String id) {
    return _api.get(
      '/blood/transfusions/${Uri.encodeComponent(id)}',
      parse: (d) => (d as Map).cast<String, dynamic>(),
    );
  }

  /// 血袋执行：按 BLOOD 类别下的动态 action 完成。
  Future<void> execBloodBag(
    String bagId,
    String action, {
    List<Map<String, String>>? proofs,
    String? remark,
    Map<String, dynamic>? payload,
  }) {
    final body = <String, dynamic>{
      if (proofs != null && proofs.isNotEmpty) 'proofs': proofs,
      if (remark != null && remark.trim().isNotEmpty) 'remark': remark.trim(),
      if (payload != null && payload.isNotEmpty) 'payload': payload,
    };
    return _api.post(
      '/blood/bags/${Uri.encodeComponent(bagId)}/steps/${Uri.encodeComponent(action.toUpperCase())}',
      body: body.isEmpty ? null : body,
    );
  }

  Future<List<({String empNo, String name})>> listBloodVerifierCandidates({
    required String wardCode,
  }) {
    return _api.get(
      '/blood/transfusions/verifier-candidates',
      query: {'wardCode': wardCode},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) {
            final m = e.cast<String, dynamic>();
            return (
              empNo: (m['empNo'] ?? '').toString().trim(),
              name: (m['name'] ?? '').toString().trim(),
            );
          })
          .where((e) => e.empNo.isNotEmpty)
          .toList(),
    );
  }

  /// 床旁统一动作执行：用药/输液/皮试/标本采集共用。
  /// 按流程配置的 action 调用；hisWriteback 步骤需先取得 HIS 明确 ACK。
  Future<Map<String, dynamic>> execBedsideStep(
    String workId,
    String action, {
    List<Map<String, String>>? proofs,
    String? remark,
    Map<String, dynamic>? payload,
    String? dripRate,
    String? pumpRate,
    String? sheetRecordId,
    Map<String, dynamic>? details,
  }) {
    final body = <String, dynamic>{
      if (proofs != null && proofs.isNotEmpty) 'proofs': proofs,
      if (remark != null && remark.trim().isNotEmpty) 'remark': remark.trim(),
      if (payload != null && payload.isNotEmpty) 'payload': payload,
      if (dripRate != null && dripRate.trim().isNotEmpty)
        'dripRate': dripRate.trim(),
      if (pumpRate != null && pumpRate.trim().isNotEmpty)
        'pumpRate': pumpRate.trim(),
      if (sheetRecordId != null && sheetRecordId.trim().isNotEmpty)
        'sheetRecordId': sheetRecordId.trim(),
      if (details != null && details.isNotEmpty) 'details': details,
    };
    final encodedAction = Uri.encodeComponent(action.trim().toUpperCase());
    return _api.post(
      '/bedside/works/${Uri.encodeComponent(workId)}/steps/$encodedAction',
      body: body.isEmpty ? null : body,
      parse: (d) => d is Map ? d.cast<String, dynamic>() : <String, dynamic>{},
    );
  }

  /// 床旁双人核对复核人候选：本病区在职、排除本人。
  Future<List<({String empNo, String name})>> listBedsideVerifierCandidates({
    required String wardCode,
  }) {
    return _api.get(
      '/bedside/works/verifier-candidates',
      query: {'wardCode': wardCode},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) {
            final m = e.cast<String, dynamic>();
            return (
              empNo: (m['empNo'] ?? '').toString().trim(),
              name: (m['name'] ?? '').toString().trim(),
            );
          })
          .where((e) => e.empNo.isNotEmpty)
          .toList(),
    );
  }

  Future<Map<String, dynamic>> matchBedsideWork({
    required String cureNo,
    required String barcode,
    String? kinds,
  }) {
    return _api.get(
      '/bedside/works/match',
      query: {
        'cureNo': cureNo,
        'barcode': barcode,
        if (kinds != null && kinds.trim().isNotEmpty) 'kinds': kinds.trim(),
      },
      parse: (d) => (d as Map).cast<String, dynamic>(),
    );
  }

  /** match 后按 id 拉齐 beforeComplete / payload，不依赖列表筛选结果。 */
  Future<Map<String, dynamic>> getBedsideWork(String id) {
    return _api.get(
      '/bedside/works/${Uri.encodeComponent(id)}',
      parse: (d) => (d as Map).cast<String, dynamic>(),
    );
  }

  Future<List<QcCheckIssueTodo>> listMyCheckIssues({String? status}) {
    return _api.get(
      '/qc/check-issues/mine',
      query: {
        if (status != null && status.trim().isNotEmpty) 'status': status.trim(),
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => QcCheckIssueTodo.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<List<QcCheckItemTodo>> listMyCheckScores() {
    return _api.get(
      '/qc/check-scores/mine',
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => QcCheckItemTodo.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<List<QcAdverseActionTodo>> listMyAdverseActions() {
    return _api.get(
      '/qc/adverse-actions/mine',
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => QcAdverseActionTodo.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<void> completeMyAdverseAction(
    int actionId, {
    String? evidenceKey,
    Map<String, dynamic>? evidenceData,
    String? sheetCode,
    String? recordId,
  }) {
    return _api.post(
      '/qc/adverse-actions/$actionId/complete',
      body: {
        'evidenceKey': evidenceKey,
        'evidenceData': evidenceData,
        'sheetCode': sheetCode,
        'recordId': recordId,
      },
    );
  }

  Future<void> completeMyCheckIssue(
    int issueId, {
    String? doneNote,
    String? evidenceKey,
    Map<String, dynamic>? evidenceData,
  }) {
    return _api.post(
      '/qc/check-issues/$issueId/complete',
      body: {
        'doneNote': doneNote,
        if (evidenceKey != null) 'evidenceKey': evidenceKey,
        if (evidenceData != null) 'evidenceData': evidenceData,
      },
    );
  }

  Future<Map<String, dynamic>?> completeMyRiskMeasure(
    int measureId, {
    String? doneNote,
    String? evidenceKey,
    Map<String, dynamic>? evidenceData,
  }) {
    return _api.post(
      '/qc/risk-measures/$measureId/complete',
      body: {
        if (doneNote != null) 'doneNote': doneNote,
        if (evidenceKey != null) 'evidenceKey': evidenceKey,
        if (evidenceData != null) 'evidenceData': evidenceData,
      },
      parse: (d) => d is Map ? d.cast<String, dynamic>() : null,
    );
  }

  Future<List<MetadataLookup>> listSheetCategories() {
    return listMetadata('SHEET_CATEGORY');
  }

  Future<List<MetadataLookup>> listMetadata(String category) {
    return _api.get(
      '/lookups/metadata',
      query: {'category': category},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => MetadataLookup.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  /// [scope]：ASSESS / RECORD / ADVERSE；空=全部启用模板。
  Future<List<SheetLookup>> listSheets({String? scope}) {
    return _api.get(
      '/lookups/sheets',
      query: {if ((scope ?? '').trim().isNotEmpty) 'scope': scope!.trim()},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => SheetLookup.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  /// 当前护士个人常用文书（评估目录顶部「常用」；无使用记录则空）。
  Future<List<SheetLookup>> listFrequentSheets({int limit = 8}) {
    return _api.get(
      '/lookups/sheets/frequent',
      query: {'limit': '$limit'},
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => SheetLookup.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<List<SheetAssessmentSummary>> listAssessments({
    required String cureNo,
    String? sheetCode,
    int? status,

    /// ISO-8601；与 PC 护理记录时间窗一致。
    String? from,
    String? to,

    /// ASSESS=评估历史（排除评估隐藏）；RECORD=护理记录历史（仅记录可见）。
    String? scope,
  }) {
    return _api.get(
      '/sheet-assessments',
      query: {
        'cureNo': cureNo,
        if (sheetCode != null && sheetCode.isNotEmpty) 'sheetCode': sheetCode,
        if (status != null) 'status': status,
        if (from != null && from.isNotEmpty) 'from': from,
        if (to != null && to.isNotEmpty) 'to': to,
        if (scope != null && scope.trim().isNotEmpty) 'scope': scope.trim(),
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map(
            (e) => SheetAssessmentSummary.fromJson(e.cast<String, dynamic>()),
          )
          .toList(),
    );
  }

  Future<SheetAssessmentDetail> openAssessment(String id) {
    return _api.get(
      '/sheet-assessments/${Uri.encodeComponent(id)}',
      parse: (d) =>
          SheetAssessmentDetail.fromJson((d as Map).cast<String, dynamic>()),
    );
  }

  Future<TempSheetWeek> fetchVitalWeek({
    required String cureNo,
    required String startDate,
  }) {
    return _api.get(
      '/vitals/week',
      query: {'cureNo': cureNo, 'startDate': startDate},
      parse: (d) => TempSheetWeek.fromJson((d as Map).cast<String, dynamic>()),
    );
  }

  Future<List<VitalGroup>> fetchVitalGroups({
    required String cureNo,
    required String kind,
    required String date,
    int? hour,
  }) {
    return _api.get(
      '/vitals/groups',
      query: {
        'cureNo': cureNo,
        'kind': kind,
        'date': date,
        if (hour != null) 'hour': hour,
      },
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => VitalGroup.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<void> createVital(Map<String, dynamic> body) {
    return _api.post('/vitals', body: body);
  }

  Future<void> upsertVitalDay(Map<String, dynamic> body) {
    return _api.put('/vitals/day', body: body);
  }

  Future<List<VitalSignItem>> fetchVitalSignItems() {
    return _api.get(
      '/lookups/vital-sign-items',
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => VitalSignItem.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<List<VitalDayItem>> fetchVitalDayItems() {
    return _api.get(
      '/lookups/vital-day-items',
      parse: (d) => (d as List)
          .whereType<Map>()
          .map((e) => VitalDayItem.fromJson(e.cast<String, dynamic>()))
          .toList(),
    );
  }

  Future<VitalIoList> fetchIoFromSheet({
    required String cureNo,
    String? date,
    String? from,
    String? to,
  }) {
    return _api.get(
      '/vitals/io-from-sheet',
      query: {
        'cureNo': cureNo,
        if (date != null && date.isNotEmpty) 'date': date,
        if (from != null && from.isNotEmpty) 'from': from,
        if (to != null && to.isNotEmpty) 'to': to,
      },
      parse: (d) => VitalIoList.fromJson((d as Map).cast<String, dynamic>()),
    );
  }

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
    return _api.post(
      '/care-measures/apply',
      body: {
        'patientId': patientId,
        'cureNo': cureNo,
        'visitId': visitId,
        'tplCode': tplCode,
        'items': items,
        'sourceRuleCode': sourceRuleCode,
        'sourceRecordId': sourceRecordId,
        'sourceSheetCode': sourceSheetCode,
        'reason': reason,
      },
      parse: (d) {
        final m = (d as Map).cast<String, dynamic>();
        final codes = m['appliedItemCodes'];
        if (codes is! List) return <String>[];
        return codes.map((e) => '$e').where((e) => e.isNotEmpty).toList();
      },
    );
  }
}
