// Risk models (from qc_models).
class QcRiskEvidenceForm {
  QcRiskEvidenceForm({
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

  factory QcRiskEvidenceForm.fromJson(Map<String, dynamic> j) => QcRiskEvidenceForm(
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

class QcRiskMeasure {
  QcRiskMeasure({
    required this.id,
    required this.caseId,
    required this.content,
    required this.source,
    required this.sourceLabel,
    this.tplCode,
    this.itemCode,
    this.freq,
    this.ownerEmpNo,
    this.ownerName,
    this.dueDate,
    required this.status,
    required this.statusLabel,
    this.doneNote,
    this.evidenceForms,
    this.doneAt,
    this.doneBy,
    this.doneName,
    required this.sortOrder,
  });

  final int id;
  final int caseId;
  final String content;
  final String source;
  final String sourceLabel;
  final String? tplCode;
  final String? itemCode;
  final String? freq;
  final String? ownerEmpNo;
  final String? ownerName;
  final String? dueDate;

  /// 结论码：-1 待完成 / 1 已完成 / 2 已取消
  final int status;
  final String statusLabel;
  final String? doneNote;
  final List<QcRiskEvidenceForm>? evidenceForms;
  final String? doneAt;
  final String? doneBy;
  final String? doneName;
  final int sortOrder;

  factory QcRiskMeasure.fromJson(Map<String, dynamic> j) => QcRiskMeasure(
        id: (j['id'] as num).toInt(),
        caseId: (j['caseId'] as num).toInt(),
        content: (j['content'] ?? '').toString(),
        source: (j['source'] ?? '').toString(),
        sourceLabel: (j['sourceLabel'] ?? '').toString(),
        tplCode: j['tplCode']?.toString(),
        itemCode: j['itemCode']?.toString(),
        freq: j['freq']?.toString(),
        ownerEmpNo: j['ownerEmpNo']?.toString(),
        ownerName: j['ownerName']?.toString(),
        dueDate: j['dueDate']?.toString(),
        status: (j['status'] as num?)?.toInt() ?? -1,
        statusLabel: (j['statusLabel'] ?? '').toString(),
        doneNote: j['doneNote']?.toString(),
        evidenceForms: (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => QcRiskEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList(),
        doneAt: j['doneAt']?.toString(),
        doneBy: j['doneBy']?.toString(),
        doneName: j['doneName']?.toString(),
        sortOrder: (j['sortOrder'] as num?)?.toInt() ?? 0,
      );
}

class QcRiskClinicalMeasure {
  QcRiskClinicalMeasure({
    required this.itemId,
    required this.planId,
    required this.tplCode,
    this.tplName,
    required this.itemCode,
    required this.itemName,
    this.freq,
    required this.status,
    required this.statusLabel,
    required this.defaultMeasure,
    required this.originLabel,
    required this.executed,
    required this.doneTaskCount,
    this.startTime,
    this.stopTime,
    required this.canCancel,
  });

  final String itemId;
  final String planId;
  final String tplCode;
  final String? tplName;
  final String itemCode;
  final String itemName;
  final String? freq;
  final int status;
  final String statusLabel;
  final bool defaultMeasure;
  final String originLabel;
  final bool executed;
  final int doneTaskCount;
  final String? startTime;
  final String? stopTime;
  final bool canCancel;

  factory QcRiskClinicalMeasure.fromJson(Map<String, dynamic> j) => QcRiskClinicalMeasure(
        itemId: (j['itemId'] ?? '').toString(),
        planId: (j['planId'] ?? '').toString(),
        tplCode: (j['tplCode'] ?? '').toString(),
        tplName: j['tplName']?.toString(),
        itemCode: (j['itemCode'] ?? '').toString(),
        itemName: (j['itemName'] ?? '').toString(),
        freq: j['freq']?.toString(),
        status: (j['status'] as num?)?.toInt() ?? 0,
        statusLabel: (j['statusLabel'] ?? '').toString(),
        defaultMeasure: j['defaultMeasure'] == true,
        originLabel: (j['originLabel'] ?? '').toString(),
        executed: j['executed'] == true,
        doneTaskCount: (j['doneTaskCount'] as num?)?.toInt() ?? 0,
        startTime: j['startTime']?.toString(),
        stopTime: j['stopTime']?.toString(),
        canCancel: j['canCancel'] == true,
      );
}

class QcRiskCase {
  QcRiskCase({
    required this.id,
    required this.caseNo,
    required this.riskCode,
    this.riskName,
    required this.riskLevel,
    required this.riskLevelLabel,
    required this.status,
    required this.statusLabel,
    required this.source,
    required this.sourceLabel,
    required this.cureNo,
    this.wardCode,
    this.deptCode,
    this.patientName,
    this.bedNo,
    this.ownerEmpNo,
    this.ownerName,
    this.enrolledAt,
    this.clearedAt,
    this.clearReason,
    this.clearReasonLabel,
    this.clearNote,
    this.remark,
    this.reopenCount,
    this.lastReopenedAt,
    required this.openMeasureCount,
    required this.measures,
    this.clinicalMeasures,
  });

  final int id;
  final String caseNo;
  final String riskCode;
  final String? riskName;
  final String riskLevel;
  final String riskLevelLabel;
  final String status;
  final String statusLabel;
  final String source;
  final String sourceLabel;
  final String cureNo;
  final String? wardCode;
  final String? deptCode;
  final String? patientName;
  final String? bedNo;
  final String? ownerEmpNo;
  final String? ownerName;
  final String? enrolledAt;
  final String? clearedAt;
  final String? clearReason;
  final String? clearReasonLabel;
  final String? clearNote;
  final String? remark;
  final int? reopenCount;
  final String? lastReopenedAt;
  final int openMeasureCount;
  final List<QcRiskMeasure> measures;
  final List<QcRiskClinicalMeasure>? clinicalMeasures;

  factory QcRiskCase.fromJson(Map<String, dynamic> j) => QcRiskCase(
        id: (j['id'] as num).toInt(),
        caseNo: (j['caseNo'] ?? '').toString(),
        riskCode: (j['riskCode'] ?? '').toString(),
        riskName: j['riskName']?.toString(),
        riskLevel: (j['riskLevel'] ?? '').toString(),
        riskLevelLabel: (j['riskLevelLabel'] ?? '').toString(),
        status: (j['status'] ?? '').toString(),
        statusLabel: (j['statusLabel'] ?? '').toString(),
        source: (j['source'] ?? '').toString(),
        sourceLabel: (j['sourceLabel'] ?? '').toString(),
        cureNo: (j['cureNo'] ?? '').toString(),
        wardCode: j['wardCode']?.toString(),
        deptCode: j['deptCode']?.toString(),
        patientName: j['patientName']?.toString(),
        bedNo: j['bedNo']?.toString(),
        ownerEmpNo: j['ownerEmpNo']?.toString(),
        ownerName: j['ownerName']?.toString(),
        enrolledAt: j['enrolledAt']?.toString(),
        clearedAt: j['clearedAt']?.toString(),
        clearReason: j['clearReason']?.toString(),
        clearReasonLabel: j['clearReasonLabel']?.toString(),
        clearNote: j['clearNote']?.toString(),
        remark: j['remark']?.toString(),
        reopenCount: (j['reopenCount'] as num?)?.toInt(),
        lastReopenedAt: j['lastReopenedAt']?.toString(),
        openMeasureCount: (j['openMeasureCount'] as num?)?.toInt() ?? 0,
        measures: (j['measures'] as List?)
                ?.whereType<Map>()
                .map((e) => QcRiskMeasure.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        clinicalMeasures: (j['clinicalMeasures'] as List?)
            ?.whereType<Map>()
            .map((e) => QcRiskClinicalMeasure.fromJson(e.cast<String, dynamic>()))
            .toList(),
      );
}

class QcRiskTplItem {
  QcRiskTplItem({
    required this.tplCode,
    this.tplName,
    required this.itemCode,
    required this.itemName,
    this.freq,
    required this.execType,
    required this.oneShot,
    this.alreadyOpen,
    this.blockReason,
    this.hasEvidence,
  });

  final String tplCode;
  final String? tplName;
  final String itemCode;
  final String itemName;
  final String? freq;
  final String execType;
  final bool oneShot;
  final bool? alreadyOpen;
  /// 已开立 / 待办中 / 已达执行上限
  final String? blockReason;
  final bool? hasEvidence;

  bool get blocked {
    final r = (blockReason ?? '').trim();
    if (r.isNotEmpty) return true;
    return alreadyOpen == true;
  }

  String get blockReasonOrDefault {
    final r = (blockReason ?? '').trim();
    if (r.isNotEmpty) return r;
    return alreadyOpen == true ? '已开立' : '';
  }

  factory QcRiskTplItem.fromJson(Map<String, dynamic> j) => QcRiskTplItem(
        tplCode: (j['tplCode'] ?? '').toString(),
        tplName: j['tplName']?.toString(),
        itemCode: (j['itemCode'] ?? '').toString(),
        itemName: (j['itemName'] ?? '').toString(),
        freq: j['freq']?.toString(),
        execType: (j['execType'] ?? '').toString(),
        oneShot: j['oneShot'] == true,
        alreadyOpen: j['alreadyOpen'] as bool?,
        blockReason: j['blockReason']?.toString(),
        hasEvidence: j['hasEvidence'] as bool?,
      );
}

class AppendQcRiskTplMeasureResult {
  AppendQcRiskTplMeasureResult({
    this.measureId,
    required this.mode,
    required this.message,
  });

  final int? measureId;
  final String mode;
  final String message;

  factory AppendQcRiskTplMeasureResult.fromJson(Map<String, dynamic> j) =>
      AppendQcRiskTplMeasureResult(
        measureId: (j['measureId'] as num?)?.toInt(),
        mode: (j['mode'] ?? '').toString(),
        message: (j['message'] ?? '').toString(),
      );
}

