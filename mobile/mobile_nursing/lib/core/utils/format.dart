import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/core/theme/skins.dart';

String formatDateTime(String? raw) {
  if (raw == null || raw.isEmpty) return '-';
  try {
    final dt = DateTime.parse(raw).toLocal();
    return DateFormat('yyyy-MM-dd HH:mm').format(dt);
  } catch (_) {
    return raw;
  }
}

String formatDate(DateTime d) => DateFormat('yyyy-MM-dd').format(d);

/// 任务行用的短时间，去掉年份。
String formatTaskClock(String? raw) {
  if (raw == null || raw.isEmpty) return '';
  try {
    return DateFormat('MM-dd HH:mm').format(DateTime.parse(raw).toLocal());
  } catch (_) {
    return raw.length >= 16 ? raw.substring(5, 16) : raw;
  }
}

String ymdOf(String? raw) {
  if (raw == null || raw.isEmpty) return '';
  try {
    return formatDate(DateTime.parse(raw).toLocal());
  } catch (_) {
    return raw.length >= 10 ? raw.substring(0, 10) : raw;
  }
}

/// 结论码中文名（与后端 `WorkStatus` 同一套，见 [WorkStatus]）。
String taskStatusLabel(int status) {
  switch (status) {
    case WorkStatus.pending:
      return '待办';
    case WorkStatus.done:
      return '已完成';
    case WorkStatus.cancelled:
      return '已取消';
    case WorkStatus.voided:
      return '执行中作废';
    case WorkStatus.doneCancelled:
      return '已执行作废';
    case WorkStatus.skipped:
      return '未执行';
    case WorkStatus.notRequired:
      return '无需执行';
    default:
      return '未知';
  }
}

/// 状态色：待办提醒、完成成功、未执行/取消中性、作废错误。
Color taskStatusColor(int status, AppSkin skin) {
  switch (status) {
    case WorkStatus.pending:
      return Color(skin.warning);
    case WorkStatus.done:
      return Color(skin.success);
    case WorkStatus.skipped:
    case WorkStatus.notRequired:
      return Color(skin.textMuted);
    case WorkStatus.cancelled:
    case WorkStatus.voided:
    case WorkStatus.doneCancelled:
      return Color(skin.error);
    default:
      return Color(skin.textMuted);
  }
}

DateTime? _parseTaskTime(String? raw) {
  final text = (raw ?? '').trim();
  if (text.isEmpty) return null;
  try {
    return DateTime.parse(text);
  } catch (_) {
    return null;
  }
}

/// 逾期：待办且已过截止时间（不改后端状态，列表实时算）。
bool isTaskOverdue({required int status, String? dueTime}) {
  if (status != WorkStatus.pending) return false;
  final due = _parseTaskTime(dueTime);
  return due != null && due.isBefore(DateTime.now());
}

/// 超时完成：已完成且完成时间晚于截止时间。
bool isTaskDoneLate({
  required int status,
  String? dueTime,
  String? completeTime,
}) {
  if (status != WorkStatus.done) return false;
  final due = _parseTaskTime(dueTime);
  final done = _parseTaskTime(completeTime);
  if (due == null || done == null) return false;
  return done.isAfter(due);
}

/// 行尾状态角标：逾期/超时完成/无需执行/作废一律标出；
/// 常规的待办·已完成·已取消只在「全部」页（[showPlainStatus]）标。
({String text, bool warn})? taskStatusChip({
  required int status,
  String? dueTime,
  String? completeTime,
  bool showPlainStatus = false,
}) {
  if (isTaskOverdue(status: status, dueTime: dueTime)) {
    return (text: '已超时', warn: true);
  }
  if (isTaskDoneLate(status: status, dueTime: dueTime, completeTime: completeTime)) {
    return (text: '超时完成', warn: true);
  }
  switch (status) {
    case WorkStatus.skipped:
      return (text: '未执行', warn: false);
    case WorkStatus.notRequired:
      return (text: '无需执行', warn: false);
    case WorkStatus.doneCancelled:
      return (text: '已执行作废', warn: false);
    case WorkStatus.voided:
      return (text: '执行中作废', warn: false);
  }
  if (!showPlainStatus) return null;
  return (text: taskStatusLabel(status), warn: false);
}

String nurseTaskTypeLabel(String? taskType, {String? title, String? sourceRefId}) {
  final hint = (title ?? '').trim();
  final ref = (sourceRefId ?? '').trim();
  if (hint.contains('退药核对') ||
      hint.toUpperCase().endsWith(':RETURN') ||
      ref.toUpperCase().endsWith(':RETURN')) {
    return '退药核对';
  }
  switch ((taskType ?? '').trim()) {
    case 'his_task':
      return 'HIS 通知';
    case 'his_surgery_notice':
      return '手术通知';
    case 'patrol':
      return '巡视';
    case 'sheet':
      return '文书填写';
    case '':
      return '—';
    default:
      return taskType!.trim();
  }
}

/// 手术派生任务（规则开 PRE_OP_CARE 护理包）meta 行展示「手术：名称」，
/// 让护士看出这批术前措施对应哪台手术。手术名由规则上下文注入 payload.surgeryName
/// （首任务 + 滚动继承）；非手术任务无此键返回空串。与 PC nurseTaskSurgeryNote 口径一致。
String nurseTaskSurgeryNote(Map<String, dynamic>? payload) {
  final name = '${payload?['surgeryName'] ?? ''}'.trim();
  return name.isEmpty ? '' : '手术：$name';
}
