class CareMeasureItem {
  CareMeasureItem({
    required this.itemCode,
    required this.itemName,
    this.freq,
    this.execType,
    required this.execLimit,
    required this.exists,
    required this.executed,
    this.active = false,
    this.activeFreq,
    this.activeExecLimit,
  });

  final String itemCode;
  final String itemName;
  final String? freq;
  final String? execType;
  final int? execLimit;
  final bool exists;
  final bool executed;
  final bool active;
  final String? activeFreq;
  final int? activeExecLimit;

  bool get isPatrol =>
      ((execType ?? 'patrol').trim().toLowerCase()) == 'patrol';

  bool get isInterval =>
      isPatrol && (freq ?? 'ST').trim().toUpperCase() != 'ST';

  factory CareMeasureItem.fromJson(Map<String, dynamic> j) => CareMeasureItem(
    itemCode: (j['itemCode'] ?? '').toString(),
    itemName: (j['itemName'] ?? '').toString(),
    freq: j['freq']?.toString(),
    execType: j['execType']?.toString(),
    execLimit: j['execLimit'] as int?,
    exists: j['exists'] == true,
    executed: j['executed'] == true,
    active: j['active'] == true,
    activeFreq: j['activeFreq']?.toString(),
    activeExecLimit: j['activeExecLimit'] as int?,
  );
}

class CareMeasurePrompt {
  CareMeasurePrompt({
    required this.ruleCode,
    required this.tplCode,
    required this.tplName,
    this.reason,
    required this.items,
  });

  final String ruleCode;
  final String tplCode;
  final String tplName;
  final String? reason;
  final List<CareMeasureItem> items;

  factory CareMeasurePrompt.fromJson(Map<String, dynamic> j) =>
      CareMeasurePrompt(
        ruleCode: (j['ruleCode'] ?? '').toString(),
        tplCode: (j['tplCode'] ?? '').toString(),
        tplName: (j['tplName'] ?? '').toString(),
        reason: j['reason']?.toString(),
        items:
            (j['items'] as List?)
                ?.whereType<Map>()
                .map((e) => CareMeasureItem.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
      );
}
