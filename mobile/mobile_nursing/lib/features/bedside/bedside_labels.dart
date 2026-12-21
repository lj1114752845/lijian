import '../../core/models/models.dart';

/// 床旁列表：床号+姓名；皆空返回 ''。
String bedsideBedLabel(List<BedPatient> patients, String cureNo) {
  if (cureNo.isEmpty) return '';
  for (final p in patients) {
    if (p.cureNo.trim() == cureNo) {
      final bed = p.bedNo.trim();
      final name = p.name.trim();
      if (bed.isEmpty && name.isEmpty) return '';
      if (bed.isEmpty) return name;
      if (name.isEmpty) return '$bed床';
      return '$bed床 $name';
    }
  }
  return '';
}

/// 扫码页摘要：床号姓名 · 作业标题 · 条码（有则拼）。
String bedsideWorkScanSummary(
  Map<String, dynamic> work, {
  List<BedPatient> patients = const [],
  String? fallbackTitle,
}) {
  final cureNo = '${work['cureNo'] ?? ''}'.trim();
  final bed = bedsideBedLabel(patients, cureNo);
  final title = '${work['title'] ?? ''}'.trim();
  final barcode = '${work['barcode'] ?? ''}'.trim();
  final parts = <String>[
    if (bed.isNotEmpty) bed else if (cureNo.isNotEmpty) cureNo,
    if (title.isNotEmpty)
      title
    else if ((fallbackTitle ?? '').trim().isNotEmpty)
      fallbackTitle!.trim(),
    if (barcode.isNotEmpty) barcode,
  ];
  return parts.join(' · ');
}

/// 床旁作业状态码，与后端 `WorkStatus` 一致：
/// -1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废。
/// 状态只回答「有没有结论」：进度看 currentAction，输注在途看 payload.infusionPhase。
int? bedsideStatusCode(Object? raw) {
  if (raw is int) return raw;
  if (raw is num) return raw.toInt();
  final s = '${raw ?? ''}'.trim();
  if (s.isEmpty) return null;
  return int.tryParse(s);
}

/// 列表桶：只认「有没有终态」，不按作业类型拼状态集合。
String? bedsideStatusBucket(Object? status) {
  final code = bedsideStatusCode(status);
  switch (code) {
    case 1:
      return 'done';
    case 2:
    case 3:
    case 4:
      return 'cancelled';
    case -1:
      return 'pending';
    default:
      return null;
  }
}

bool bedsideIsPending(Object? status) => bedsideStatusBucket(status) == 'pending';

bool bedsideIsCancelled(Object? status) => bedsideStatusBucket(status) == 'cancelled';

/// 状态文案；未完成时若有输液阶段（payload.infusionPhase）可区分待开始/输注中/已结束。
String bedsideWorkStatusLabel(Object? status, {Map<String, dynamic>? work}) {
  switch (bedsideStatusCode(status)) {
    case -1:
      final payload = work?['payload'];
      final phase = payload is Map ? '${payload['infusionPhase'] ?? ''}'.trim().toUpperCase() : '';
      if (phase == 'INFUSING') return '输注中';
      if (phase == 'ENDED') return '已结束';
      return '待开始';
    case 1:
      return '已执行';
    case 2:
      return '已取消';
    case 3:
      return '执行中作废';
    case 4:
      return '已执行作废';
    default:
      return '—';
  }
}

/// 逾期文案：仅未完成（status=-1）且 dueTime 已过才算；否则返回 ''。
/// 逾期不改后端状态，由前端按 dueTime 实时算，刷新列表即更新。
String bedsideOverdueLabel(Map<String, dynamic> work) {
  if (!bedsideIsPending(work['status'])) return '';
  final raw = '${work['dueTime'] ?? work['planTime'] ?? ''}'.trim();
  if (raw.isEmpty) return '';
  final due = DateTime.tryParse(raw)?.toLocal();
  if (due == null) return '';
  final minutes = DateTime.now().difference(due).inMinutes;
  if (minutes < 1) return '';
  if (minutes < 60) return '逾期 $minutes 分';
  final hours = minutes ~/ 60;
  final rest = minutes % 60;
  return rest == 0 ? '逾期 $hours 小时' : '逾期 $hours 小时$rest 分';
}

/// 状态文案 + 逾期后缀。
String bedsideStatusWithOverdue(Map<String, dynamic> work, String label) {
  final overdue = bedsideOverdueLabel(work);
  return overdue.isEmpty ? label : '$label · $overdue';
}
