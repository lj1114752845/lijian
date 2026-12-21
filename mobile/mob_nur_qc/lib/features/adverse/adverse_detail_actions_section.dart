part of 'adverse_detail_page.dart';

/// 整改措施卡片与证据查看（从详情页拆出，行为不变）。
extension _AdverseDetailActionsSectionUi on _AdverseDetailPageState {
  Future<void> _viewSubLine(AdverseEvent ev, AdverseAction a, AdverseSubLine line) async {
    if (!line.canView) {
      TToast.showText('该证据尚未填写', context: context);
      return;
    }
    AdverseEvidenceForm? form;
    for (final f in _vm.mergedEvidenceForms(a.id, a.evidenceForms)) {
      if (f.key == line.formKey) {
        form = f;
        break;
      }
    }
    if (form == null) {
      TToast.showText('该证据不存在', context: context);
      return;
    }
    final cfg = decodeAdverseConfig(form.config);
    if (cfg == null) {
      TToast.showText('该证据无表单', context: context);
      return;
    }
    final initial = parseEvidenceJson(form.data);
    if (initial == null) {
      TToast.showText('该证据尚未填写', context: context);
      return;
    }
    await openSheetPage(
      context,
      sheetCode: 'QC_ADVERSE_EVIDENCE',
      sheetName: form.name,
      mode: 'view',
      archiveOnly: true,
      sheetConfig: cfg,
      initialRecord: initial,
      adverseActionId: a.id,
      evidenceKey: form.key,
      submitKind: 'adverse-evidence',
      wardCode: ev.wardCode,
    );
  }

  Widget _subBrace(TThemeData td, {required bool first, required bool last}) {
    return CustomPaint(
      size: const Size(12, 22),
      painter: QcComboBracePainter(
        color: td.componentBorder,
        first: first,
        last: last,
      ),
    );
  }

  Widget _actionCard(TThemeData td, AdverseEvent ev, AdverseAction a) {
    final lines = _vm.actionSubLines(a);
    final canDelete = ev.status == 'IMPROVING' && a.status == qcWorkPending;
    final canFollow = ev.status == 'IMPROVING' && a.status == qcWorkDone;
    final combo = lines.length > 1;

    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: _card(td, [
        if (a.status == qcWorkPending && (a.followupNote ?? '').trim().isNotEmpty) ...[
          TText(
            '打回：${a.followupNote}',
            font: td.fontBodySmall,
            style: TextStyle(color: td.errorColor),
          ),
          const SizedBox(height: 4),
        ],
        TText(a.content, font: td.fontBodyLarge),
        const SizedBox(height: 4),
        TText(
          '${(a.ownerName ?? a.ownerEmpNo ?? '').trim()} · 计划 ${a.dueDate ?? ''}',
          font: td.fontBodySmall,
          style: TextStyle(color: td.textColorSecondary),
        ),
        const SizedBox(height: 6),
        Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Expanded(
              child: Wrap(
                spacing: 6,
                runSpacing: 4,
                children: [
                  qcTag(a.statusLabel, color: qcWorkStatusColor(a.status)),
                  if (canFollow)
                    qcTag('待随访 · 必评', color: TTagColorPreset.warning),
                  if ((a.followupResultLabel ?? a.followupResult ?? '')
                      .isNotEmpty)
                    qcTag(
                      a.status == qcWorkPending &&
                              (a.followupResult == 'INEFFECTIVE' ||
                                  a.followupResult == 'PARTIAL')
                          ? '打回 · ${a.followupResultLabel ?? a.followupResult}'
                          : '追踪 · ${a.followupResultLabel ?? a.followupResult}',
                    ),
                ],
              ),
            ),
            if (canFollow || canDelete)
              Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  if (canFollow)
                    TButton(
                      size: TButtonSize.extraSmall,
                      variant: TButtonVariant.fill,
                      colorPreset: TButtonColorPreset.primary,
                      onPressed: _busy
                          ? null
                          : () async {
                              const opts = [
                                ('EFFECTIVE', '有效'),
                                ('PARTIAL', '部分有效'),
                                ('INEFFECTIVE', '无效'),
                              ];
                              final result =
                                  await showHalfBottomListSheet<String>(
                                context: context,
                                subtitle: '随访结果（必选）',
                                options: [for (final o in opts) (o.$1, o.$2)],
                              );
                              if (result == null) return;
                              String? note;
                              if (result == 'PARTIAL' ||
                                  result == 'INEFFECTIVE') {
                                note = await _askText(
                                  '打回原因',
                                  hint: '必填',
                                  required: true,
                                  emptyMessage: '请填写打回原因',
                                );
                                if (note == null || note.trim().isEmpty) {
                                  return;
                                }
                              }
                              await _run(
                                () => _vm.followupActionApi(
                                  a.id,
                                  {
                                    'result': result,
                                    if (note != null) 'note': note,
                                  },
                                ),
                                ok: result == 'EFFECTIVE'
                                    ? '已标为有效'
                                    : '已打回，责任人需重新完成',
                              );
                            },
                      child: Text.rich(
                        TextSpan(
                          children: [
                            const TextSpan(text: '随访'),
                            TextSpan(
                              text: ' *',
                              style: TextStyle(
                                color: td.errorColor,
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  if (canFollow && canDelete) const SizedBox(width: 4),
                  if (canDelete)
                    TButton(
                      size: TButtonSize.extraSmall,
                      variant: TButtonVariant.text,
                      colorPreset: TButtonColorPreset.danger,
                      onPressed: _busy
                          ? null
                          : () async {
                              final returned = a.followupResult == 'PARTIAL' ||
                                  a.followupResult == 'INEFFECTIVE' ||
                                  (a.followupNote ?? '').trim().isNotEmpty;
                              final ok = await qcShowDialog<bool>(
                                context,
                                dialog: TDialog(
                                  title: const Text('删除措施'),
                                  content: Text(
                                    returned
                                        ? '该措施已打回，删除后责任人待办与已填证据一并清除。确定删除「${a.content}」？'
                                        : '确定删除「${a.content}」？',
                                  ),
                                  actions: const [
                                    TDialogAction(
                                      child: Text('取消'),
                                      result: false,
                                    ),
                                    TDialogAction(
                                      child: Text('删除'),
                                      role: TDialogActionRole.destructive,
                                      result: true,
                                    ),
                                  ],
                                ),
                              );
                              if (ok != true) return;
                              await _run(
                                () => _vm.deleteActionApi(a.id),
                                ok: '已删除',
                              );
                            },
                      child: const Text('删除'),
                    ),
                ],
              ),
          ],
        ),
        const SizedBox(height: 6),
        if (lines.isEmpty)
          Padding(
            padding: const EdgeInsets.only(top: 2),
            child: TText(
              '确认完成',
              font: td.fontBodySmall,
              style: TextStyle(color: td.textColorSecondary),
            ),
          )
        else
          for (var i = 0; i < lines.length; i++)
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  if (combo) ...[
                    _subBrace(
                      td,
                      first: i == 0,
                      last: i == lines.length - 1,
                    ),
                    const SizedBox(width: 4),
                  ],
                  Expanded(
                    child: Row(
                      children: [
                        Flexible(
                          child: TText(
                            lines[i].label,
                            font: td.fontBodySmall,
                          ),
                        ),
                        if (lines[i].kind == 'evidence' && lines[i].status == 1) ...[
                          const SizedBox(width: 6),
                          qcTag('草稿', color: TTagColorPreset.warning),
                        ] else if (lines[i].status == 2) ...[
                          const SizedBox(width: 6),
                          qcTag('已完成', color: TTagColorPreset.success),
                        ],
                      ],
                    ),
                  ),
                  if (lines[i].canView)
                    TButton(
                      size: TButtonSize.extraSmall,
                      variant: TButtonVariant.text,
                      colorPreset: TButtonColorPreset.primary,
                      onPressed: () => _viewSubLine(ev, a, lines[i]),
                      child: const Text('查看'),
                    ),
                ],
              ),
            ),
      ]),
    );
  }
}
