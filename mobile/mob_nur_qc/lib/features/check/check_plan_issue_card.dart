part of 'check_plan_detail_page.dart';

/// 整改问题卡片与证据区 UI（从区段文件中按业务块拆出）。
extension _CheckPlanIssueCardUi on _CheckPlanDetailPageState {
  Widget _issueCard(
    TThemeData td,
    QcCheckPlan p,
    CheckIssueDraft draft, {
    QcCheckIssue? server,
    required bool editing,
    required bool improving,
    required int index,
  }) {
    final sevLabel = checkSeverityOpts
        .firstWhere((e) => e.$1 == draft.severity, orElse: () => (draft.severity, draft.severity))
        .$2;
    final linked = _vm.itemLabel(p, draft.itemId);
    final canRemove = improving &&
        (draft.id == null || server?.status == qcWorkPending);
    return _box(td, [
      Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (linked.isNotEmpty)
                  TText(
                    '关联：$linked',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                TText(draft.description, font: td.fontBodyLarge),
              ],
            ),
          ),
          if (canRemove)
            TButton(
              size: TButtonSize.small,
              variant: TButtonVariant.text,
              colorPreset: TButtonColorPreset.danger,
              onPressed: _busy ? null : () => _removeIssue(p, draft, index),
              child: const Text('删除'),
            ),
        ],
      ),
      TText(
        [
          sevLabel,
          if ((draft.ownerName ?? draft.ownerEmpNo ?? '').isNotEmpty)
            draft.ownerName ?? draft.ownerEmpNo!,
          if ((draft.dueDate ?? '').isNotEmpty) draft.dueDate!,
          if (server != null) server.statusLabel ?? '',
        ].where((s) => s.trim().isNotEmpty).join(' · '),
        font: td.fontBodySmall,
        style: TextStyle(color: td.textColorSecondary),
      ),
      if (improving && server != null) ...[
        const SizedBox(height: 6),
        Wrap(
          spacing: 6,
          runSpacing: 6,
          children: [
            if (server.status == qcWorkPending) ...[
            TButton(
              size: TButtonSize.small,
              variant: TButtonVariant.outline,
              colorPreset: TButtonColorPreset.light,
              onPressed: _busy
                  ? null
                  : () async {
                      late final List<QcAssigneeOption> users;
                      try {
                        users = await _vm.loadCheckAssignees(
                          p,
                          keepEmpNo: draft.ownerEmpNo,
                        );
                      } on ApiException catch (e) {
                        if (mounted) {
                          qcShowApiError(context, e);
                        }
                        return;
                      } catch (e) {
                        if (mounted) TToast.showText('$e', context: context);
                        return;
                      }
                      if (!mounted) return;
                      QcAssigneeOption? owner;
                      final keep = (draft.ownerEmpNo ?? '').trim();
                      if (keep.isNotEmpty) {
                        for (final u in users) {
                          if (u.empNo == keep) {
                            owner = u;
                            break;
                          }
                        }
                        owner ??= QcAssigneeOption(
                          empNo: keep,
                          name: (draft.ownerName ?? '').trim().isEmpty
                              ? keep
                              : draft.ownerName!.trim(),
                          label: (draft.ownerName ?? '').trim().isEmpty
                              ? keep
                              : draft.ownerName!.trim(),
                        );
                      }
                      DateTime? dueDate =
                          draft.dueDate == null || draft.dueDate!.isEmpty
                              ? null
                              : parseYmdOrNow(draft.dueDate);
                      BuildContext? dialogCtx;
                      final ok = await qcShowDialog<bool>(
                        context,
                        dialog: TDialog(
                          title: const Text('指派'),
                          content: StatefulBuilder(
                            builder: (context, setLocal) {
                              dialogCtx = context;
                              return Column(
                                mainAxisSize: MainAxisSize.min,
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  qcFieldLabel('整改责任人', required: true),
                                  TButton(
                                    size: TButtonSize.small,
                                    variant: TButtonVariant.outline,
                                    onPressed: users.isEmpty
                                        ? null
                                        : () async {
                                            final picked = await showHalfBottomListSheet<
                                                QcAssigneeOption>(
                                              context: context,
                                              subtitle: '选择责任人',
                                              options: [
                                                for (final u in users)
                                                  (u, u.label),
                                              ],
                                            );
                                            if (picked != null) {
                                              setLocal(() => owner = picked);
                                            }
                                          },
                                    child: Text(owner?.label ?? '本病区职工'),
                                  ),
                                  const SizedBox(height: 8),
                                  qcFieldLabel('完成日'),
                                  TButton(
                                    size: TButtonSize.small,
                                    variant: TButtonVariant.outline,
                                    onPressed: () async {
                                      final r = await qcPickOptionalDate(
                                        context,
                                        title: '完成日',
                                        current: dueDate,
                                      );
                                      if (r != null) {
                                        setLocal(() => dueDate = r.date);
                                      }
                                    },
                                    child: Text(
                                      dueDate == null
                                          ? '选填'
                                          : formatDate(dueDate!),
                                    ),
                                  ),
                                ],
                              );
                            },
                          ),
                          actions: [
                            const TDialogAction(
                              child: Text('取消'),
                              result: false,
                            ),
                            qcDialogConfirmAction(
                              label: '指派',
                              dialogContext: () => dialogCtx,
                              validate: () {
                                if (owner == null ||
                                    owner!.empNo.trim().isEmpty) {
                                  return '请选择整改责任人';
                                }
                                return null;
                              },
                            ),
                          ],
                        ),
                      );
                      if (ok != true || owner == null) return;
                      await _run(
                        () => _vm.assignIssueApi(server.id, {
                          'ownerEmpNo': owner!.empNo,
                          'ownerName': owner!.name,
                          if (dueDate != null) 'dueDate': formatDate(dueDate!),
                        }),
                        ok: '已指派',
                      );
                    },
              child: const Text('指派'),
            ),
            ],
            if (server.status == qcWorkDone) ...[
              TButton(
                size: TButtonSize.small,
                variant: (server.followupResult ?? '') == 'EFFECTIVE'
                    ? TButtonVariant.fill
                    : TButtonVariant.outline,
                colorPreset: TButtonColorPreset.primary,
                onPressed: _busy
                    ? null
                    : () => _followupIssue(server, result: 'EFFECTIVE'),
                child: const Text('有效'),
              ),
              TButton(
                size: TButtonSize.small,
                variant: (server.followupResult ?? '') == 'INEFFECTIVE'
                    ? TButtonVariant.fill
                    : TButtonVariant.outline,
                colorPreset: TButtonColorPreset.danger,
                onPressed: _busy
                    ? null
                    : () => _followupIssue(server, result: 'INEFFECTIVE'),
                child: const Text('无效'),
              ),
            ],
          ],
        ),
      ],
      if (improving &&
          server != null &&
          server.status == qcWorkPending &&
          (server.followupNote ?? '').trim().isNotEmpty) ...[
        const SizedBox(height: 6),
        DecoratedBox(
          decoration: BoxDecoration(
            color: td.warningColor1,
            borderRadius: BorderRadius.circular(td.radiusDefault),
          ),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
            child: TText(
              '打回：${server.followupNote!.trim()}',
              font: td.fontBodySmall,
              style: TextStyle(color: td.warningColor),
            ),
          ),
        ),
      ],
      _issueEvidenceBlock(td, p, draft, server: server, editing: editing, improving: improving),
      if (server != null && (server.doneNote ?? '').trim().isNotEmpty) ...[
        const SizedBox(height: 6),
        TText(
          '完成说明：${server.doneNote!.trim()}',
          font: td.fontBodySmall,
          style: TextStyle(color: td.textColorSecondary),
        ),
      ],
    ]);
  }

  /// 对齐 PC：证据独立分区，逐条「标?+ 状?+ 查看」，不与指派/完成混排?
  Widget _issueEvidenceBlock(
    TThemeData td,
    QcCheckPlan p,
    CheckIssueDraft draft, {
    QcCheckIssue? server,
    required bool editing,
    required bool improving,
  }) {
    // 12b-H1：与打分侧一致走 mergedEvidenceForms，本地交证后 done 标记才生效，
    // 否则交完证据仍显示「待交」且「查看」按钮消失
    final forms = server == null
        ? const <QcCheckEvidenceForm>[]
        : _vm.mergedEvidenceForms(server.id, server.evidenceForms);
    final draftReqs = draft.evidenceReqs;
    final showDraftChips = editing && draftReqs.isNotEmpty && forms.isEmpty;
    final showFormLines = forms.isNotEmpty;
    final showPendingHint = improving &&
        server != null &&
        server.status == qcWorkPending &&
        forms.isEmpty &&
        draftReqs.isNotEmpty;
    final showDoneNoReq = improving &&
        server != null &&
        server.status == qcWorkDone &&
        forms.isEmpty &&
        draftReqs.isEmpty;

    if (!showDraftChips &&
        !showFormLines &&
        !showPendingHint &&
        !showDoneNoReq) {
      return const SizedBox.shrink();
    }

    final head = editing
        ? '整改证据'
        : improving
            ? '整改证据'
            : (showFormLines || draftReqs.isNotEmpty)
                ? '整改证据'
                : '整改证据（无）';

    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: td.bgColorSecondaryContainer,
          borderRadius: BorderRadius.circular(td.radiusDefault),
        ),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(10, 8, 10, 8),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              TText(
                head,
                font: td.fontBodySmall,
                style: TextStyle(
                  fontWeight: FontWeight.w600,
                  color: td.textColorSecondary,
                ),
              ),
              if (showDraftChips) ...[
                const SizedBox(height: 6),
                Wrap(
                  spacing: 6,
                  runSpacing: 4,
                  children: [
                    for (final r in draftReqs) qcTag(r.label),
                  ],
                ),
              ],
              if (showFormLines) ...[
                const SizedBox(height: 6),
                for (var i = 0; i < forms.length; i++)
                  Padding(
                    padding: EdgeInsets.only(top: i == 0 ? 0 : 4),
                    child: _issueEvidenceLine(
                      td,
                      p,
                      forms[i],
                      server: server!,
                      improving: improving,
                      combo: forms.length > 1,
                      first: i == 0,
                      last: i == forms.length - 1,
                    ),
                  ),
              ],
              if (showPendingHint) ...[
                const SizedBox(height: 6),
                TText(
                  '待责任人交证',
                  font: td.fontBodySmall,
                  style: TextStyle(color: td.textColorPlaceholder),
                ),
              ],
              if (showDoneNoReq) ...[
                const SizedBox(height: 6),
                TText(
                  '无证据要求，责任人已确认完成',
                  font: td.fontBodySmall,
                  style: TextStyle(color: td.textColorPlaceholder),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }

  Widget _issueEvidenceLine(
    TThemeData td,
    QcCheckPlan p,
    QcCheckEvidenceForm f, {
    required QcCheckIssue server,
    required bool improving,
    required bool combo,
    required bool first,
    required bool last,
  }) {
    final name = f.name.trim().isEmpty ? '证据' : f.name.trim();
    final labels = (f.labels ?? const <String>[])
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .join('、');
    final label = labels.isEmpty ? name : '$name（$labels）';
    final viewable =
        f.done == true || (f.data ?? '').trim().isNotEmpty;
    Widget? statusTag;
    if (f.status == 1) {
      statusTag = qcTag('草稿', color: TTagColorPreset.warning);
    } else if (f.status == 2 || viewable) {
      statusTag = qcTag('已交', color: TTagColorPreset.success);
    } else if (improving && server.status == qcWorkPending) {
      statusTag = qcTag('待交', color: TTagColorPreset.warning);
    }

    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        if (combo) ...[
          CustomPaint(
            size: const Size(12, 22),
            painter: QcComboBracePainter(
              color: td.componentBorder,
              first: first,
              last: last,
            ),
          ),
          const SizedBox(width: 4),
        ],
        Expanded(
          child: Row(
            children: [
              Flexible(
                child: TText(label, font: td.fontBodySmall),
              ),
              if (statusTag != null) ...[
                const SizedBox(width: 6),
                statusTag,
              ],
            ],
          ),
        ),
        if (viewable)
          TButton(
            size: TButtonSize.extraSmall,
            variant: TButtonVariant.text,
            colorPreset: TButtonColorPreset.primary,
            onPressed: () => _openEvidence(
              p: p,
              f: f,
              actionId: server.id,
              submitKind: 'check-evidence',
              readOnly: true,
            ),
            child: const Text('查看'),
          ),
      ],
    );
  }
}
