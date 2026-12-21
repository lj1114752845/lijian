part of 'qc_tasks_page.dart';

final qcTasksProvider =
    AsyncNotifierProvider.autoDispose<QcTasksViewModel, List<QcTaskBlock>>(
      QcTasksViewModel.new,
    );

final qcTasksKindProvider = StateProvider.autoDispose<QcTaskKind>(
  (ref) => QcTaskKind.all,
);
final qcTasksBusyKeyProvider = StateProvider.autoDispose<String?>(
  (ref) => null,
);

/// 质控待办：负责加载、完成与证据本地回写，View 不再直接访问仓储。
class QcTasksViewModel extends AutoDisposeAsyncNotifier<List<QcTaskBlock>> {
  NursingRepository get _repo => ref.read(nursingRepositoryProvider);

  @override
  Future<List<QcTaskBlock>> build() {
    ref.watch(currentUserProvider);
    return _load();
  }

  Future<void> refresh() async {
    final previous = state;
    state = const AsyncLoading<List<QcTaskBlock>>().copyWithPrevious(previous);
    try {
      state = AsyncData(await _load());
    } catch (e, stack) {
      state = AsyncError<List<QcTaskBlock>>(
        e,
        stack,
      ).copyWithPrevious(previous);
      rethrow;
    }
  }

  Future<QcTaskRunOutcome> runCheck(
    QcCheckPendingLine line, {
    required Future<bool> Function(QcSheetRequest request) openSheet,
  }) => _withBusy(line.key, () async {
    if (line.done) {
      if (line.kind != QcCheckLineKind.evidence) {
        return const QcTaskRunOutcome();
      }
      await openSheet(await _checkEvidenceRequest(line, view: true));
      return const QcTaskRunOutcome();
    }
    if (line.kind == QcCheckLineKind.evidence) {
      final saved = await openSheet(
        await _checkEvidenceRequest(line, view: false),
      );
      if (saved) markEvidenceSaved(line.key);
      return QcTaskRunOutcome(evidenceSaved: saved);
    }
    await completeCheckIssue(line.todo.id, lineKey: line.key);
    return const QcTaskRunOutcome(completed: true);
  });

  Future<QcTaskRunOutcome> runCheckSelf(
    QcCheckItemPendingLine line, {
    required Future<bool> Function(QcSheetRequest request) openSheet,
  }) => _withBusy(line.key, () async {
    final request = await _checkSelfEvidenceRequest(line, view: line.done);
    final saved = await openSheet(request);
    if (saved && !line.done) markEvidenceSaved(line.key);
    return QcTaskRunOutcome(evidenceSaved: saved && !line.done);
  });

  Future<QcTaskRunOutcome> runAdverse(
    QcAdversePendingLine line, {
    required Future<bool> Function(QcSheetRequest request) openSheet,
  }) => _withBusy(line.key, () async {
    if (line.done) {
      if (line.kind != QcAdverseLineKind.evidence) {
        return const QcTaskRunOutcome();
      }
      await openSheet(await _adverseEvidenceRequest(line, view: true));
      return const QcTaskRunOutcome();
    }
    if (line.kind == QcAdverseLineKind.evidence) {
      final saved = await openSheet(
        await _adverseEvidenceRequest(line, view: false),
      );
      if (saved) markEvidenceSaved(line.key);
      return QcTaskRunOutcome(evidenceSaved: saved);
    }
    await completeAdverseAction(line.todo.id, lineKey: line.key);
    return const QcTaskRunOutcome(completed: true);
  });

  Future<QcSheetRequest> _checkEvidenceRequest(
    QcCheckPendingLine line, {
    required bool view,
  }) async {
    final pending = line.evidence;
    final config = _evidenceConfig(pending);
    final evidence = view ? await evidenceFor(line.key) : pending;
    final data = evidence?.data;
    if (view && data == null) throw StateError('该证据尚未填写');
    return QcSheetRequest(
      sheetCode: 'QC_CHECK_EVIDENCE',
      sheetName: line.title,
      cureNo: (line.todo.cureNo ?? '').trim(),
      accessPermission: Perm.qcCheck,
      mode: view ? 'view' : null,
      archiveOnly: true,
      sheetConfig: config,
      initialRecord: data,
      checkIssueId: line.todo.id,
      evidenceKey: evidence?.key ?? pending!.key,
      submitKind: 'check-evidence',
      wardCode: line.todo.wardCode,
    );
  }

  Future<QcSheetRequest> _checkSelfEvidenceRequest(
    QcCheckItemPendingLine line, {
    required bool view,
  }) async {
    final pending = line.evidence;
    final config = _evidenceConfig(pending);
    final evidence = view ? await evidenceFor(line.key) : pending;
    final data = evidence?.data;
    if (view && data == null) throw StateError('该证据尚未填写');
    return QcSheetRequest(
      sheetCode: 'QC_CHECK_EVIDENCE',
      sheetName: line.title,
      cureNo: '',
      accessPermission: Perm.qcCheck,
      mode: view ? 'view' : null,
      archiveOnly: true,
      sheetConfig: config,
      initialRecord: data,
      checkIssueId: line.todo.id,
      evidenceKey: evidence?.key ?? pending!.key,
      submitKind: 'check-score-evidence',
      wardCode: line.todo.wardCode,
    );
  }

  Future<QcSheetRequest> _adverseEvidenceRequest(
    QcAdversePendingLine line, {
    required bool view,
  }) async {
    final pending = line.evidence;
    final config = _evidenceConfig(pending);
    final evidence = view ? await evidenceFor(line.key) : pending;
    final data = evidence?.data;
    if (view && data == null) throw StateError('该证据尚未填写');
    return QcSheetRequest(
      sheetCode: 'QC_ADVERSE_EVIDENCE',
      sheetName: line.title,
      cureNo: '',
      accessPermission: Perm.qcAdverse,
      mode: view ? 'view' : null,
      archiveOnly: true,
      sheetConfig: config,
      initialRecord: data,
      adverseActionId: line.todo.id,
      evidenceKey: evidence?.key ?? pending!.key,
      submitKind: 'adverse-evidence',
      wardCode: line.todo.wardCode,
    );
  }

  Map<String, dynamic> _evidenceConfig(QcEvidenceForm? evidence) {
    final config = evidence?.config;
    if (evidence == null || config == null || config['items'] is! List) {
      throw StateError('证据表单缺失');
    }
    return config;
  }

  Future<QcTaskRunOutcome> _withBusy(
    String lineKey,
    Future<QcTaskRunOutcome> Function() action,
  ) async {
    final busy = ref.read(qcTasksBusyKeyProvider.notifier);
    if (busy.state != null) return const QcTaskRunOutcome();
    busy.state = lineKey;
    try {
      return await action();
    } finally {
      busy.state = null;
    }
  }

  Future<void> completeCheckIssue(
    int issueId, {
    required String lineKey,
  }) async {
    await _repo.completeMyCheckIssue(issueId);
    _updateLine(lineKey, done: true);
  }

  Future<void> completeAdverseAction(
    int actionId, {
    required String lineKey,
  }) async {
    await _repo.completeMyAdverseAction(actionId);
    _updateLine(lineKey, done: true);
  }

  /// 文书已归档：只点亮对应证据行，不重拉整单覆盖其它本地状态。
  void markEvidenceSaved(String lineKey) => _updateLine(lineKey, done: true);

  /// 新交证据只有完成标记、没有快照；真正查看时再按 key 补该行快照。
  Future<QcEvidenceForm?> evidenceFor(String lineKey) async {
    final current = _findEvidence(lineKey);
    if (current?.data != null) return current;

    final QcEvidenceForm? fresh;
    if (lineKey.startsWith('check-item-')) {
      fresh = await _freshCheckItemEvidence(lineKey);
    } else if (lineKey.startsWith('check-')) {
      fresh = await _freshCheckIssueEvidence(lineKey);
    } else if (lineKey.startsWith('adverse-')) {
      fresh = await _freshAdverseEvidence(lineKey);
    } else {
      fresh = null;
    }
    final data = fresh?.data;
    if (data == null) return current;
    _updateLine(lineKey, evidenceData: data);
    return _findEvidence(lineKey);
  }

  Future<List<QcTaskBlock>> _load() async {
    final user = ref.read(currentUserProvider);
    final canCheck = user?.hasPermission(Perm.qcCheck) ?? false;
    final canAdverse = user?.hasPermission(Perm.qcAdverse) ?? false;
    final out = <QcTaskBlock>[];
    if (canCheck) out.addAll(await _loadCheckBlocks());
    if (canAdverse) out.addAll(await _loadAdverseBlocks());
    return sortPendingFirst(
      out,
      (b) => switch (b) {
        QcCheckPlanBlock(:final hasPending) => hasPending,
        QcAdverseEventBlock(:final hasPending) => hasPending,
      },
      timeMs: (b) => switch (b) {
        QcCheckPlanBlock(:final planId) => planId,
        QcAdverseEventBlock(:final eventId) => eventId,
      },
    );
  }

  Future<List<QcTaskBlock>> _loadCheckBlocks() async {
    final out = <QcTaskBlock>[];
    final byPlan = <int, QcCheckPlanBlock>{};
    QcCheckPlanBlock ensurePlan({
      required int planId,
      required String planNo,
      required String planTitle,
      required String patient,
      String? wardCode,
      String? dueDate,
    }) {
      final existing = byPlan[planId];
      if (existing != null) return existing;
      final block = QcCheckPlanBlock(
        planId: planId,
        planNo: planNo,
        planTitle: planTitle,
        patient: patient,
        wardCode: wardCode,
        dueDate: dueDate,
      );
      byPlan[planId] = block;
      out.add(block);
      return block;
    }

    final selfList = await _repo.listMyCheckScores();
    for (final t in selfList) {
      final lines = expandCheckItemPendingLines(t);
      if (lines.isEmpty) continue;
      final patient = [
        if ((t.wardName ?? t.wardCode ?? '').isNotEmpty)
          t.wardName ?? t.wardCode!,
      ].join(' ').trim();
      final block = ensurePlan(
        planId: t.planId,
        planNo: t.planNo,
        planTitle: t.planTitle,
        patient: patient.isEmpty ? '—' : patient,
        wardCode: t.wardName ?? t.wardCode,
      );
      block.groups.add(
        QcCheckSelfGroup(
          scoreId: t.id,
          itemContent: t.itemContent.trim(),
          lines: lines,
        ),
      );
    }

    final list = await _repo.listMyCheckIssues();
    for (final t in list) {
      final lines = expandCheckPendingLines(t);
      if (lines.isEmpty) continue;
      final patient = [
        if ((t.cureNo ?? '').isNotEmpty) '住院号 ${t.cureNo}',
        if ((t.wardName ?? t.wardCode ?? '').isNotEmpty)
          t.wardName ?? t.wardCode!,
      ].join(' ').trim();
      final block = ensurePlan(
        planId: t.planId,
        planNo: t.planNo,
        planTitle: t.planTitle,
        patient: patient.isEmpty ? '—' : patient,
        wardCode: t.wardName ?? t.wardCode,
        dueDate: t.dueDate,
      );
      block.groups.add(
        QcCheckIssueGroup(
          issueId: t.id,
          description: t.description.trim(),
          lines: lines,
          returned: t.returned,
          returnLabel: t.followupResultLabel,
          returnReason: t.returnReason,
        ),
      );
      if ((block.dueDate ?? '').isEmpty && (t.dueDate ?? '').isNotEmpty) {
        block.dueDate = t.dueDate;
      }
    }
    for (final block in byPlan.values) {
      final sorted = sortPendingFirst(block.groups, (g) => g.hasPending);
      block.groups
        ..clear()
        ..addAll(sorted);
    }
    return out;
  }

  Future<List<QcTaskBlock>> _loadAdverseBlocks() async {
    final list = await _repo.listMyAdverseActions();
    final out = <QcTaskBlock>[];
    final byEvent = <int, QcAdverseEventBlock>{};
    for (final t in list) {
      final lines = expandAdversePendingLines(t);
      if (lines.isEmpty) continue;
      final measure = QcAdverseMeasureGroup(
        actionId: t.id,
        content: t.content.trim(),
        lines: lines,
        returned: t.returned,
        returnLabel: t.followupResultLabel,
        returnReason: t.returnReason,
      );
      final existing = byEvent[t.eventId];
      if (existing == null) {
        final patient = [
          if ((t.bedNo ?? '').isNotEmpty) '${t.bedNo}床',
          if (t.patientName?.isNotEmpty == true) t.patientName!,
          if ((t.cureNo ?? '').isNotEmpty) '住院号 ${t.cureNo}',
        ].join(' ').trim();
        final block = QcAdverseEventBlock(
          eventId: t.eventId,
          eventNo: t.eventNo,
          eventTitle: t.eventTitle,
          patient: patient.isEmpty ? (t.wardCode ?? '—') : patient,
          wardCode: t.wardCode,
          dueDate: t.dueDate,
          measures: [measure],
        );
        byEvent[t.eventId] = block;
        out.add(block);
      } else {
        existing.measures.add(measure);
      }
    }
    for (final block in byEvent.values) {
      final sorted = sortPendingFirst(
        block.measures,
        (g) => g.lines.any((l) => !l.done),
        timeMs: (g) => g.actionId,
      );
      block.measures
        ..clear()
        ..addAll(sorted);
    }
    return out;
  }

  Future<QcEvidenceForm?> _freshCheckItemEvidence(String lineKey) async {
    for (final todo in await _repo.listMyCheckScores()) {
      for (final line in expandCheckItemPendingLines(todo)) {
        if (line.key == lineKey) return line.evidence;
      }
    }
    return null;
  }

  Future<QcEvidenceForm?> _freshCheckIssueEvidence(String lineKey) async {
    for (final todo in await _repo.listMyCheckIssues()) {
      for (final line in expandCheckPendingLines(todo)) {
        if (line.key == lineKey) return line.evidence;
      }
    }
    return null;
  }

  Future<QcEvidenceForm?> _freshAdverseEvidence(String lineKey) async {
    for (final todo in await _repo.listMyAdverseActions()) {
      for (final line in expandAdversePendingLines(todo)) {
        if (line.key == lineKey) return line.evidence;
      }
    }
    return null;
  }

  QcEvidenceForm? _findEvidence(String lineKey) {
    for (final block in state.valueOrNull ?? const <QcTaskBlock>[]) {
      if (block is QcCheckPlanBlock) {
        for (final group in block.groups) {
          if (group is QcCheckSelfGroup) {
            for (final line in group.lines) {
              if (line.key == lineKey) return line.evidence;
            }
          } else if (group is QcCheckIssueGroup) {
            for (final line in group.lines) {
              if (line.key == lineKey) return line.evidence;
            }
          }
        }
      } else if (block is QcAdverseEventBlock) {
        for (final measure in block.measures) {
          for (final line in measure.lines) {
            if (line.key == lineKey) return line.evidence;
          }
        }
      }
    }
    return null;
  }

  void _updateLine(
    String lineKey, {
    bool done = false,
    Map<String, dynamic>? evidenceData,
  }) {
    final current = state.valueOrNull;
    if (current == null) return;
    state = AsyncData([
      for (final block in current)
        _updatedBlock(
          block,
          lineKey: lineKey,
          done: done,
          evidenceData: evidenceData,
        ),
    ]);
  }

  QcTaskBlock _updatedBlock(
    QcTaskBlock block, {
    required String lineKey,
    required bool done,
    Map<String, dynamic>? evidenceData,
  }) {
    if (block is QcCheckPlanBlock) {
      return QcCheckPlanBlock(
        planId: block.planId,
        planNo: block.planNo,
        planTitle: block.planTitle,
        patient: block.patient,
        wardCode: block.wardCode,
        dueDate: block.dueDate,
        groups: [
          for (final group in block.groups)
            _updatedCheckGroup(
              group,
              lineKey: lineKey,
              done: done,
              evidenceData: evidenceData,
            ),
        ],
      );
    }
    if (block is QcAdverseEventBlock) {
      return QcAdverseEventBlock(
        eventId: block.eventId,
        eventNo: block.eventNo,
        eventTitle: block.eventTitle,
        patient: block.patient,
        wardCode: block.wardCode,
        dueDate: block.dueDate,
        measures: [
          for (final measure in block.measures)
            QcAdverseMeasureGroup(
              actionId: measure.actionId,
              content: measure.content,
              returned: measure.returned,
              returnLabel: measure.returnLabel,
              returnReason: measure.returnReason,
              lines: [
                for (final line in measure.lines)
                  _updatedAdverseLine(
                    line,
                    lineKey: lineKey,
                    done: done,
                    evidenceData: evidenceData,
                  ),
              ],
            ),
        ],
      );
    }
    return block;
  }

  QcCheckDisplayGroup _updatedCheckGroup(
    QcCheckDisplayGroup group, {
    required String lineKey,
    required bool done,
    Map<String, dynamic>? evidenceData,
  }) {
    if (group is QcCheckSelfGroup) {
      return QcCheckSelfGroup(
        scoreId: group.scoreId,
        itemContent: group.itemContent,
        lines: [
          for (final line in group.lines)
            _updatedCheckItemLine(
              line,
              lineKey: lineKey,
              done: done,
              evidenceData: evidenceData,
            ),
        ],
      );
    }
    if (group is QcCheckIssueGroup) {
      return QcCheckIssueGroup(
        issueId: group.issueId,
        description: group.description,
        returned: group.returned,
        returnLabel: group.returnLabel,
        returnReason: group.returnReason,
        lines: [
          for (final line in group.lines)
            _updatedCheckLine(
              line,
              lineKey: lineKey,
              done: done,
              evidenceData: evidenceData,
            ),
        ],
      );
    }
    return group;
  }

  QcCheckItemPendingLine _updatedCheckItemLine(
    QcCheckItemPendingLine line, {
    required String lineKey,
    required bool done,
    Map<String, dynamic>? evidenceData,
  }) {
    if (line.key != lineKey) return line;
    return QcCheckItemPendingLine(
      key: line.key,
      kind: line.kind,
      title: line.title,
      todo: line.todo,
      evidence: _updatedEvidence(line.evidence, done: done, data: evidenceData),
      done: line.done || done,
    );
  }

  QcCheckPendingLine _updatedCheckLine(
    QcCheckPendingLine line, {
    required String lineKey,
    required bool done,
    Map<String, dynamic>? evidenceData,
  }) {
    if (line.key != lineKey) return line;
    return QcCheckPendingLine(
      key: line.key,
      kind: line.kind,
      title: line.title,
      todo: line.todo,
      evidence: _updatedEvidence(line.evidence, done: done, data: evidenceData),
      done: line.done || done,
    );
  }

  QcAdversePendingLine _updatedAdverseLine(
    QcAdversePendingLine line, {
    required String lineKey,
    required bool done,
    Map<String, dynamic>? evidenceData,
  }) {
    if (line.key != lineKey) return line;
    return QcAdversePendingLine(
      key: line.key,
      kind: line.kind,
      title: line.title,
      todo: line.todo,
      evidence: _updatedEvidence(line.evidence, done: done, data: evidenceData),
      done: line.done || done,
    );
  }

  QcEvidenceForm? _updatedEvidence(
    QcEvidenceForm? evidence, {
    required bool done,
    Map<String, dynamic>? data,
  }) {
    if (evidence == null || (!done && data == null)) return evidence;
    return QcEvidenceForm(
      key: evidence.key,
      name: evidence.name,
      config: evidence.config,
      data: data ?? evidence.data,
      done: evidence.done || done,
    );
  }
}
