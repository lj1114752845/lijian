import 'sheet_models.dart';

class VitalGroup {
  VitalGroup({
    required this.groupId,
    required this.kind,
    required this.recordTime,
    required this.summary,
    this.createName,
    this.latest = false,
    this.hour,
    this.temperature,
    this.pulse,
    this.respiration,
    this.heartRate,
    this.sbp,
    this.dbp,
    this.painScore,
    this.stool,
    this.urineVolumeMl,
    this.weightKg,
    this.heightCm,
    this.drainageMl,
    this.allergyDrugs,
  });

  final String groupId;
  final String kind;
  final String recordTime;
  final String summary;
  final String? createName;
  final bool latest;
  final int? hour;
  final double? temperature;
  final int? pulse;
  final int? respiration;
  final int? heartRate;
  final int? sbp;
  final int? dbp;
  final double? painScore;
  final String? stool;
  final double? urineVolumeMl;
  final double? weightKg;
  final double? heightCm;
  final double? drainageMl;
  final String? allergyDrugs;

  factory VitalGroup.fromJson(Map<String, dynamic> j) => VitalGroup(
        groupId: (j['groupId'] ?? '').toString(),
        kind: (j['kind'] ?? '').toString(),
        recordTime: (j['recordTime'] ?? '').toString(),
        summary: (j['summary'] ?? '').toString(),
        createName: j['createName']?.toString(),
        latest: jsonBool(j['latest']),
        hour: jsonInt(j['hour']),
        temperature: jsonDouble(j['temperature']),
        pulse: jsonInt(j['pulse']),
        respiration: jsonInt(j['respiration']),
        heartRate: jsonInt(j['heartRate']),
        sbp: jsonInt(j['sbp']),
        dbp: jsonInt(j['dbp']),
        painScore: jsonDouble(j['painScore']),
        stool: j['stool']?.toString(),
        urineVolumeMl: jsonDouble(j['urineVolumeMl']),
        weightKg: jsonDouble(j['weightKg']),
        heightCm: jsonDouble(j['heightCm']),
        drainageMl: jsonDouble(j['drainageMl']),
        allergyDrugs: j['allergyDrugs']?.toString(),
      );
}

/// 时点体征配置（lookups/vital-sign-items）：CHART 图内项 / EXTRA 扩充项。
class VitalSignItem {
  VitalSignItem({
    required this.code,
    required this.name,
    required this.kind,
    this.unit,
    this.valueMin,
    this.valueMax,
  });

  final String code;
  final String name;
  final String kind;
  final String? unit;
  final double? valueMin;
  final double? valueMax;

  bool get isChart => kind.toUpperCase() == 'CHART';

  factory VitalSignItem.fromJson(Map<String, dynamic> j) => VitalSignItem(
        code: (j['code'] ?? '').toString().toLowerCase(),
        name: (j['name'] ?? '').toString(),
        kind: (j['kind'] ?? '').toString(),
        unit: j['unit']?.toString(),
        valueMin: jsonDouble(j['valueMin']),
        valueMax: jsonDouble(j['valueMax']),
      );
}

/// 日项目配置（lookups/vital-day-items）。
class VitalDayItem {
  VitalDayItem({
    required this.code,
    required this.name,
    this.widget,
    this.valueMin,
    this.valueMax,
  });

  final String code;
  final String name;
  final String? widget;
  final double? valueMin;
  final double? valueMax;

  factory VitalDayItem.fromJson(Map<String, dynamic> j) => VitalDayItem(
        code: (j['code'] ?? '').toString().toLowerCase(),
        name: (j['name'] ?? '').toString(),
        widget: j['widget']?.toString(),
        valueMin: jsonDouble(j['valueMin']),
        valueMax: jsonDouble(j['valueMax']),
      );
}

class TempSheetDay {
  TempSheetDay({
    required this.date,
    this.hospitalDay,
    this.postOpDay,
    this.stool,
    this.urineVolumeMl,
    this.weightKg,
    this.heightCm,
    this.intakeMl,
    this.outputMl,
    this.drainageMl,
    this.allergyDrugs,
  });

  final String date;
  final int? hospitalDay;
  final int? postOpDay;
  final String? stool;
  final double? urineVolumeMl;
  final double? weightKg;
  final double? heightCm;
  final double? intakeMl;
  final double? outputMl;
  final double? drainageMl;
  final String? allergyDrugs;

  factory TempSheetDay.fromJson(Map<String, dynamic> j) => TempSheetDay(
        date: (j['date'] ?? '').toString(),
        hospitalDay: jsonInt(j['hospitalDay']),
        postOpDay: jsonInt(j['postOpDay']),
        stool: j['stool']?.toString(),
        urineVolumeMl: jsonDouble(j['urineVolumeMl']),
        weightKg: jsonDouble(j['weightKg']),
        heightCm: jsonDouble(j['heightCm']),
        intakeMl: jsonDouble(j['intakeMl']),
        outputMl: jsonDouble(j['outputMl']),
        drainageMl: jsonDouble(j['drainageMl']),
        allergyDrugs: j['allergyDrugs']?.toString(),
      );
}

/// 出入量文书合计行（`/vitals/io-from-sheet`）
class VitalIoLine {
  VitalIoLine({
    required this.recordId,
    required this.sheetCode,
    required this.status,
    this.bizTime,
    this.createName,
    this.intakeMl,
    this.outputMl,
    this.urineMl,
    this.stool,
    this.drainageMl,
    this.defaultSelected = true,
  });

  final String recordId;
  final String sheetCode;
  final int status;
  final String? bizTime;
  final String? createName;
  final double? intakeMl;
  final double? outputMl;
  final double? urineMl;
  final String? stool;
  final double? drainageMl;
  final bool defaultSelected;

  factory VitalIoLine.fromJson(Map<String, dynamic> j) => VitalIoLine(
        recordId: (j['recordId'] ?? '').toString(),
        sheetCode: (j['sheetCode'] ?? '').toString(),
        status: jsonInt(j['status']) ?? 0,
        bizTime: j['bizTime']?.toString(),
        createName: j['createName']?.toString(),
        intakeMl: jsonDouble(j['intakeMl']),
        outputMl: jsonDouble(j['outputMl']),
        urineMl: jsonDouble(j['urineMl']),
        stool: j['stool']?.toString(),
        drainageMl: jsonDouble(j['drainageMl']),
        defaultSelected: j['defaultSelected'] != false,
      );
}

class VitalIoList {
  VitalIoList({
    required this.sheetCode,
    required this.from,
    required this.to,
    required this.lines,
  });

  final String sheetCode;
  final String from;
  final String to;
  final List<VitalIoLine> lines;

  factory VitalIoList.fromJson(Map<String, dynamic> j) => VitalIoList(
        sheetCode: (j['sheetCode'] ?? '').toString(),
        from: (j['from'] ?? '').toString(),
        to: (j['to'] ?? '').toString(),
        lines: (j['lines'] as List?)
                ?.whereType<Map>()
                .map((e) => VitalIoLine.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
      );
}

/// 归档后可选护理措施提示（与 PC `CareMeasurePrompt` 同源）
class TempSheetWeek {
  TempSheetWeek({
    required this.days,
    required this.weekStart,
    this.admitDate = '',
    this.editWindowHours = 12,
    this.editNotBefore = '',
    this.bpHours = const [2, 6, 10, 14, 18, 22],
  });

  final List<TempSheetDay> days;
  final String weekStart;
  final String admitDate;
  final int editWindowHours;
  final String editNotBefore;
  final List<int> bpHours;

  factory TempSheetWeek.fromJson(Map<String, dynamic> j) => TempSheetWeek(
        days: (j['days'] as List?)
                ?.whereType<Map>()
                .map((e) => TempSheetDay.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        weekStart: (j['weekStart'] ?? '').toString(),
        admitDate: (j['admitDate'] ?? '').toString(),
        editWindowHours: jsonInt(j['editWindowHours']) ?? 12,
        editNotBefore: (j['editNotBefore'] ?? '').toString(),
        bpHours: (j['bpHours'] as List?)?.map((e) => jsonInt(e) ?? 0).where((e) => e > 0).toList() ??
            const [2, 6, 10, 14, 18, 22],
      );
}



