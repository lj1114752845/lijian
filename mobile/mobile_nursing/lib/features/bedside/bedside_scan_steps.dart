import 'package:mobile_nursing/core/models/models.dart';

/// 详情未带 beforeComplete（null/缺字段）时不可静默跳过扫码。
bool bedsideBeforeCompleteMissing(Map<String, dynamic> work) {
  if (!work.containsKey('beforeComplete')) return true;
  return work['beforeComplete'] == null;
}

/// 从作业 beforeComplete（阶段配置）生成扫码步骤；并填充床号/腕带/条码期望值。
/// 返回 null 表示配置缺失（应 toast 后中止）；空列表表示本相无需扫码。
List<TaskScanStep>? bedsideScanStepsFromWork(
  Map<String, dynamic> work, {
  List<BedPatient> patients = const [],
  String? staffEmpNoExpected,
}) {
  if (bedsideBeforeCompleteMissing(work)) return null;
  final raw = work['beforeComplete'];
  if (raw is! List) return null;
  if (raw.isEmpty) return const [];
  final cureNo = '${work['cureNo'] ?? ''}'.trim();
  final barcode = '${work['barcode'] ?? ''}'.trim();
  final bedNo = _bedNoFor(patients, cureNo);
  final out = <TaskScanStep>[];
  for (final e in raw) {
    if (e is! Map) continue;
    final m = e.cast<String, dynamic>();
    final expect = '${m['expect'] ?? ''}'.trim();
    if (expect.isEmpty) continue;
    String? expected;
    if (expect == 'pat.bedNo') {
      expected = bedNo;
    } else if (expect == 'pat.cureNo') {
      expected = cureNo.isEmpty ? null : cureNo;
    } else if (expect == 'plan.barcode') {
      expected = barcode.isEmpty ? null : barcode;
    } else if (expect == 'staff.empNo' || expect == 'task.staffEmpNo') {
      expected = (staffEmpNoExpected ?? '').trim().isEmpty ? null : staffEmpNoExpected!.trim();
    }
    out.add(
      TaskScanStep(
        op: '${m['op'] ?? 'scan'}'.trim().isEmpty ? 'scan' : '${m['op']}'.trim(),
        label: '${m['label'] ?? ''}'.trim().isEmpty ? expect : '${m['label']}'.trim(),
        expect: expect,
        scope: '${m['scope'] ?? 'patient'}'.trim().isEmpty ? 'patient' : '${m['scope']}'.trim(),
        expectedValue: expected,
      ),
    );
  }
  return out;
}

String? _bedNoFor(List<BedPatient> patients, String cureNo) {
  if (cureNo.isEmpty) return null;
  for (final p in patients) {
    if (p.cureNo.trim() == cureNo) {
      final bed = p.bedNo.trim();
      return bed.isEmpty ? null : bed;
    }
  }
  return null;
}

