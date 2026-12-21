// Adverse models (from qc_models).
// —— Adverse ——

class AdverseEvidenceForm {
  AdverseEvidenceForm({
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

  factory AdverseEvidenceForm.fromJson(Map<String, dynamic> j) => AdverseEvidenceForm(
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
}

class AdverseAction {
  AdverseAction({
    required this.id,
    required this.eventId,
    required this.content,
    this.ownerEmpNo,
    this.ownerName,
    this.dueDate,
    this.evidenceForms,
    required this.status,
    required this.statusLabel,
    this.doneAt,
    this.followupResult,
    this.followupResultLabel,
    this.followupNote,
    this.followupEmpNo,
    this.followupName,
    this.followupAt,
    required this.sortOrder,
  });

  final int id;
  final int eventId;
  final String content;
  final String? ownerEmpNo;
  final String? ownerName;
  final String? dueDate;
  final List<AdverseEvidenceForm>? evidenceForms;

  /// 结论码：-1 未完成 / 1 已完成 / 2 已取消
  final int status;
  final String statusLabel;
  final String? doneAt;
  final String? followupResult;
  final String? followupResultLabel;
  final String? followupNote;
  final String? followupEmpNo;
  final String? followupName;
  final String? followupAt;
  final int sortOrder;

  factory AdverseAction.fromJson(Map<String, dynamic> j) => AdverseAction(
        id: (j['id'] as num).toInt(),
        eventId: (j['eventId'] as num).toInt(),
        content: (j['content'] ?? '').toString(),
        ownerEmpNo: j['ownerEmpNo']?.toString(),
        ownerName: j['ownerName']?.toString(),
        dueDate: j['dueDate']?.toString(),
        evidenceForms: (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => AdverseEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList(),
        status: (j['status'] as num?)?.toInt() ?? -1,
        statusLabel: (j['statusLabel'] ?? '').toString(),
        doneAt: j['doneAt']?.toString(),
        followupResult: j['followupResult']?.toString(),
        followupResultLabel: j['followupResultLabel']?.toString(),
        followupNote: j['followupNote']?.toString(),
        followupEmpNo: j['followupEmpNo']?.toString(),
        followupName: j['followupName']?.toString(),
        followupAt: j['followupAt']?.toString(),
        sortOrder: (j['sortOrder'] as num?)?.toInt() ?? 0,
      );
}

class AdverseRca {
  AdverseRca({
    required this.id,
    required this.eventId,
    this.reviewSummary,
    this.directCause,
    this.rootCause,
    this.fishbone,
    this.responsibility,
    this.responsibilityLabel,
    required this.finalized,
    this.analystEmpNo,
    this.analystName,
    this.analyzedAt,
  });

  final int id;
  final int eventId;
  final String? reviewSummary;
  final String? directCause;
  final String? rootCause;
  /// category code → factor strings
  final Map<String, dynamic>? fishbone;
  final String? responsibility;
  final String? responsibilityLabel;
  final bool finalized;
  final String? analystEmpNo;
  final String? analystName;
  final String? analyzedAt;

  factory AdverseRca.fromJson(Map<String, dynamic> j) => AdverseRca(
        id: (j['id'] as num).toInt(),
        eventId: (j['eventId'] as num).toInt(),
        reviewSummary: j['reviewSummary']?.toString(),
        directCause: j['directCause']?.toString(),
        rootCause: j['rootCause']?.toString(),
        fishbone: j['fishbone'] is Map ? Map<String, dynamic>.from(j['fishbone'] as Map) : null,
        responsibility: j['responsibility']?.toString(),
        responsibilityLabel: j['responsibilityLabel']?.toString(),
        finalized: j['finalized'] == true,
        analystEmpNo: j['analystEmpNo']?.toString(),
        analystName: j['analystName']?.toString(),
        analyzedAt: j['analyzedAt']?.toString(),
      );
}

class AdverseFishboneCategory {
  AdverseFishboneCategory({
    required this.code,
    required this.name,
    required this.sortNo,
    this.color,
  });

  final String code;
  final String name;
  final int sortNo;
  final String? color;

  factory AdverseFishboneCategory.fromJson(Map<String, dynamic> j) => AdverseFishboneCategory(
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        sortNo: (j['sortNo'] as num?)?.toInt() ?? 0,
        color: j['color']?.toString(),
      );
}

class AdverseFishboneConfig {
  AdverseFishboneConfig({
    required this.categories,
    required this.presets,
    this.actionPresets,
    this.assigneeRoles,
  });

  final List<AdverseFishboneCategory> categories;
  /// category code → preset factor strings
  final Map<String, dynamic> presets;
  final List<String>? actionPresets;
  final List<String>? assigneeRoles;

  factory AdverseFishboneConfig.fromJson(Map<String, dynamic> j) => AdverseFishboneConfig(
        categories: (j['categories'] as List?)
                ?.whereType<Map>()
                .map((e) => AdverseFishboneCategory.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        presets: j['presets'] is Map ? Map<String, dynamic>.from(j['presets'] as Map) : {},
        actionPresets: (j['actionPresets'] as List?)?.map((e) => e.toString()).toList(),
        assigneeRoles: (j['assigneeRoles'] as List?)?.map((e) => e.toString()).toList(),
      );
}

class AdverseEvent {
  AdverseEvent({
    required this.id,
    required this.eventNo,
    required this.eventType,
    required this.eventTypeLabel,
    required this.severity,
    required this.severityLabel,
    required this.occurrenceKind,
    required this.occurrenceKindLabel,
    required this.status,
    required this.statusLabel,
    required this.occurredAt,
    this.wardCode,
    this.wardName,
    this.deptCode,
    this.deptName,
    this.cureNo,
    this.patientName,
    this.bedNo,
    this.patientSex,
    this.patientAge,
    required this.title,
    required this.description,
    this.immediateAction,
    this.reviewComment,
    this.sourceSheetCode,
    this.sourceRecordId,
    required this.reporterEmpNo,
    required this.reporterName,
    this.reviewerEmpNo,
    this.reviewerName,
    this.submittedAt,
    this.closedAt,
    this.createTime,
    this.updateTime,
    this.rca,
    this.actions,
  });

  final int id;
  final String eventNo;
  final String eventType;
  final String eventTypeLabel;
  final String severity;
  final String severityLabel;
  final String occurrenceKind;
  final String occurrenceKindLabel;
  final String status;
  final String statusLabel;
  final String occurredAt;
  final String? wardCode;
  final String? wardName;
  final String? deptCode;
  final String? deptName;
  final String? cureNo;
  final String? patientName;
  final String? bedNo;
  final String? patientSex;
  final String? patientAge;
  final String title;
  final String description;
  final String? immediateAction;
  final String? reviewComment;
  final String? sourceSheetCode;
  final String? sourceRecordId;
  final String reporterEmpNo;
  final String reporterName;
  final String? reviewerEmpNo;
  final String? reviewerName;
  final String? submittedAt;
  final String? closedAt;
  final String? createTime;
  final String? updateTime;
  final AdverseRca? rca;
  final List<AdverseAction>? actions;

  factory AdverseEvent.fromJson(Map<String, dynamic> j) => AdverseEvent(
        id: (j['id'] as num).toInt(),
        eventNo: (j['eventNo'] ?? '').toString(),
        eventType: (j['eventType'] ?? '').toString(),
        eventTypeLabel: (j['eventTypeLabel'] ?? '').toString(),
        severity: (j['severity'] ?? '').toString(),
        severityLabel: (j['severityLabel'] ?? '').toString(),
        occurrenceKind: (j['occurrenceKind'] ?? '').toString(),
        occurrenceKindLabel: (j['occurrenceKindLabel'] ?? '').toString(),
        status: (j['status'] ?? '').toString(),
        statusLabel: (j['statusLabel'] ?? '').toString(),
        occurredAt: (j['occurredAt'] ?? '').toString(),
        wardCode: j['wardCode']?.toString(),
        wardName: j['wardName']?.toString(),
        deptCode: j['deptCode']?.toString(),
        deptName: j['deptName']?.toString(),
        cureNo: j['cureNo']?.toString(),
        patientName: j['patientName']?.toString(),
        bedNo: j['bedNo']?.toString(),
        patientSex: j['patientSex']?.toString(),
        patientAge: j['patientAge']?.toString(),
        title: (j['title'] ?? '').toString(),
        description: (j['description'] ?? '').toString(),
        immediateAction: j['immediateAction']?.toString(),
        reviewComment: j['reviewComment']?.toString(),
        sourceSheetCode: j['sourceSheetCode']?.toString(),
        sourceRecordId: j['sourceRecordId']?.toString(),
        reporterEmpNo: (j['reporterEmpNo'] ?? '').toString(),
        reporterName: (j['reporterName'] ?? '').toString(),
        reviewerEmpNo: j['reviewerEmpNo']?.toString(),
        reviewerName: j['reviewerName']?.toString(),
        submittedAt: j['submittedAt']?.toString(),
        closedAt: j['closedAt']?.toString(),
        createTime: j['createTime']?.toString(),
        updateTime: j['updateTime']?.toString(),
        rca: j['rca'] is Map
            ? AdverseRca.fromJson((j['rca'] as Map).cast<String, dynamic>())
            : null,
        actions: (j['actions'] as List?)
            ?.whereType<Map>()
            .map((e) => AdverseAction.fromJson(e.cast<String, dynamic>()))
            .toList(),
      );
}

