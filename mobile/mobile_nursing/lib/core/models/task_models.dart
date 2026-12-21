import 'dart:convert';

import 'package:mobile_nursing/core/models/work_status.dart';
class TaskScanStep {
  const TaskScanStep({
    required this.op,
    required this.label,
    required this.expect,
    this.scope = 'patient',
    this.expectedValue,
    this.acceptAny = false,
  });

  final String op;
  final String label;
  final String expect;
  final String scope;
  final String? expectedValue;
  /** true：任意非空扫入即过（如床旁条码匹配）。 */
  final bool acceptAny;

  bool get isPatientScope => scope.toLowerCase() != 'task';

  factory TaskScanStep.fromJson(Map<String, dynamic> j) => TaskScanStep(
        op: (j['op'] ?? 'scan').toString(),
        label: (j['label'] ?? '').toString(),
        expect: (j['expect'] ?? '').toString(),
        scope: (j['scope'] ?? '').toString().trim(),
        expectedValue: j['expectedValue']?.toString(),
        acceptAny: j['acceptAny'] == true,
      );
}

class NurseTask {
  NurseTask({
    required this.id,
    required this.taskType,
    required this.title,
    required this.status,
    required this.patientId,
    required this.cureNo,
    this.careItemId,
    this.content,
    this.usageText,
    this.freq,
    this.longTempFlag,
    this.priorityCode,
    this.visitId,
    this.bedNo,
    this.patientName,
    this.planTime,
    this.dueTime,
    this.executorName,
    this.assigneeEmpNo,
    this.assigneeName,
    this.sheetCode,
    this.sourceType = 'CARE_RULE',
    this.sourceRefId,
    this.completeTime,
    this.completeName,
    this.createTime,
    this.updateTime,
    this.listOpen,
    this.listRankTime,
    this.beforeComplete = const [],
    this.payload,
  });

  final String id;
  /** 所属护理措施 lmn_care_item.id */
  final String? careItemId;
  final String taskType;
  final String title;
  final String? content;
  final String? usageText;
  final String? freq;
  /** 长临 LONG|TEMP */
  final String? longTempFlag;
  final String? priorityCode;
  /// 结论码（[WorkStatus]）：-1 未完成 / 1 已完成 / 2 未执行取消 / 4 已执行作废 / 5 未执行 / 6 无需执行。
  /// 逾期与超时完成看 dueTime / completeTime，不占状态码。
  final int status;

  final String patientId;
  final String? visitId;
  final String cureNo;
  final String? bedNo;
  final String? patientName;
  final String? planTime;
  final String? dueTime;
  final String? executorName;
  final String? assigneeEmpNo;
  final String? assigneeName;
  final String? sheetCode;
  final String sourceType;
  final String? sourceRefId;
  final String? completeTime;
  final String? completeName;
  final String? createTime;
  final String? updateTime;
  /** 服务端物化：1=待办/超时置顶 */
  final int? listOpen;
  final String? listRankTime;
  final List<TaskScanStep> beforeComplete;
  final Map<String, dynamic>? payload;

  bool get isPending => status == WorkStatus.pending;

  /// 逾期：待办且已过 dueTime（后端不落「已超时」状态）。
  bool get isOverdue => status == WorkStatus.pending && _dueBeforeNow;

  /// 只有未完成可点完成（逾期也算未完成）。
  bool get canComplete => status == WorkStatus.pending;

  bool get _dueBeforeNow {
    final due = _parseTime(dueTime);
    return due != null && due.isBefore(DateTime.now());
  }

  /// 超时完成：已完成且完成时间晚于截止时间。
  bool get isDoneLate {
    if (status != WorkStatus.done) return false;
    final due = _parseTime(dueTime);
    final done = _parseTime(completeTime);
    return due != null && done != null && done.isAfter(due);
  }

  static DateTime? _parseTime(String? raw) {
    final text = (raw ?? '').trim();
    if (text.isEmpty) return null;
    try {
      return DateTime.parse(text);
    } catch (_) {
      return null;
    }
  }

  bool get isSheetFill =>
      (taskType.trim().toLowerCase() == 'sheet' ||
          sourceType.toUpperCase() == 'SHEET') &&
      (sheetCode ?? '').trim().isNotEmpty;

  /// CARE_RULE / RISK_MEASURE 挂了 evidenceForms → 完成须交证
  bool get isCareEvidence {
    final src = sourceType.trim().toUpperCase();
    if (src.isNotEmpty && src != 'CARE_RULE' && src != 'RISK_MEASURE') {
      return false;
    }
    final forms = payload?['evidenceForms'];
    return forms is List && forms.isNotEmpty;
  }

  /// 高危加码来源角标（认 RISK_MEASURE 或 payload.qcOrigin==true）
  String? get qcRiskOriginBadge {
    final src = sourceType.trim().toUpperCase();
    final isOrigin =
        src == 'RISK_MEASURE' || payload?['qcOrigin'] == true;
    if (!isOrigin) return null;
    final name = '${payload?['riskName'] ?? ''}'.trim();
    if (name.isNotEmpty) return '质控·$name';
    final code = '${payload?['riskCode'] ?? ''}'.trim();
    if (code.isNotEmpty) return '质控·$code';
    final t = title.trim();
    final sep = t.indexOf('·');
    if (t.startsWith('高危') && sep >= 0) {
      final tail = t.substring(sep + 1).trim();
      if (tail.isNotEmpty) return '质控·$tail';
    }
    return '质控加码';
  }

  /// 下一份未完成证据的 key / config / data
  Map<String, dynamic>? get careEvidencePendingForm {
    if (!isCareEvidence) return null;
    return _pendingEvidenceForm(_payloadEvidenceForms);
  }

  /// 已交证表单（完成后查看）
  Map<String, dynamic>? get careEvidenceFilledForm {
    if (!isCareEvidence) return null;
    return _filledEvidenceForm(_payloadEvidenceForms);
  }

  bool get hasCareEvidenceFilled => careEvidenceFilledForm != null;

  List<Map<String, dynamic>> get _payloadEvidenceForms {
    final forms = payload?['evidenceForms'];
    if (forms is! List || forms.isEmpty) return const [];
    final out = <Map<String, dynamic>>[];
    for (final raw in forms) {
      if (raw is Map) out.add(raw.cast<String, dynamic>());
    }
    return out;
  }

  static Map<String, dynamic>? _pendingEvidenceForm(
    List<Map<String, dynamic>> forms,
  ) {
    if (forms.isEmpty) return null;
    for (final m in forms) {
      if (!_evidenceFormDone(m)) return m;
    }
    return forms.first;
  }

  static Map<String, dynamic>? _filledEvidenceForm(
    List<Map<String, dynamic>> forms,
  ) {
    for (final m in forms) {
      if (_evidenceFormDone(m)) return m;
    }
    for (final m in forms) {
      if (_evidenceFormHasData(m)) return m;
    }
    return null;
  }

  static bool _evidenceFormHasData(Map<String, dynamic> m) {
    final data = m['data'];
    if (data == null) return false;
    if (data is String) return data.trim().isNotEmpty;
    if (data is Map) return true;
    return '$data'.trim().isNotEmpty;
  }

  static bool _evidenceFormDone(Map<String, dynamic> m) {
    final status = m['status'];
    final st = status is num ? status.toInt() : int.tryParse('${status ?? ''}');
    return st == 2 && _evidenceFormHasData(m);
  }

  String? get careEvidenceKey {
    final key = '${careEvidencePendingForm?['key'] ?? ''}'.trim();
    return key.isEmpty ? null : key;
  }

  Map<String, dynamic>? get careEvidenceConfig {
    return _parseEvidenceConfig(careEvidencePendingForm?['config']);
  }

  Map<String, dynamic>? get careEvidenceData {
    final parsed = _parseEvidenceDataRaw(careEvidencePendingForm?['data']);
    return parsed == null ? null : _asEditableEvidenceRecord(parsed);
  }

  Map<String, dynamic>? get careEvidenceConfigForView {
    return _parseEvidenceConfig(careEvidenceFilledForm?['config']);
  }

  /// 只读查看：保留已提交 status
  Map<String, dynamic>? get careEvidenceDataForView {
    return _parseEvidenceDataRaw(careEvidenceFilledForm?['data']);
  }

  static Map<String, dynamic>? _parseEvidenceConfig(dynamic raw) {
    if (raw is Map) return raw.cast<String, dynamic>();
    if (raw is String && raw.trim().isNotEmpty) {
      try {
        final decoded = jsonDecode(raw.trim());
        if (decoded is Map) return decoded.cast<String, dynamic>();
      } catch (_) {}
    }
    return null;
  }

  static Map<String, dynamic>? _parseEvidenceDataRaw(dynamic raw) {
    if (raw is Map) return raw.cast<String, dynamic>();
    if (raw is String && raw.trim().isNotEmpty) {
      try {
        final decoded = jsonDecode(raw.trim());
        if (decoded is Map) return decoded.cast<String, dynamic>();
      } catch (_) {}
    }
    return null;
  }

  factory NurseTask.fromJson(Map<String, dynamic> j) => NurseTask(
        id: (j['id'] ?? '').toString(),
        careItemId: j['careItemId']?.toString(),
        taskType: (j['taskType'] ?? '').toString(),
        title: (j['title'] ?? '').toString(),
        content: j['content']?.toString(),
        usageText: j['usageText']?.toString(),
        freq: j['freq']?.toString(),
        longTempFlag: j['longTempFlag']?.toString(),
        priorityCode: j['priorityCode']?.toString(),
        status: (j['status'] as num?)?.toInt() ?? 0,
        patientId: (j['patientId'] ?? '').toString(),
        visitId: j['visitId']?.toString(),
        cureNo: (j['cureNo'] ?? '').toString(),
        bedNo: j['bedNo']?.toString(),
        patientName: j['patientName']?.toString(),
        planTime: j['planTime']?.toString(),
        dueTime: j['dueTime']?.toString(),
        executorName: j['executorName']?.toString(),
        assigneeEmpNo: j['assigneeEmpNo']?.toString(),
        assigneeName: j['assigneeName']?.toString(),
        sheetCode: j['sheetCode']?.toString(),
        sourceType: (j['sourceType'] ?? 'CARE_RULE').toString(),
        sourceRefId: j['sourceRefId']?.toString(),
        completeTime: j['completeTime']?.toString(),
        completeName: j['completeName']?.toString(),
        createTime: j['createTime']?.toString(),
        updateTime: j['updateTime']?.toString(),
        listOpen: (j['listOpen'] as num?)?.toInt(),
        listRankTime: j['listRankTime']?.toString(),
        beforeComplete: (j['beforeComplete'] as List?)
                ?.whereType<Map>()
                .map((e) => TaskScanStep.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        payload: j['payload'] is Map
            ? (j['payload'] as Map).cast<String, dynamic>()
            : null,
      );
}

/// 打回预填：SheetForm 遇 record.status=2 会整表只读，强制草稿。
Map<String, dynamic> _asEditableEvidenceRecord(Map<String, dynamic> raw) {
  final out = Map<String, dynamic>.from(raw);
  final rec = out['record'];
  if (rec is Map) {
    final record = Map<String, dynamic>.from(rec.cast<String, dynamic>());
    record['status'] = 1;
    out['record'] = record;
  }
  return out;
}


