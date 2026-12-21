// Check models (from qc_models).
class QcCheckEvidenceForm {
  QcCheckEvidenceForm({
    required this.key,
    required this.name,
    required this.config,
    this.data,
    this.labels,
    this.hasMedia,
    this.status,
    this.statusLabel,
    this.done,
  });

  final String key;
  final String name;
  final String config;
  final String? data;
  final List<String>? labels;
  final bool? hasMedia;
  final int? status;
  final String? statusLabel;
  final bool? done;

  factory QcCheckEvidenceForm.fromJson(Map<String, dynamic> j) => QcCheckEvidenceForm(
        key: (j['key'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        config: (j['config'] ?? '').toString(),
        data: j['data']?.toString(),
        labels: (j['labels'] as List?)?.map((e) => e.toString()).toList(),
        hasMedia: j['hasMedia'] as bool?,
        status: (j['status'] as num?)?.toInt(),
        statusLabel: j['statusLabel']?.toString(),
        done: j['done'] as bool?,
      );

  QcCheckEvidenceForm copyWith({
    String? data,
    int? status,
    String? statusLabel,
    bool? done,
  }) =>
      QcCheckEvidenceForm(
        key: key,
        name: name,
        config: config,
        data: data ?? this.data,
        labels: labels,
        hasMedia: hasMedia,
        status: status ?? this.status,
        statusLabel: statusLabel ?? this.statusLabel,
        done: done ?? this.done,
      );
}

class QcChecklistItem {
  QcChecklistItem({
    required this.id,
    required this.checklistId,
    required this.content,
    required this.itemRole,
    required this.itemRoleLabel,
    required this.maxScore,
    required this.required,
    this.evidenceReqs,
    required this.sortOrder,
  });

  final int id;
  final int checklistId;
  final String content;
  final String itemRole;
  final String itemRoleLabel;
  final num maxScore;
  final bool required;
  final List<Map<String, dynamic>>? evidenceReqs;
  final int sortOrder;

  factory QcChecklistItem.fromJson(Map<String, dynamic> j) => QcChecklistItem(
        id: (j['id'] as num).toInt(),
        checklistId: (j['checklistId'] as num).toInt(),
        content: (j['content'] ?? '').toString(),
        itemRole: (j['itemRole'] ?? '').toString(),
        itemRoleLabel: (j['itemRoleLabel'] ?? '').toString(),
        maxScore: (j['maxScore'] as num?) ?? 0,
        required: j['required'] == true,
        evidenceReqs: (j['evidenceReqs'] as List?)
            ?.whereType<Map>()
            .map((e) => e.cast<String, dynamic>())
            .toList(),
        sortOrder: (j['sortOrder'] as num?)?.toInt() ?? 0,
      );
}

class QcChecklist {
  QcChecklist({
    required this.id,
    required this.code,
    required this.name,
    required this.mode,
    required this.modeLabel,
    this.standardRef,
    this.description,
    required this.enabled,
    required this.itemCount,
    this.items,
    this.createTime,
    this.updateTime,
  });

  final int id;
  final String code;
  final String name;
  final String mode;
  final String modeLabel;
  final String? standardRef;
  final String? description;
  final bool enabled;
  final int itemCount;
  final List<QcChecklistItem>? items;
  final String? createTime;
  final String? updateTime;

  factory QcChecklist.fromJson(Map<String, dynamic> j) => QcChecklist(
        id: (j['id'] as num).toInt(),
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        mode: (j['mode'] ?? '').toString(),
        modeLabel: (j['modeLabel'] ?? '').toString(),
        standardRef: j['standardRef']?.toString(),
        description: j['description']?.toString(),
        enabled: j['enabled'] == true,
        itemCount: (j['itemCount'] as num?)?.toInt() ?? 0,
        items: (j['items'] as List?)
            ?.whereType<Map>()
            .map((e) => QcChecklistItem.fromJson(e.cast<String, dynamic>()))
            .toList(),
        createTime: j['createTime']?.toString(),
        updateTime: j['updateTime']?.toString(),
      );
}

class QcCheckScore {
  QcCheckScore({
    required this.id,
    required this.recordId,
    required this.itemId,
    required this.itemContent,
    required this.itemRole,
    required this.itemRoleLabel,
    required this.maxScore,
    required this.required,
    required this.sortOrder,
    this.result,
    this.resultLabel,
    required this.score,
    this.remark,
    this.evidenceForms,
  });

  final int id;
  final int recordId;
  final int itemId;
  final String itemContent;
  final String itemRole;
  final String itemRoleLabel;
  final num maxScore;
  final bool required;
  final int sortOrder;
  final String? result;
  final String? resultLabel;
  final num score;
  final String? remark;
  final List<QcCheckEvidenceForm>? evidenceForms;

  factory QcCheckScore.fromJson(Map<String, dynamic> j) => QcCheckScore(
        id: (j['id'] as num).toInt(),
        recordId: (j['recordId'] as num).toInt(),
        itemId: (j['itemId'] as num).toInt(),
        itemContent: (j['itemContent'] ?? '').toString(),
        itemRole: (j['itemRole'] ?? '').toString(),
        itemRoleLabel: (j['itemRoleLabel'] ?? '').toString(),
        maxScore: (j['maxScore'] as num?) ?? 0,
        required: j['required'] == true,
        sortOrder: (j['sortOrder'] as num?)?.toInt() ?? 0,
        result: j['result']?.toString(),
        resultLabel: j['resultLabel']?.toString(),
        score: (j['score'] as num?) ?? 0,
        remark: j['remark']?.toString(),
        evidenceForms: (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => QcCheckEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList(),
      );
}

class QcCheckIssue {
  QcCheckIssue({
    required this.id,
    required this.recordId,
    this.itemId,
    this.itemContent,
    required this.description,
    required this.severity,
    required this.severityLabel,
    this.ownerEmpNo,
    this.ownerName,
    this.dueDate,
    this.cureNo,
    this.evidenceForms,
    this.status,
    this.statusLabel,
    this.doneNote,
    this.doneAt,
    this.followupResult,
    this.followupResultLabel,
    this.followupNote,
    this.followupEmpNo,
    this.followupName,
    this.followupAt,
  });

  final int id;
  final int recordId;
  final int? itemId;
  final String? itemContent;
  final String description;
  final String severity;
  final String severityLabel;
  final String? ownerEmpNo;
  final String? ownerName;
  final String? dueDate;
  final String? cureNo;
  final List<QcCheckEvidenceForm>? evidenceForms;

  /// 结论码：-1 待整改 / 1 已完成 / 2 已取消
  final int? status;
  final String? statusLabel;
  final String? doneNote;
  final String? doneAt;
  final String? followupResult;
  final String? followupResultLabel;
  final String? followupNote;
  final String? followupEmpNo;
  final String? followupName;
  final String? followupAt;

  factory QcCheckIssue.fromJson(Map<String, dynamic> j) => QcCheckIssue(
        id: (j['id'] as num).toInt(),
        recordId: (j['recordId'] as num).toInt(),
        itemId: (j['itemId'] as num?)?.toInt(),
        itemContent: j['itemContent']?.toString(),
        description: (j['description'] ?? '').toString(),
        severity: (j['severity'] ?? '').toString(),
        severityLabel: (j['severityLabel'] ?? '').toString(),
        ownerEmpNo: j['ownerEmpNo']?.toString(),
        ownerName: j['ownerName']?.toString(),
        dueDate: j['dueDate']?.toString(),
        cureNo: j['cureNo']?.toString(),
        evidenceForms: (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => QcCheckEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList(),
        status: (j['status'] as num?)?.toInt(),
        statusLabel: j['statusLabel']?.toString(),
        doneNote: j['doneNote']?.toString(),
        doneAt: j['doneAt']?.toString(),
        followupResult: j['followupResult']?.toString(),
        followupResultLabel: j['followupResultLabel']?.toString(),
        followupNote: j['followupNote']?.toString(),
        followupEmpNo: j['followupEmpNo']?.toString(),
        followupName: j['followupName']?.toString(),
        followupAt: j['followupAt']?.toString(),
      );
}

class QcCheckRecord {
  QcCheckRecord({
    required this.id,
    required this.planId,
    required this.checklistId,
    required this.status,
    required this.statusLabel,
    required this.scoreGot,
    required this.scoreMax,
    this.passRate,
    this.summary,
    this.checkerEmpNo,
    this.checkerName,
    this.checkedAt,
    required this.scores,
    required this.issues,
  });

  final int id;
  final int planId;
  final int checklistId;
  final String status;
  final String statusLabel;
  final num scoreGot;
  final num scoreMax;
  final num? passRate;
  final String? summary;
  final String? checkerEmpNo;
  final String? checkerName;
  final String? checkedAt;
  final List<QcCheckScore> scores;
  final List<QcCheckIssue> issues;

  factory QcCheckRecord.fromJson(Map<String, dynamic> j) => QcCheckRecord(
        id: (j['id'] as num).toInt(),
        planId: (j['planId'] as num).toInt(),
        checklistId: (j['checklistId'] as num).toInt(),
        status: (j['status'] ?? '').toString(),
        statusLabel: (j['statusLabel'] ?? '').toString(),
        scoreGot: (j['scoreGot'] as num?) ?? 0,
        scoreMax: (j['scoreMax'] as num?) ?? 0,
        passRate: j['passRate'] as num?,
        summary: j['summary']?.toString(),
        checkerEmpNo: j['checkerEmpNo']?.toString(),
        checkerName: j['checkerName']?.toString(),
        checkedAt: j['checkedAt']?.toString(),
        scores: (j['scores'] as List?)
                ?.whereType<Map>()
                .map((e) => QcCheckScore.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        issues: (j['issues'] as List?)
                ?.whereType<Map>()
                .map((e) => QcCheckIssue.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
      );
}

class QcCheckPlan {
  QcCheckPlan({
    required this.id,
    required this.planNo,
    this.batchNo,
    required this.checklistId,
    this.checklistCode,
    this.checklistName,
    required this.title,
    this.wardCode,
    this.wardName,
    this.deptCode,
    this.deptName,
    required this.plannedDate,
    this.assigneeEmpNo,
    this.assigneeName,
    required this.status,
    required this.statusLabel,
    this.remark,
    this.createTime,
    this.updateTime,
    this.record,
  });

  final int id;
  final String planNo;
  final String? batchNo;
  final int checklistId;
  final String? checklistCode;
  final String? checklistName;
  final String title;
  final String? wardCode;
  final String? wardName;
  final String? deptCode;
  final String? deptName;
  final String plannedDate;
  final String? assigneeEmpNo;
  final String? assigneeName;
  final String status;
  final String statusLabel;
  final String? remark;
  final String? createTime;
  final String? updateTime;
  final QcCheckRecord? record;

  factory QcCheckPlan.fromJson(Map<String, dynamic> j) => QcCheckPlan(
        id: (j['id'] as num).toInt(),
        planNo: (j['planNo'] ?? '').toString(),
        batchNo: j['batchNo']?.toString(),
        checklistId: (j['checklistId'] as num).toInt(),
        checklistCode: j['checklistCode']?.toString(),
        checklistName: j['checklistName']?.toString(),
        title: (j['title'] ?? '').toString(),
        wardCode: j['wardCode']?.toString(),
        wardName: j['wardName']?.toString(),
        deptCode: j['deptCode']?.toString(),
        deptName: j['deptName']?.toString(),
        plannedDate: (j['plannedDate'] ?? '').toString(),
        assigneeEmpNo: j['assigneeEmpNo']?.toString(),
        assigneeName: j['assigneeName']?.toString(),
        status: (j['status'] ?? '').toString(),
        statusLabel: (j['statusLabel'] ?? '').toString(),
        remark: j['remark']?.toString(),
        createTime: j['createTime']?.toString(),
        updateTime: j['updateTime']?.toString(),
        record: j['record'] is Map
            ? QcCheckRecord.fromJson((j['record'] as Map).cast<String, dynamic>())
            : null,
      );
}

class CreateQcCheckPlanResult {
  CreateQcCheckPlanResult({required this.batchNo, required this.planIds});

  final String batchNo;
  final List<int> planIds;

  factory CreateQcCheckPlanResult.fromJson(Map<String, dynamic> j) => CreateQcCheckPlanResult(
        batchNo: (j['batchNo'] ?? '').toString(),
        planIds: (j['planIds'] as List?)?.map((e) => (e as num).toInt()).toList() ?? const [],
      );
}

class StartQcCheckResult {
  StartQcCheckResult({
    this.batchNo,
    required this.startedPlanIds,
    this.skippedPlanIds = const [],
  });

  final String? batchNo;
  final List<int> startedPlanIds;
  final List<int> skippedPlanIds;

  factory StartQcCheckResult.fromJson(Map<String, dynamic> j) => StartQcCheckResult(
        batchNo: j['batchNo']?.toString(),
        startedPlanIds:
            (j['startedPlanIds'] as List?)?.map((e) => (e as num).toInt()).toList() ?? const [],
        skippedPlanIds:
            (j['skippedPlanIds'] as List?)?.map((e) => (e as num).toInt()).toList() ?? const [],
      );
}

class QcCheckAssigneeTplItem {
  QcCheckAssigneeTplItem({
    required this.wardCode,
    this.wardName,
    required this.assigneeEmpNo,
    required this.assigneeName,
    required this.sortOrder,
  });

  final String wardCode;
  final String? wardName;
  final String assigneeEmpNo;
  final String assigneeName;
  final int sortOrder;

  factory QcCheckAssigneeTplItem.fromJson(Map<String, dynamic> j) => QcCheckAssigneeTplItem(
        wardCode: (j['wardCode'] ?? '').toString(),
        wardName: j['wardName']?.toString(),
        assigneeEmpNo: (j['assigneeEmpNo'] ?? '').toString(),
        assigneeName: (j['assigneeName'] ?? '').toString(),
        sortOrder: (j['sortOrder'] as num?)?.toInt() ?? 0,
      );

  Map<String, dynamic> toJson() => {
        'wardCode': wardCode,
        'assigneeEmpNo': assigneeEmpNo,
        'assigneeName': assigneeName,
        'sortOrder': sortOrder,
      };
}

class QcCheckAssigneeTpl {
  QcCheckAssigneeTpl({
    required this.id,
    required this.name,
    this.remark,
    required this.itemCount,
    this.items,
    this.createTime,
    this.updateTime,
  });

  final int id;
  final String name;
  final String? remark;
  final int itemCount;
  final List<QcCheckAssigneeTplItem>? items;
  final String? createTime;
  final String? updateTime;

  factory QcCheckAssigneeTpl.fromJson(Map<String, dynamic> j) => QcCheckAssigneeTpl(
        id: (j['id'] as num).toInt(),
        name: (j['name'] ?? '').toString(),
        remark: j['remark']?.toString(),
        itemCount: (j['itemCount'] as num?)?.toInt() ?? 0,
        items: (j['items'] as List?)
            ?.whereType<Map>()
            .map((e) => QcCheckAssigneeTplItem.fromJson(e.cast<String, dynamic>()))
            .toList(),
        createTime: j['createTime']?.toString(),
        updateTime: j['updateTime']?.toString(),
      );
}

