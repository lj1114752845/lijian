class SheetLookup {
  SheetLookup({
    required this.code,
    required this.name,
    this.category,
  });

  final String code;
  final String name;
  final String? category;

  factory SheetLookup.fromJson(Map<String, dynamic> j) => SheetLookup(
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        category: j['category']?.toString(),
      );
}

class MetadataLookup {
  MetadataLookup({
    required this.id,
    required this.category,
    required this.code,
    required this.name,
    required this.sortOrder,
    this.reserved1,
    this.reserved2,
  });

  final int id;
  final String category;
  final String code;
  final String name;
  final int sortOrder;
  final String? reserved1;
  final String? reserved2;

  factory MetadataLookup.fromJson(Map<String, dynamic> j) => MetadataLookup(
        id: (j['id'] as num?)?.toInt() ?? 0,
        category: (j['category'] ?? '').toString(),
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        sortOrder: (j['sortOrder'] as num?)?.toInt() ?? 0,
        reserved1: j['reserved1']?.toString(),
        reserved2: j['reserved2']?.toString(),
      );
}

class SheetAssessmentSummary {
  SheetAssessmentSummary({
    required this.id,
    required this.sheetCode,
    required this.patientId,
    required this.cureNo,
    required this.score,
    required this.status,
    this.sheetName,
    this.recordTime,
    this.submitTime,
    this.createName,
  });

  final String id;
  final String sheetCode;
  final String? sheetName;
  final String patientId;
  final String cureNo;
  final double score;
  final int status;
  final String? recordTime;
  final String? submitTime;
  final String? createName;

  bool get isDraft => status == 1;

  factory SheetAssessmentSummary.fromJson(Map<String, dynamic> j) => SheetAssessmentSummary(
        id: (j['id'] ?? '').toString(),
        sheetCode: (j['sheetCode'] ?? '').toString(),
        sheetName: j['sheetName']?.toString(),
        patientId: (j['patientId'] ?? '').toString(),
        cureNo: (j['cureNo'] ?? '').toString(),
        score: (j['score'] as num?)?.toDouble() ?? 0,
        status: (j['status'] as num?)?.toInt() ?? 0,
        recordTime: j['recordTime']?.toString(),
        submitTime: j['submitTime']?.toString(),
        createName: j['createName']?.toString(),
      );
}

/// 打开回显（含明细）；列表摘要行用 details 拼预览。
class SheetAssessmentDetail {
  SheetAssessmentDetail({
    required this.id,
    required this.sheetCode,
    required this.status,
    this.sheetName,
    this.recordTime,
    this.submitTime,
    this.createName,
    this.details = const {},
  });

  final String id;
  final String sheetCode;
  final String? sheetName;
  final int status;
  final String? recordTime;
  final String? submitTime;
  final String? createName;
  final Map<String, String> details;

  bool get isDraft => status == 1;

  factory SheetAssessmentDetail.fromJson(Map<String, dynamic> j) {
    final raw = j['details'];
    final details = <String, String>{};
    if (raw is Map) {
      for (final e in raw.entries) {
        final cell = e.value;
        if (cell is! Map) continue;
        final text = (cell['text'] ?? '').toString().trim();
        if (text.isEmpty) continue;
        details[e.key.toString()] = text;
      }
    }
    return SheetAssessmentDetail(
      id: (j['id'] ?? '').toString(),
      sheetCode: (j['sheetCode'] ?? '').toString(),
      sheetName: j['sheetName']?.toString(),
      status: (j['status'] as num?)?.toInt() ?? 0,
      recordTime: j['recordTime']?.toString(),
      submitTime: j['submitTime']?.toString(),
      createName: j['createName']?.toString(),
      details: details,
    );
  }
}

int? jsonInt(dynamic v) {
  if (v == null) return null;
  if (v is num) return v.toInt();
  return int.tryParse(v.toString());
}

double? jsonDouble(dynamic v) {
  if (v == null) return null;
  if (v is num) return v.toDouble();
  return double.tryParse(v.toString());
}

bool jsonBool(dynamic v) {
  if (v is bool) return v;
  if (v is num) return v != 0;
  final s = (v ?? '').toString().toLowerCase();
  return s == 'true' || s == '1';
}




