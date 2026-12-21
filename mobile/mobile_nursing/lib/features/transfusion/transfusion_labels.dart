import 'dart:ui';

import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/core/theme/skins.dart';

/// 输血病例状态（lmn_blood_transfusion.status）。
String transfusionCaseStatusLabel(String? status) {
  switch ((status ?? '').trim().toUpperCase()) {
    case 'ISSUED':
      return '已发血';
    case 'RECEIVED':
      return '已核收';
    case 'INFUSING':
      return '输注中';
    case 'ENDED':
      return '已结束';
    case 'COMPLETED':
      return '已完成';
    case 'REACTION':
      return '输血反应';
    case 'CANCELLED':
      return '已取消';
    case 'VOIDED':
      return '执行中作废';
    default:
      final raw = (status ?? '').trim();
      return raw.isEmpty ? '—' : raw;
  }
}

/// 血袋结论码：-1 未走完 / 1 已完成 / 2 未执行取消 / 3 执行中作废。
int? transfusionBagStatusCode(Object? raw) {
  if (raw is int) return raw;
  if (raw is num) return raw.toInt();
  final s = '${raw ?? ''}'.trim();
  if (s.isEmpty) return null;
  return int.tryParse(s);
}

/// 血袋环节（后端按 receivedAt/startedAt/endedAt/returnedAt 推导）。
String? transfusionBagStage(Map<String, dynamic> bag) {
  final stage = '${bag['stage'] ?? ''}'.trim().toUpperCase();
  return stage.isEmpty ? null : stage;
}

/// 血袋状态文案：有结论先说结论，否则说走到哪一环节。
String transfusionBagStatusLabel(Map<String, dynamic> bag) {
  final code = transfusionBagStatusCode(bag['status']);
  if (code != null && code != WorkStatus.pending) {
    switch (code) {
      case WorkStatus.done:
        return '已完成';
      case WorkStatus.cancelled:
        return '已取消';
      case WorkStatus.voided:
        return '执行中作废';
      case WorkStatus.doneCancelled:
        return '已执行作废';
      default:
        return '—';
    }
  }
  switch (transfusionBagStage(bag)) {
    case 'ISSUED':
      return '已发血';
    case 'RECEIVED':
      return '已核收';
    case 'STARTED':
      return '输注中';
    case 'ENDED':
      return '已结束';
    case 'RETURNED':
      return '已回收';
    default:
      return '—';
  }
}

/// 血袋状态强调色（列表与详情共用）。
Color transfusionBagStatusColor(
  Map<String, dynamic> bag,
  AppSkin skin, {
  Color? fallback,
}) {
  final code = transfusionBagStatusCode(bag['status']);
  if (code == WorkStatus.cancelled || code == WorkStatus.voided || code == WorkStatus.doneCancelled) {
    return Color(skin.error);
  }
  if (code == WorkStatus.done) return Color(skin.success);
  switch (transfusionBagStage(bag)) {
    case 'ISSUED':
      return Color(skin.info);
    case 'RECEIVED':
      return Color(skin.info);
    case 'STARTED':
      return Color(skin.warning);
    case 'ENDED':
      return Color(skin.success);
    default:
      return fallback ?? Color(skin.textMuted);
  }
}

/// 输血核对结论码：-1 待核对 / 1 已核对 / 5 未通过（可重做）/ 2 已取消。
int? transfusionCheckStatusCode(Object? raw) => transfusionBagStatusCode(raw);

bool transfusionCheckIsOpen(Object? raw) => transfusionCheckStatusCode(raw) == WorkStatus.pending;

String transfusionCheckStatusLabel(Object? raw) {
  switch (transfusionCheckStatusCode(raw)) {
    case WorkStatus.pending:
      return '待核对';
    case WorkStatus.done:
      return '已完成';
    case WorkStatus.skipped:
      return '未通过';
    case WorkStatus.cancelled:
      return '已取消';
    default:
      return '—';
  }
}

/// 后端 [BloodBagVo.nextAction]（内部步骤码）对应的按钮文案。
/// [fallback] 用于流程自定义动作（如新增文书节点），取后端 nextActionName。
String transfusionActionLabel(String? action, {int? intervalMinutes, String? fallback}) {
  final minutes = intervalMinutes != null && intervalMinutes > 0 ? intervalMinutes : 15;
  switch ((action ?? '').trim().toUpperCase()) {
    case 'RECEIVE':
      return '核收';
    case 'START':
      return '开始';
    case 'OBSERVE':
      return '$minutes分观察';
    case 'END':
      return '结束';
    case 'POST_OBSERVE':
      return '结束$minutes分';
    case 'RECYCLE':
      return '回收';
    case 'RECORD':
      return '输血记录';
    case 'PRE_ASSESS':
      return '输血前评估';
    case 'VITAL':
      return '输血中体征';
    case 'POST_ASSESS':
      return '输血后评估';
    default:
      final label = (fallback ?? '').trim();
      final base = label.isEmpty ? (action ?? '').trim() : label;
      // 流程自定义的巡视节点：后端给了时长就带上，与内置观察一致
      return intervalMinutes != null && intervalMinutes > 0 ? '$base $intervalMinutes分' : base;
  }
}

/// 输血页可直接执行的线性步骤：后端只会下发已启用且为当前待办的步骤，非空即可执行。
bool transfusionIsExecAction(String? action) {
  final act = (action ?? '').trim();
  return act.isNotEmpty;
}

/// 流程配置下发的独立入口（ENTRY），如 REACTION。
Map<String, dynamic>? transfusionEntry(Map<String, dynamic> bag, String action) {
  final list = (bag['entries'] as List?) ?? const [];
  for (final e in list.whereType<Map>()) {
    if ('${e['action'] ?? ''}'.trim().toUpperCase() == action) {
      return e.cast<String, dynamic>();
    }
  }
  return null;
}
