// KPI + lookup models (from qc_models).
class QcKpiIndicator {
  QcKpiIndicator({
    required this.code,
    required this.label,
    required this.unit,
    required this.unitLabel,
    required this.formulaNote,
    this.multiplier,
    this.rateScale,
    this.direction,
    this.enabled,
    this.sortOrder,
    this.calcProc,
    this.formulaRev,
  });

  final String code;
  final String label;
  final String unit;
  final String unitLabel;
  final String formulaNote;
  final num? multiplier;
  final num? rateScale;
  final String? direction;
  final bool? enabled;
  final int? sortOrder;
  final String? calcProc;
  final int? formulaRev;

  factory QcKpiIndicator.fromJson(Map<String, dynamic> j) => QcKpiIndicator(
        code: (j['code'] ?? '').toString(),
        label: (j['label'] ?? '').toString(),
        unit: (j['unit'] ?? '').toString(),
        unitLabel: (j['unitLabel'] ?? '').toString(),
        formulaNote: (j['formulaNote'] ?? '').toString(),
        multiplier: j['multiplier'] as num?,
        rateScale: j['rateScale'] as num?,
        direction: j['direction']?.toString(),
        enabled: j['enabled'] as bool?,
        sortOrder: (j['sortOrder'] as num?)?.toInt(),
        calcProc: j['calcProc']?.toString(),
        formulaRev: (j['formulaRev'] as num?)?.toInt(),
      );
}

class QcKpiValue {
  QcKpiValue({
    required this.id,
    required this.periodId,
    required this.indicatorCode,
    required this.indicatorName,
    required this.numerator,
    required this.denominator,
    this.rate,
    required this.unit,
    required this.unitLabel,
    required this.source,
    required this.sourceLabel,
    this.autoNumerator,
    this.autoDenominator,
    this.targetValue,
    required this.alert,
    this.calcStatus,
    this.errorMessage,
    this.note,
  });

  final int id;
  final int periodId;
  final String indicatorCode;
  final String indicatorName;
  final num numerator;
  final num denominator;
  final num? rate;
  final String unit;
  final String unitLabel;
  final String source;
  final String sourceLabel;
  final num? autoNumerator;
  final num? autoDenominator;
  final num? targetValue;
  final bool alert;
  final String? calcStatus;
  final String? errorMessage;
  final String? note;

  factory QcKpiValue.fromJson(Map<String, dynamic> j) => QcKpiValue(
        id: (j['id'] as num).toInt(),
        periodId: (j['periodId'] as num).toInt(),
        indicatorCode: (j['indicatorCode'] ?? '').toString(),
        indicatorName: (j['indicatorName'] ?? '').toString(),
        numerator: (j['numerator'] as num?) ?? 0,
        denominator: (j['denominator'] as num?) ?? 0,
        rate: j['rate'] as num?,
        unit: (j['unit'] ?? '').toString(),
        unitLabel: (j['unitLabel'] ?? '').toString(),
        source: (j['source'] ?? '').toString(),
        sourceLabel: (j['sourceLabel'] ?? '').toString(),
        autoNumerator: j['autoNumerator'] as num?,
        autoDenominator: j['autoDenominator'] as num?,
        targetValue: j['targetValue'] as num?,
        alert: j['alert'] == true,
        calcStatus: j['calcStatus']?.toString(),
        errorMessage: j['errorMessage']?.toString(),
        note: j['note']?.toString(),
      );
}

class QcKpiPeriod {
  QcKpiPeriod({
    required this.id,
    required this.periodType,
    required this.periodTypeLabel,
    required this.periodKey,
    required this.rangeFrom,
    required this.rangeTo,
    required this.wardCode,
    this.wardName,
    required this.status,
    required this.statusLabel,
    required this.indicatorCodes,
    this.remark,
    this.confirmedAt,
    this.confirmedBy,
    this.confirmedName,
    this.createTime,
    required this.alertCount,
    required this.valueCount,
    required this.values,
  });

  final int id;
  final String periodType;
  final String periodTypeLabel;
  final String periodKey;
  final String rangeFrom;
  final String rangeTo;
  final String wardCode;
  final String? wardName;
  final String status;
  final String statusLabel;
  final List<String> indicatorCodes;
  final String? remark;
  final String? confirmedAt;
  final String? confirmedBy;
  final String? confirmedName;
  final String? createTime;
  final int alertCount;
  /// 列表接口不带 values 时仍有值；详情以 values.length 为准时可回退。
  final int valueCount;
  final List<QcKpiValue> values;

  String get periodTitle =>
      '${periodTypeLabel.isNotEmpty ? periodTypeLabel : periodType} $periodKey';

  factory QcKpiPeriod.fromJson(Map<String, dynamic> j) {
    final values = (j['values'] as List?)
            ?.whereType<Map>()
            .map((e) => QcKpiValue.fromJson(e.cast<String, dynamic>()))
            .toList() ??
        const <QcKpiValue>[];
    final rawCount = (j['valueCount'] as num?)?.toInt();
    final codes = (j['indicatorCodes'] as List?)
            ?.map((e) => e.toString())
            .where((e) => e.isNotEmpty)
            .toList() ??
        const <String>[];
    return QcKpiPeriod(
      id: (j['id'] as num).toInt(),
      periodType: (j['periodType'] ?? 'MONTH').toString(),
      periodTypeLabel: (j['periodTypeLabel'] ?? '').toString(),
      periodKey: (j['periodKey'] ?? '').toString(),
      rangeFrom: (j['rangeFrom'] ?? '').toString(),
      rangeTo: (j['rangeTo'] ?? '').toString(),
      wardCode: (j['wardCode'] ?? '').toString(),
      wardName: j['wardName']?.toString(),
      status: (j['status'] ?? '').toString(),
      statusLabel: (j['statusLabel'] ?? '').toString(),
      indicatorCodes: codes,
      remark: j['remark']?.toString(),
      confirmedAt: j['confirmedAt']?.toString(),
      confirmedBy: j['confirmedBy']?.toString(),
      confirmedName: j['confirmedName']?.toString(),
      createTime: j['createTime']?.toString(),
      alertCount: (j['alertCount'] as num?)?.toInt() ?? 0,
      valueCount: rawCount ?? values.length,
      values: values,
    );
  }
}

class QcKpiTarget {
  QcKpiTarget({
    required this.id,
    required this.indicatorCode,
    this.indicatorName,
    this.wardCode,
    required this.targetValue,
    required this.enabled,
    this.remark,
  });

  final int id;
  final String indicatorCode;
  final String? indicatorName;
  final String? wardCode;
  final num targetValue;
  final bool enabled;
  final String? remark;

  factory QcKpiTarget.fromJson(Map<String, dynamic> j) => QcKpiTarget(
        id: (j['id'] as num).toInt(),
        indicatorCode: (j['indicatorCode'] ?? '').toString(),
        indicatorName: j['indicatorName']?.toString(),
        wardCode: j['wardCode']?.toString(),
        targetValue: (j['targetValue'] as num?) ?? 0,
        enabled: j['enabled'] == true,
        remark: j['remark']?.toString(),
      );
}

// —— Lookups ——

class QcDeptLookup {
  QcDeptLookup({
    required this.id,
    required this.code,
    required this.name,
    required this.type,
    this.parentId,
  });

  final int id;
  final String code;
  final String name;
  final String type;
  final int? parentId;

  factory QcDeptLookup.fromJson(Map<String, dynamic> j) => QcDeptLookup(
        id: (j['id'] as num).toInt(),
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        type: (j['type'] ?? '').toString(),
        parentId: (j['parentId'] as num?)?.toInt(),
      );
}

class QcUserLookup {
  QcUserLookup({
    required this.id,
    required this.empNo,
    required this.name,
    this.defaultDeptId,
    this.roles = const [],
    this.roleCodes = const [],
  });

  final int id;
  final String empNo;
  final String name;
  final int? defaultDeptId;
  /// 启用角色名称（与 [roleCodes] 一一对应）
  final List<String> roles;
  /// 启用角色编码（筛选用）
  final List<String> roleCodes;

  factory QcUserLookup.fromJson(Map<String, dynamic> j) => QcUserLookup(
        id: (j['id'] as num).toInt(),
        empNo: (j['empNo'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        defaultDeptId: (j['defaultDeptId'] as num?)?.toInt(),
        roles: (j['roles'] as List?)?.map((e) => e.toString()).toList() ?? const [],
        roleCodes:
            (j['roleCodes'] as List?)?.map((e) => e.toString()).toList() ?? const [],
      );
}

class QcMetadataLookup {
  QcMetadataLookup({
    required this.id,
    required this.category,
    required this.code,
    required this.name,
    this.sortOrder,
  });

  final int id;
  final String category;
  final String code;
  final String name;
  final int? sortOrder;

  factory QcMetadataLookup.fromJson(Map<String, dynamic> j) => QcMetadataLookup(
        id: (j['id'] as num).toInt(),
        category: (j['category'] ?? '').toString(),
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        sortOrder: (j['sortOrder'] as num?)?.toInt(),
      );
}

class QcSheetLookup {
  QcSheetLookup({
    required this.code,
    required this.version,
    required this.name,
    this.category,
  });

  final String code;
  final int version;
  final String name;
  final String? category;

  factory QcSheetLookup.fromJson(Map<String, dynamic> j) => QcSheetLookup(
        code: (j['code'] ?? '').toString(),
        version: (j['version'] as num?)?.toInt() ?? 0,
        name: (j['name'] ?? '').toString(),
        category: j['category']?.toString(),
      );
}
