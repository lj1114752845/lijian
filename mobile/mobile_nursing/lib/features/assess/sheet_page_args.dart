import 'package:flutter/widgets.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/models/models.dart';

/// 任意入口打开同一张文书页。返回 true 表示已写入（评估草稿/归档，或任务归档）。
/// [accessPermission] 与入口模块对齐（评估/记录/任务/床旁/质控），供路由鉴权；后端仍按文书分类二次校验。
Future<bool> openSheetPage(
  BuildContext context, {
  required String sheetCode,
  required String cureNo,
  required String accessPermission,
  String sheetName = '',
  String? recordId,
  String mode = 'new',
  String? nurseTaskId,
  String? bloodBagId,
  String? bloodAction,
  List<Map<String, String>>? bloodProofs,
  Map<String, dynamic>? extraParams,
  bool archiveOnly = false,
  Map<String, dynamic>? sheetConfig,
  Map<String, dynamic>? initialRecord,
  int? adverseActionId,
  int? checkIssueId,
  String? evidenceKey,
  String? submitKind,
  String? wardCode,
  List<Map<String, String>>? proofs,
}) async {
  final saved = await context.push<bool>(
    '/sheet',
    extra: SheetPageArgs(
      sheetCode: sheetCode,
      sheetName: sheetName,
      cureNo: cureNo,
      accessPermission: accessPermission,
      recordId: recordId,
      mode: mode,
      nurseTaskId: nurseTaskId,
      bloodBagId: bloodBagId,
      bloodAction: bloodAction,
      bloodProofs: bloodProofs,
      extraParams: extraParams,
      archiveOnly: archiveOnly,
      sheetConfig: sheetConfig,
      initialRecord: initialRecord,
      adverseActionId: adverseActionId,
      checkIssueId: checkIssueId,
      evidenceKey: evidenceKey,
      submitKind: submitKind,
      wardCode: wardCode,
      proofs: proofs,
    ),
  );
  return saved == true;
}

class SheetPageArgs {
  const SheetPageArgs({
    required this.sheetCode,
    required this.cureNo,
    required this.accessPermission,
    this.sheetName = '',
    this.recordId,
    this.mode = 'new',
    this.nurseTaskId,
    this.bloodBagId,
    this.bloodAction,
    this.bloodProofs,
    this.extraParams,
    this.archiveOnly = false,
    this.sheetConfig,
    this.initialRecord,
    this.adverseActionId,
    this.checkIssueId,
    this.evidenceKey,
    this.submitKind,
    this.wardCode,
    this.proofs,
  });

  final String sheetCode;
  final String sheetName;
  final String cureNo;

  /// 打开本页所需权限码（与侧栏/底栏模块同码）
  final String accessPermission;
  final String? recordId;
  final String mode;
  final String? nurseTaskId;
  final String? bloodBagId;
  final String? bloodAction;
  final List<Map<String, String>>? bloodProofs;
  final Map<String, dynamic>? extraParams;
  final bool archiveOnly;
  final Map<String, dynamic>? sheetConfig;
  final Map<String, dynamic>? initialRecord;
  final int? adverseActionId;
  final int? checkIssueId;
  final String? evidenceKey;
  final String? submitKind;
  final String? wardCode;

  /// 护理挂证 complete 随带的扫码 proofs（扫码页产出）
  final List<Map<String, String>>? proofs;
}

/// 病人上下文注入文书 $Param（PascalCase），与 PC 字段一致。
Map<String, dynamic> sheetPatientParams(
  BedPatient p,
  String userId,
  String userName,
  String wardName,
) {
  final years = _ageYears(p.age);
  return {
    'CureNo': p.cureNo,
    'PatientName': p.name,
    'BedNo': p.bedNo,
    'Gender': _gender(p.gender),
    'AgeText': p.age,
    'AgeYears': years ?? '',
    'Diagnosis': p.diagnosis,
    'AdmitDate': p.admitDate,
    'CareLevel': p.careLevel,
    'CareLevelCode': p.careLevelCode,
    'DeptCode': p.deptCode ?? '',
    'DeptName': p.deptName ?? '',
    'WardId': p.wardId,
    'WardName': wardName,
    'userId': userId,
    'userName': userName,
  };
}

/// 任务 payload（camelCase）→ 文书 $Param（PascalCase）；与 nursing `mergeTaskPayloadParams` 一致。
void mergeSheetTaskParams(Map<String, dynamic> target, Map<String, dynamic>? payload) {
  if (payload == null || payload.isEmpty) return;
  String str(String k) => payload[k]?.toString().trim() ?? '';

  target['HisOrderId'] = str('hisOrderId');
  target['ExecPlanId'] = str('execPlanId');
  target['ItemName'] = str('itemName');
}

/// 无病人上下文时的 $Param：CureNo + 业务入口自定义参数。
Map<String, dynamic> sheetExternalParams(String cureNo, Map<String, dynamic>? extra) {
  final out = <String, dynamic>{};
  if (cureNo.trim().isNotEmpty) out['CureNo'] = cureNo.trim();
  mergeSheetExtraParams(out, extra);
  return out;
}

/// 业务入口注入的自定义 $Param（PascalCase）；空值不覆盖已有病人参数。
void mergeSheetExtraParams(Map<String, dynamic> target, Map<String, dynamic>? extra) {
  if (extra == null || extra.isEmpty) return;
  for (final entry in extra.entries) {
    final key = '${entry.key}'.trim();
    final value = entry.value;
    if (key.isEmpty || value == null) continue;
    if (value.toString().trim().isEmpty) continue;
    target.putIfAbsent(key, () => value);
  }
}

String _gender(String g) {
  if (g == 'male' || g == '男') return '男';
  if (g == 'female' || g == '女') return '女';
  return g;
}

int? _ageYears(String age) {
  final m = RegExp(r'(\d+)').firstMatch(age);
  if (m == null) return null;
  return int.tryParse(m.group(1)!);
}
