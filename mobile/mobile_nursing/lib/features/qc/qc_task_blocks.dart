part of 'qc_tasks_page.dart';

/// 质控待办块模型 + 加载分组（检查计划 / 不良事件）。
enum QcTaskKind { all, check, adverse }

String qcTaskKindLabel(QcTaskKind kind) => switch (kind) {
  QcTaskKind.all => '全部',
  QcTaskKind.check => '检查',
  QcTaskKind.adverse => '不良措施',
};

/// 质控证据文书的启动参数；View 只负责把它交给路由。
class QcSheetRequest {
  const QcSheetRequest({
    required this.sheetCode,
    required this.sheetName,
    required this.cureNo,
    required this.accessPermission,
    required this.archiveOnly,
    required this.sheetConfig,
    required this.initialRecord,
    required this.evidenceKey,
    required this.submitKind,
    required this.wardCode,
    this.mode,
    this.checkIssueId,
    this.adverseActionId,
  });

  final String sheetCode;
  final String sheetName;
  final String cureNo;
  final String accessPermission;
  final bool archiveOnly;
  final Map<String, dynamic> sheetConfig;
  final Map<String, dynamic>? initialRecord;
  final String evidenceKey;
  final String submitKind;
  final String? wardCode;
  final String? mode;
  final int? checkIssueId;
  final int? adverseActionId;
}

class QcTaskRunOutcome {
  const QcTaskRunOutcome({this.completed = false, this.evidenceSaved = false});

  final bool completed;
  final bool evidenceSaved;
}

sealed class QcTaskBlock {
  const QcTaskBlock();
}

sealed class QcCheckDisplayGroup {
  const QcCheckDisplayGroup();
  bool get hasPending;
  int get lineCount;
  int get pendingCount;
}

class QcCheckIssueGroup extends QcCheckDisplayGroup {
  QcCheckIssueGroup({
    required this.issueId,
    required this.description,
    required this.lines,
    this.returned = false,
    this.returnLabel = '',
    this.returnReason = '',
  });

  final int issueId;
  final String description;
  final List<QcCheckPendingLine> lines;
  final bool returned;
  final String returnLabel;
  final String returnReason;

  @override
  bool get hasPending => lines.any((l) => !l.done);

  @override
  int get lineCount => lines.length;

  @override
  int get pendingCount => lines.where((l) => !l.done).length;
}

class QcCheckSelfGroup extends QcCheckDisplayGroup {
  QcCheckSelfGroup({
    required this.scoreId,
    required this.itemContent,
    required this.lines,
  });

  final int scoreId;
  final String itemContent;
  final List<QcCheckItemPendingLine> lines;

  @override
  bool get hasPending => lines.any((l) => !l.done);

  @override
  int get lineCount => lines.length;

  @override
  int get pendingCount => lines.where((l) => !l.done).length;
}

class QcCheckPlanBlock extends QcTaskBlock {
  QcCheckPlanBlock({
    required this.planId,
    required this.planNo,
    required this.planTitle,
    required this.patient,
    required this.wardCode,
    required this.dueDate,
    List<QcCheckDisplayGroup>? groups,
  }) : groups = groups ?? <QcCheckDisplayGroup>[];

  final int planId;
  final String planNo;
  final String planTitle;
  final String patient;
  final String? wardCode;
  String? dueDate;
  final List<QcCheckDisplayGroup> groups;

  int get lineCount => groups.fold(0, (n, g) => n + g.lineCount);
  int get pendingLineCount => groups.fold(0, (n, g) => n + g.pendingCount);
  bool get hasPending => groups.any((g) => g.hasPending);
  int get selfCount => groups.whereType<QcCheckSelfGroup>().length;
  int get issueCount => groups.whereType<QcCheckIssueGroup>().length;
}

class QcAdverseMeasureGroup {
  QcAdverseMeasureGroup({
    required this.actionId,
    required this.content,
    required this.lines,
    this.returned = false,
    this.returnLabel = '',
    this.returnReason = '',
  });

  final int actionId;
  final String content;
  final List<QcAdversePendingLine> lines;
  final bool returned;
  final String returnLabel;
  final String returnReason;
}

class QcAdverseEventBlock extends QcTaskBlock {
  QcAdverseEventBlock({
    required this.eventId,
    required this.eventNo,
    required this.eventTitle,
    required this.patient,
    required this.wardCode,
    required this.dueDate,
    required this.measures,
  });

  final int eventId;
  final String eventNo;
  final String eventTitle;
  final String patient;
  final String? wardCode;
  final String? dueDate;
  final List<QcAdverseMeasureGroup> measures;

  int get lineCount => measures.fold(0, (n, g) => n + g.lines.length);
  bool get hasPending => measures.any((g) => g.lines.any((l) => !l.done));
}
