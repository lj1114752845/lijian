/// 危急值（唯一数据源 lmn_critical_value；HIS 入站 / 弹窗签收 / 检查检验记录共用）。
class CriticalValue {
  const CriticalValue({
    required this.id,
    required this.criticalId,
    required this.kind,
    required this.status,
    required this.cureNo,
    required this.patientId,
    this.visitId,
    this.wardCode,
    this.bedNo,
    this.patientName,
    this.dutyNurseEmpNo,
    this.itemCode,
    this.itemName,
    this.resultValue,
    this.resultUnit,
    this.criticalLevel,
    this.applyNo,
    this.notifyRemark,
    this.reportTime,
    this.dueTime,
    this.signOffAt,
    this.signOffBy,
    this.signOffName,
    this.responseMinutes,
    this.overdue = false,
  });

  final String id;

  /// HIS 危急值唯一号（幂等键）
  final String criticalId;

  /// LAB=检验 / EXAM=检查
  final String kind;

  /// -1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废
  final int status;
  final String cureNo;
  final String patientId;
  final String? visitId;
  final String? wardCode;
  final String? bedNo;
  final String? patientName;

  /// 责护工号（弹窗归属：责护本人优先，无责护兜底病区全员）
  final String? dutyNurseEmpNo;
  final String? itemCode;
  final String? itemName;
  final String? resultValue;
  final String? resultUnit;
  final String? criticalLevel;
  final String? applyNo;
  final String? notifyRemark;
  final String? reportTime;
  final String? dueTime;
  final String? signOffAt;
  final String? signOffBy;
  final String? signOffName;

  /// 报告到签收的分钟数；未签收为 null
  final int? responseMinutes;
  final bool overdue;

  factory CriticalValue.fromJson(Map<String, dynamic> j) => CriticalValue(
        id: (j['id'] ?? '').toString(),
        criticalId: (j['criticalId'] ?? '').toString(),
        kind: (j['kind'] ?? 'LAB').toString(),
        status: (j['status'] as num?)?.toInt() ?? 0,
        cureNo: (j['cureNo'] ?? '').toString(),
        patientId: (j['patientId'] ?? '').toString(),
        visitId: j['visitId']?.toString(),
        wardCode: j['wardCode']?.toString(),
        bedNo: j['bedNo']?.toString(),
        patientName: j['patientName']?.toString(),
        dutyNurseEmpNo: j['dutyNurseEmpNo']?.toString(),
        itemCode: j['itemCode']?.toString(),
        itemName: j['itemName']?.toString(),
        resultValue: j['resultValue']?.toString(),
        resultUnit: j['resultUnit']?.toString(),
        criticalLevel: j['criticalLevel']?.toString(),
        applyNo: j['applyNo']?.toString(),
        notifyRemark: j['notifyRemark']?.toString(),
        reportTime: j['reportTime']?.toString(),
        dueTime: j['dueTime']?.toString(),
        signOffAt: j['signOffAt']?.toString(),
        signOffBy: j['signOffBy']?.toString(),
        signOffName: j['signOffName']?.toString(),
        responseMinutes: (j['responseMinutes'] as num?)?.toInt(),
        overdue: j['overdue'] == true,
      );
}
