/// 与后端 RealtimeEventTypes / PC realtime.ts 对齐。
class RealtimeEvent {
  const RealtimeEvent({
    required this.type,
    this.v = 1,
    this.at,
    this.wardCode,
    this.cureNo,
    this.op,
    this.taskId,
    this.status,
    this.bedNo,
    this.patientName,
    this.eventId,
    this.eventNo,
    this.reporterEmpNo,
    this.planId,
    this.planNo,
    this.issueId,
    this.ownerEmpNo,
    this.caseId,
    this.caseNo,
    this.measureId,
    this.periodId,
    this.periodType,
    this.periodKey,
    this.alertCount,
    this.noticeId,
    this.title,
    this.scope,
    this.level,
    this.bizType,
    this.empNos,
    this.actorEmpNo,
  });

  final String type;
  final int v;
  final String? at;
  final String? wardCode;
  final String? cureNo;
  final String? op;
  final String? taskId;
  final int? status;
  final String? bedNo;
  final String? patientName;
  final int? eventId;
  final String? eventNo;
  final String? reporterEmpNo;
  final int? planId;
  final String? planNo;
  final int? issueId;
  final String? ownerEmpNo;
  final int? caseId;
  final String? caseNo;
  final int? measureId;
  final int? periodId;
  final String? periodType;
  final String? periodKey;
  final int? alertCount;
  final int? noticeId;
  final String? title;
  final String? scope;

  /// NORMAL / IMPORTANT（通知级别；IMPORTANT 走强制弹窗，不再出横幅）
  final String? level;
  final String? bizType;
  final List<String>? empNos;
  /// 操作人工号；同账号其它端提示静音用。
  final String? actorEmpNo;

  static const taskChanged = 'TASK_CHANGED';
  static const patientChanged = 'PATIENT_CHANGED';
  static const assessChanged = 'ASSESS_CHANGED';
  static const vitalChanged = 'VITAL_CHANGED';
  static const adverseChanged = 'ADVERSE_CHANGED';
  static const checkChanged = 'CHECK_CHANGED';
  static const riskChanged = 'RISK_CHANGED';
  static const kpiChanged = 'KPI_CHANGED';
  static const handoverChanged = 'HANDOVER_CHANGED';
  static const noticeChanged = 'NOTICE_CHANGED';
  static const heartbeat = 'HEARTBEAT';

  factory RealtimeEvent.fromJson(Map<String, dynamic> j) => RealtimeEvent(
        type: (j['type'] ?? '').toString(),
        v: (j['v'] as num?)?.toInt() ?? 1,
        at: j['at']?.toString(),
        wardCode: j['wardCode']?.toString(),
        cureNo: j['cureNo']?.toString(),
        op: j['op']?.toString(),
        taskId: j['taskId']?.toString(),
        status: (j['status'] as num?)?.toInt(),
        bedNo: j['bedNo']?.toString(),
        patientName: j['patientName']?.toString(),
        eventId: (j['eventId'] as num?)?.toInt(),
        eventNo: j['eventNo']?.toString(),
        reporterEmpNo: j['reporterEmpNo']?.toString(),
        planId: (j['planId'] as num?)?.toInt(),
        planNo: j['planNo']?.toString(),
        issueId: (j['issueId'] as num?)?.toInt(),
        ownerEmpNo: j['ownerEmpNo']?.toString(),
        caseId: (j['caseId'] as num?)?.toInt(),
        caseNo: j['caseNo']?.toString(),
        measureId: (j['measureId'] as num?)?.toInt(),
        periodId: (j['periodId'] as num?)?.toInt(),
        periodType: j['periodType']?.toString(),
        periodKey: j['periodKey']?.toString(),
        alertCount: (j['alertCount'] as num?)?.toInt(),
        noticeId: (j['noticeId'] as num?)?.toInt(),
        title: j['title']?.toString(),
        scope: j['scope']?.toString(),
        level: j['level']?.toString(),
        bizType: j['bizType']?.toString(),
        empNos: (j['empNos'] is List)
            ? (j['empNos'] as List).map((e) => e.toString()).toList()
            : null,
        actorEmpNo: j['actorEmpNo']?.toString(),
      );
}
