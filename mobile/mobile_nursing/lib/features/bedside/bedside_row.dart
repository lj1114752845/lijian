import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/skin/skin_phase.dart';

/// 床旁执行统一列表类别（UI 筛选用，与后端无关）。
enum BedsideCategory {
  med,
  infusion,
  skin,
  specimen,
  careOp,
  careOpScan,
}

extension BedsideCategoryX on BedsideCategory {
  String get label => switch (this) {
        BedsideCategory.med => '用药',
        BedsideCategory.infusion => '输液',
        BedsideCategory.skin => '皮试',
        BedsideCategory.specimen => '标本采集',
        BedsideCategory.careOp => '护理治疗',
        BedsideCategory.careOpScan => '护理治疗·器具',
      };

  int get sortOrder => switch (this) {
        BedsideCategory.med => 1,
        BedsideCategory.infusion => 2,
        BedsideCategory.skin => 3,
        BedsideCategory.specimen => 4,
        BedsideCategory.careOp => 5,
        BedsideCategory.careOpScan => 6,
      };
}

class BedsideRow {
  const BedsideRow({
    required this.category,
    required this.id,
    required this.title,
    required this.statusLabel,
    required this.actionLabel,
    required this.canAct,
    required this.cureNo,
    required this.bedNo,
    required this.raw,
  });

  final BedsideCategory category;
  final String id;
  final String title;
  final String statusLabel;
  final String actionLabel;
  final bool canAct;
  final String cureNo;
  final String bedNo;
  final Map<String, dynamic> raw;
}

BedsideCategory? bedsideCategoryOfCode(String raw) {
  switch (raw.trim().toUpperCase()) {
    case 'MED_ORAL':
    case 'MED_INJECT':
      return BedsideCategory.med;
    case 'INFUSION':
      return BedsideCategory.infusion;
    case 'SKIN':
      return BedsideCategory.skin;
    case 'SPECIMEN':
      return BedsideCategory.specimen;
    case 'CARE_OP':
      return BedsideCategory.careOp;
    case 'CARE_OP_SCAN':
      return BedsideCategory.careOpScan;
    default:
      return null;
  }
}

String bedsideBedNo(List<BedPatient> patients, String cureNo) {
  if (cureNo.isEmpty) return '';
  for (final p in patients) {
    if (p.cureNo.trim() == cureNo) return p.bedNo.trim();
  }
  return '';
}

String bedsideMedCategoryLabel(String category) {
  switch (category.trim().toUpperCase()) {
    case 'MED_ORAL':
      return '口服';
    case 'MED_INJECT':
      return '注射';
    default:
      return category.isEmpty ? '—' : category;
  }
}

/// 扫码匹配成功后拼列表行（执行前确认用）。
BedsideRow buildMatchedBedsideRow({
  required Map<String, dynamic> detail,
  required BedsideCategory category,
  required String fallbackCureNo,
  required List<BedPatient> patients,
  required String scannedBarcode,
}) {
  final status = detail['status'];
  final cureNo = '${detail['cureNo'] ?? fallbackCureNo}'.trim();
  final titleFallback = '${detail['title'] ?? ''}'.trim();
  final String title;
  final String statusLabel;
  final String actionLabel;
  switch (category) {
    case BedsideCategory.med:
      title = titleFallback.isEmpty ? '用药' : titleFallback;
      statusLabel = bedsideMedCategoryLabel('${detail['category'] ?? ''}');
      actionLabel = '执行';
    case BedsideCategory.infusion:
      title = titleFallback.isEmpty ? '输液' : titleFallback;
      statusLabel = bedsideWorkStatusLabel(status, work: detail);
      actionLabel = '执行';
    case BedsideCategory.skin:
      title = titleFallback.isEmpty ? '皮试' : titleFallback;
      statusLabel = currentActionLabelOf(detail);
      final actionName = '${detail['nextActionName'] ?? ''}'.trim();
      actionLabel = actionName.isEmpty ? '执行' : actionName;
    case BedsideCategory.specimen:
      title = titleFallback.isEmpty ? '标本采集' : titleFallback;
      statusLabel = '待采集';
      actionLabel = '执行';
    case BedsideCategory.careOp:
    case BedsideCategory.careOpScan:
      title = titleFallback.isEmpty ? '护理治疗' : titleFallback;
      statusLabel = '待执行';
      actionLabel = '执行';
  }
  return BedsideRow(
    category: category,
    id: '${detail['id'] ?? ''}'.trim(),
    title: title,
    statusLabel: statusLabel,
    actionLabel: actionLabel,
    canAct: true,
    cureNo: cureNo,
    bedNo: bedsideBedNo(patients, cureNo),
    raw: {
      ...detail,
      if (scannedBarcode.isNotEmpty) '_matchedBarcode': scannedBarcode,
    },
  );
}
