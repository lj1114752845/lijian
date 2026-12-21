import 'dart:convert';
import 'work_status.dart';

Map<String, dynamic>? _parseMap(dynamic raw) {
  if (raw is Map) return raw.cast<String, dynamic>();
  if (raw is String && raw.trim().isNotEmpty) {
    try {
      final decoded = jsonDecode(raw.trim());
      if (decoded is Map) return decoded.cast<String, dynamic>();
    } catch (_) {}
  }
  return null;
}

class QcEvidenceForm {
  const QcEvidenceForm({
    required this.key,
    required this.name,
    this.config,
    this.data,
    this.done = false,
  });

  final String key;
  final String name;
  final Map<String, dynamic>? config;
  final Map<String, dynamic>? data;
  final bool done;

  static QcEvidenceForm fromJson(Map<String, dynamic> j) {
    final status = j['status'];
    final doneFlag = j['done'] == true || status == 2 || status == '2';
    return QcEvidenceForm(
      key: '${j['key'] ?? ''}',
      name: '${j['name'] ?? ''}',
      config: _parseMap(j['config']),
      data: _parseMap(j['data']),
      done: doneFlag,
    );
  }
}

class QcCheckIssueTodo {
  const QcCheckIssueTodo({
    required this.id,
    required this.planId,
    required this.planNo,
    required this.planTitle,
    required this.description,
    required this.status,
    this.cureNo,
    this.wardCode,
    this.wardName,
    this.dueDate,
    this.followupResult,
    this.followupNote,
    this.evidenceForms = const [],
  });

  final int id;
  final int planId;
  final String planNo;
  final String planTitle;
  final String description;
  /// 结论码：-1 未完成（检查问题为「待整改」，自查项为「待交证」）/ 1 已完成 / 2 已取消
  final int status;
  final String? cureNo;
  final String? wardCode;
  final String? wardName;
  final String? dueDate;
  final String? followupResult;
  final String? followupNote;
  final List<QcEvidenceForm> evidenceForms;

  bool get needsEvidence => evidenceForms.isNotEmpty;

  /// 追踪无效打回后 reopen，仍带 followup。
  bool get returned {
    final r = (followupResult ?? '').trim().toUpperCase();
    return r == 'INEFFECTIVE';
  }

  String get followupResultLabel {
    final r = (followupResult ?? '').trim().toUpperCase();
    if (r == 'INEFFECTIVE') return '无效';
    if (r == 'EFFECTIVE') return '有效';
    return '';
  }

  String get returnReason => (followupNote ?? '').trim();

  QcEvidenceForm? get pendingEvidence {
    if (evidenceForms.isEmpty) return null;
    for (final f in evidenceForms) {
      if (!f.done) return f;
    }
    return evidenceForms.first;
  }

  static QcCheckIssueTodo fromJson(Map<String, dynamic> j) {
    final forms = (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => QcEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList() ??
        const <QcEvidenceForm>[];
    return QcCheckIssueTodo(
      id: (j['id'] as num).toInt(),
      planId: (j['planId'] as num?)?.toInt() ?? 0,
      planNo: '${j['planNo'] ?? ''}',
      planTitle: '${j['planTitle'] ?? ''}',
      description: '${j['description'] ?? ''}',
      status: (j['status'] as num?)?.toInt() ?? -1,
      cureNo: j['cureNo']?.toString(),
      wardCode: j['wardCode']?.toString(),
      wardName: j['wardName']?.toString(),
      dueDate: j['dueDate']?.toString(),
      followupResult: j['followupResult']?.toString(),
      followupNote: j['followupNote']?.toString(),
      evidenceForms: forms,
    );
  }
}

/// 计划执行人自查条目待办（/qc/check-scores/mine）。
class QcCheckItemTodo {
  const QcCheckItemTodo({
    required this.id,
    required this.planId,
    required this.planNo,
    required this.planTitle,
    required this.itemId,
    required this.itemContent,
    required this.status,
    this.wardCode,
    this.wardName,
    this.evidenceForms = const [],
  });

  final int id;
  final int planId;
  final String planNo;
  final String planTitle;
  final int itemId;
  final String itemContent;
  /// 结论码：-1 未完成（检查问题为「待整改」，自查项为「待交证」）/ 1 已完成 / 2 已取消
  final int status;
  final String? wardCode;
  final String? wardName;
  final List<QcEvidenceForm> evidenceForms;

  static QcCheckItemTodo fromJson(Map<String, dynamic> j) {
    final forms = (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => QcEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList() ??
        const <QcEvidenceForm>[];
    return QcCheckItemTodo(
      id: (j['id'] as num).toInt(),
      planId: (j['planId'] as num?)?.toInt() ?? 0,
      planNo: '${j['planNo'] ?? ''}',
      planTitle: '${j['planTitle'] ?? ''}',
      itemId: (j['itemId'] as num?)?.toInt() ?? 0,
      itemContent: '${j['itemContent'] ?? ''}',
      status: (j['status'] as num?)?.toInt() ?? -1,
      wardCode: j['wardCode']?.toString(),
      wardName: j['wardName']?.toString(),
      evidenceForms: forms,
    );
  }
}

class QcAdverseActionTodo {
  const QcAdverseActionTodo({
    required this.id,
    required this.eventId,
    required this.eventNo,
    required this.eventTitle,
    required this.content,
    required this.status,
    this.wardCode,
    this.cureNo,
    this.patientName,
    this.bedNo,
    this.dueDate,
    this.followupResult,
    this.followupNote,
    this.evidenceForms = const [],
  });

  final int id;
  final int eventId;
  final String eventNo;
  final String eventTitle;
  final String content;
  /// 结论码：-1 未完成（检查问题为「待整改」，自查项为「待交证」）/ 1 已完成 / 2 已取消
  final int status;
  final String? wardCode;
  final String? cureNo;
  final String? patientName;
  final String? bedNo;
  final String? dueDate;
  final String? followupResult;
  final String? followupNote;
  final List<QcEvidenceForm> evidenceForms;

  /// 追踪部分有效/无效打回后 reopen，仍带 followup。
  bool get returned {
    final r = (followupResult ?? '').trim().toUpperCase();
    return r == 'PARTIAL' || r == 'INEFFECTIVE';
  }

  String get followupResultLabel {
    final r = (followupResult ?? '').trim().toUpperCase();
    if (r == 'PARTIAL') return '部分有效';
    if (r == 'INEFFECTIVE') return '无效';
    return '';
  }

  String get returnReason => (followupNote ?? '').trim();

  static QcAdverseActionTodo fromJson(Map<String, dynamic> j) {
    final forms = (j['evidenceForms'] as List?)
            ?.whereType<Map>()
            .map((e) => QcEvidenceForm.fromJson(e.cast<String, dynamic>()))
            .toList() ??
        const <QcEvidenceForm>[];
    return QcAdverseActionTodo(
      id: (j['id'] as num).toInt(),
      eventId: (j['eventId'] as num?)?.toInt() ?? 0,
      eventNo: '${j['eventNo'] ?? ''}',
      eventTitle: '${j['eventTitle'] ?? ''}',
      content: '${j['content'] ?? ''}',
      status: (j['status'] as num?)?.toInt() ?? -1,
      wardCode: j['wardCode']?.toString(),
      cureNo: j['cureNo']?.toString(),
      patientName: j['patientName']?.toString(),
      bedNo: j['bedNo']?.toString(),
      dueDate: j['dueDate']?.toString(),
      followupResult: j['followupResult']?.toString(),
      followupNote: j['followupNote']?.toString(),
      evidenceForms: forms,
    );
  }
}

enum QcAdverseLineKind { confirm, evidence }

class QcAdversePendingLine {
  const QcAdversePendingLine({
    required this.key,
    required this.kind,
    required this.title,
    required this.todo,
    this.evidence,
    this.done = false,
  });

  final String key;
  final QcAdverseLineKind kind;
  final String title;
  final QcAdverseActionTodo todo;
  final QcEvidenceForm? evidence;
  /// 已交证或措施 DONE，仍展示不可再执行。
  final bool done;
}

List<QcAdversePendingLine> expandAdversePendingLines(QcAdverseActionTodo todo) {
  final status = todo.status;
  if (status != WorkStatus.pending && status != WorkStatus.done) return const [];
  final actionDone = status == WorkStatus.done;
  final raw = todo.evidenceForms.isNotEmpty
      ? [
          for (final form in todo.evidenceForms)
            QcAdversePendingLine(
              key: 'adverse-${todo.id}-EVIDENCE-${form.key}',
              kind: QcAdverseLineKind.evidence,
              title: form.name.trim().isEmpty ? '完成证据' : form.name.trim(),
              todo: todo,
              evidence: form,
              done: actionDone || form.done,
            ),
        ]
      : [
          QcAdversePendingLine(
            key: 'adverse-${todo.id}-CONFIRM',
            kind: QcAdverseLineKind.confirm,
            title: todo.content.trim().isEmpty ? '确认完成' : todo.content.trim(),
            todo: todo,
            done: actionDone,
          ),
        ];
  return sortLinesPendingFirst(raw, (l) => l.done);
}

enum QcCheckLineKind { confirm, evidence }

class QcCheckPendingLine {
  const QcCheckPendingLine({
    required this.key,
    required this.kind,
    required this.title,
    required this.todo,
    this.evidence,
    this.done = false,
  });

  final String key;
  final QcCheckLineKind kind;
  final String title;
  final QcCheckIssueTodo todo;
  final QcEvidenceForm? evidence;
  /// 已交证或问题 DONE，仍展示不可再执行。
  final bool done;
}

List<T> sortPendingFirst<T>(
  List<T> items,
  bool Function(T) hasPending, {
  int Function(T)? timeMs,
}) {
  final indexed = [
    for (var i = 0; i < items.length; i++)
      (
        item: items[i],
        index: i,
        pending: hasPending(items[i]),
        t: timeMs?.call(items[i]) ?? 0,
      ),
  ];
  indexed.sort((a, b) {
    if (a.pending != b.pending) return a.pending ? -1 : 1;
    if (timeMs != null && a.t != b.t) return b.t.compareTo(a.t);
    return a.index.compareTo(b.index);
  });
  return [for (final x in indexed) x.item];
}

List<T> sortLinesPendingFirst<T extends Object>(List<T> lines, bool Function(T) isDone) {
  return sortPendingFirst(lines, (l) => !isDone(l));
}

List<QcCheckPendingLine> expandCheckPendingLines(QcCheckIssueTodo todo) {
  final status = todo.status;
  if (status != WorkStatus.pending && status != WorkStatus.done) return const [];
  final issueDone = status == WorkStatus.done;
  final raw = todo.evidenceForms.isNotEmpty
      ? [
          for (final form in todo.evidenceForms)
            QcCheckPendingLine(
              key: 'check-${todo.id}-EVIDENCE-${form.key}',
              kind: QcCheckLineKind.evidence,
              title: form.name.trim().isEmpty ? '完成证据' : form.name.trim(),
              todo: todo,
              evidence: form,
              done: issueDone || form.done,
            ),
        ]
      : [
          QcCheckPendingLine(
            key: 'check-${todo.id}-CONFIRM',
            kind: QcCheckLineKind.confirm,
            title: todo.description.trim().isEmpty ? '确认完成' : todo.description.trim(),
            todo: todo,
            done: issueDone,
          ),
        ];
  return sortLinesPendingFirst(raw, (l) => l.done);
}

enum QcCheckItemLineKind { evidence }

class QcCheckItemPendingLine {
  const QcCheckItemPendingLine({
    required this.key,
    required this.kind,
    required this.title,
    required this.todo,
    this.evidence,
    this.done = false,
  });

  final String key;
  final QcCheckItemLineKind kind;
  final String title;
  final QcCheckItemTodo todo;
  final QcEvidenceForm? evidence;
  final bool done;
}

List<QcCheckItemPendingLine> expandCheckItemPendingLines(QcCheckItemTodo todo) {
  final status = todo.status;
  // 已交证（1）仍保留，供回看；不是提交后从任务中消失。
  if (status != WorkStatus.pending && status != WorkStatus.done) return const [];
  if (todo.evidenceForms.isEmpty) return const [];
  final itemDone = status == WorkStatus.done;
  final raw = [
    for (final form in todo.evidenceForms)
      QcCheckItemPendingLine(
        key: 'check-item-${todo.id}-EVIDENCE-${form.key}',
        kind: QcCheckItemLineKind.evidence,
        title: form.name.trim().isEmpty ? '完成证据' : form.name.trim(),
        todo: todo,
        evidence: form,
        done: itemDone || form.done,
      ),
  ];
  return sortLinesPendingFirst(raw, (l) => l.done);
}
