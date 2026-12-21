import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 与 nurqctl NTag 语义对齐的轻量状态 Tag（TDesign 无 info，用 primary 代替）。
Widget qcTag(
  String text, {
  TTagColorPreset color = TTagColorPreset.defaultTheme,
  VoidCallback? onClose,
}) {
  final t = text.trim();
  if (t.isEmpty) {
    return const SizedBox.shrink();
  }
  return TTag(
    t,
    size: TTagSize.small,
    colorPreset: color,
    variant: TTagVariant.light,
    shape: TTagShape.round,
    needCloseIcon: onClose != null,
    onCloseTap: onClose,
  );
}

TTagColorPreset qcAdverseStatusColor(String status) {
  switch (status) {
    case 'CLOSED':
      return TTagColorPreset.success;
    case 'RETURNED':
      return TTagColorPreset.danger;
    case 'SUBMITTED':
    case 'IMPROVING':
      return TTagColorPreset.warning;
    case 'ANALYZING':
      return TTagColorPreset.primary;
    default:
      return TTagColorPreset.defaultTheme;
  }
}

TTagColorPreset qcCheckStatusColor(String status) {
  switch (status) {
    case 'DONE':
    case 'CLOSED':
      return TTagColorPreset.success;
    case 'IN_PROGRESS':
    case 'IMPROVING':
      return TTagColorPreset.primary;
    case 'PLANNED':
      return TTagColorPreset.warning;
    case 'CANCELLED':
      return TTagColorPreset.danger;
    default:
      return TTagColorPreset.defaultTheme;
  }
}

TTagColorPreset qcRiskStatusColor(String status) {
  switch (status) {
    case 'ACTIVE':
      return TTagColorPreset.warning;
    case 'CLEARED':
      return TTagColorPreset.success;
    case 'CANCELLED':
      return TTagColorPreset.defaultTheme;
    default:
      return TTagColorPreset.defaultTheme;
  }
}

TTagColorPreset qcRiskLevelColor(String level) {
  switch (level.trim().toUpperCase()) {
    case 'HIGH':
    case '高':
      return TTagColorPreset.danger;
    case 'MED':
    case 'MEDIUM':
    case '中':
      return TTagColorPreset.warning;
    case 'LOW':
    case '低':
      return TTagColorPreset.primary;
    default:
      return TTagColorPreset.defaultTheme;
  }
}

/// 质控「措施 / 整改」结论码，与后端 WorkStatus 同源。
/// 覆盖不良事件整改措施、检查问题整改、高危风险措施三张表。
const int qcWorkPending = -1;
const int qcWorkDone = 1;
const int qcWorkCancelled = 2;

/// 质控「措施 / 整改」结论码配色（-1 未完成 / 1 已完成 / 2 已取消）。
/// 覆盖不良事件整改措施、检查问题整改、高危风险措施三张表，与后端 WorkStatus 同源。
TTagColorPreset qcWorkStatusColor(int status) {
  switch (status) {
    case 1:
      return TTagColorPreset.success;
    case 2:
      return TTagColorPreset.defaultTheme;
    default:
      return TTagColorPreset.warning;
  }
}

/// 临床措施：对齐 PC（status!=1 默认灰；执行中按是否已执行区分）
TTagColorPreset qcRiskClinicalStatusColor({
  required int status,
  required bool executed,
}) {
  if (status != 1) return TTagColorPreset.defaultTheme;
  return executed ? TTagColorPreset.success : TTagColorPreset.warning;
}

TTagColorPreset qcKpiStatusColor(String status) {
  return status == 'CONFIRMED'
      ? TTagColorPreset.success
      : TTagColorPreset.warning;
}

TTagColorPreset qcActionStatusColor(String status) {
  switch (status) {
    case 'DONE':
    case 'CLOSED':
    case 'PASSED':
      return TTagColorPreset.success;
    case 'REJECTED':
    case 'FAILED':
      return TTagColorPreset.danger;
    case 'PENDING':
    case 'OPEN':
    case 'DOING':
      return TTagColorPreset.warning;
    default:
      return TTagColorPreset.primary;
  }
}

TTagColorPreset qcOccurrenceKindColor(String kind) {
  return kind == 'HAZARD' ? TTagColorPreset.warning : TTagColorPreset.primary;
}
