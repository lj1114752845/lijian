part of 'check_plan_detail_page.dart';

/// 添加整改问题表单（从详情页拆出，行为不变）。
extension _CheckPlanAddIssueFormUi on _CheckPlanDetailPageState {
  Future<void> _addIssue(QcCheckPlan p) async {
    if (p.status != 'IMPROVING') {
      TToast.showText('请先提交打分，进入整改后再添加问题', context: context);
      return;
    }
    final scores = p.record?.scores ?? const <QcCheckScore>[];
    if (scores.isEmpty) {
      TToast.showText('暂无检查条目，无法关联', context: context);
      return;
    }
    late final List<QcAssigneeOption> users;
    try {
      users = await _vm.loadCheckAssignees(p);
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
      return;
    }
    if (!mounted) return;
    if ((p.wardCode ?? '').trim().isEmpty) {
      TToast.showText('计划无病区，无法指派责任人', context: context);
      return;
    }
    if (users.isEmpty) {
      TToast.showText(
        '本病区职工未能匹配责任人角色配置，请检查 QC.CHECK_ASSIGNEE_ROLES',
        context: context,
      );
      return;
    }

    final desc = TextEditingController();
    final pendingName = TextEditingController();
    int? itemId;
    var severity = 'MINOR';
    QcAssigneeOption? owner = () {
      final emp = (p.assigneeEmpNo ?? '').trim();
      if (emp.isEmpty) return null;
      for (final u in users) {
        if (u.empNo == emp) return u;
      }
      return QcAssigneeOption(
        empNo: emp,
        name: (p.assigneeName ?? '').trim().isEmpty ? emp : p.assigneeName!.trim(),
        label: (p.assigneeName ?? '').trim().isEmpty ? emp : p.assigneeName!.trim(),
      );
    }();
    DateTime? dueDate;
    final pendingParts = <String>{};
    final pendingSubs = <CheckEvidenceReqDraft>[];
    var submitted = false;
    final done = Completer<void>();

    late final QcFormBottomSheetHandle sheetHandle;
    sheetHandle = showQcFormBottomSheet(
      context: context,
      title: '添加问题',
      heightFraction: 0.72,
      onClosed: () {
        if (!done.isCompleted) done.complete();
      },
      child: StatefulBuilder(
          builder: (context, setLocal) {
            final td = context.tTheme;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(
                  child: SingleChildScrollView(
                    padding: EdgeInsets.fromLTRB(
                      td.spacer2,
                      0,
                      td.spacer2,
                      td.spacer1,
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        qcFieldLabel('关联条目', required: true),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: () async {
                            final picked = await showHalfBottomListSheet<int>(
                              context: context,
                              subtitle: '选择关联条目',
                              options: [
                                for (final s in scores)
                                  (
                                    s.itemId,
                                    _vm.itemLabel(p, s.itemId),
                                  ),
                              ],
                            );
                            if (picked != null) setLocal(() => itemId = picked);
                          },
                          child: Text(
                            itemId == null
                                ? '选择条目'
                                : _vm.itemLabel(p, itemId),
                          ),
                        ),
                        const SizedBox(height: 8),
                        qcFieldLabel('严重程度', required: true),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: () async {
                            final picked =
                                await showHalfBottomListSheet<String>(
                              context: context,
                              subtitle: '严重程度',
                              options: [
                                for (final o in checkSeverityOpts) (o.$1, o.$2),
                              ],
                            );
                            if (picked != null) {
                              setLocal(() => severity = picked);
                            }
                          },
                          child: Text(
                            checkSeverityOpts
                                .firstWhere((e) => e.$1 == severity)
                                .$2,
                          ),
                        ),
                        const SizedBox(height: 8),
                        qcFieldLabel('问题描述', required: true),
                        qcDialogInput(controller: desc, hintText: '填写问题描述'),
                        const SizedBox(height: 8),
                        qcFieldLabel('整改责任人', required: true),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: () async {
                            final picked =
                                await showHalfBottomListSheet<QcAssigneeOption>(
                              context: context,
                              subtitle: '选择责任人',
                              options: [
                                for (final u in users) (u, u.label),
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
                            if (r != null) setLocal(() => dueDate = r.date);
                          },
                          child: Text(
                            dueDate == null ? '选填' : formatDate(dueDate!),
                          ),
                        ),
                        const SizedBox(height: 12),
                        TText(
                          '整改证据（可选；不填则责任人确认完成）',
                          font: td.fontBodySmall,
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                        // 与 PC 一致：已加条目在上，录入入口在底部「添加证据」
                        if (pendingSubs.isNotEmpty) ...[
                          const SizedBox(height: 6),
                          Wrap(
                            spacing: 6,
                            runSpacing: 6,
                            children: [
                              for (var i = 0; i < pendingSubs.length; i++)
                                DecoratedBox(
                                  decoration: BoxDecoration(
                                    color: td.bgColorSecondaryContainer,
                                    borderRadius: BorderRadius.circular(
                                      td.radiusDefault,
                                    ),
                                    border: Border.all(
                                      color: td.componentStroke,
                                      width: 0.5,
                                    ),
                                  ),
                                  child: Padding(
                                    padding: const EdgeInsets.only(
                                      left: 10,
                                      right: 4,
                                      top: 4,
                                      bottom: 4,
                                    ),
                                    child: Row(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        Flexible(
                                          child: TText(
                                            pendingSubs[i].label,
                                            font: td.fontBodySmall,
                                          ),
                                        ),
                                        TButton(
                                          size: TButtonSize.extraSmall,
                                          variant: TButtonVariant.text,
                                          colorPreset:
                                              TButtonColorPreset.danger,
                                          onPressed: () {
                                            final idx = i;
                                            setLocal(
                                              () => pendingSubs.removeAt(idx),
                                            );
                                          },
                                          child: const Text('删除'),
                                        ),
                                      ],
                                    ),
                                  ),
                                ),
                            ],
                          ),
                        ],
                        const SizedBox(height: 8),
                        qcDialogInput(
                          controller: pendingName,
                          hintText: '名称（选填）',
                        ),
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 6,
                          runSpacing: 4,
                          children: [
                            for (final part in checkEvidencePartOpts)
                              TButton(
                                size: TButtonSize.extraSmall,
                                variant: pendingParts.contains(part.$1)
                                    ? TButtonVariant.fill
                                    : TButtonVariant.outline,
                                colorPreset: TButtonColorPreset.primary,
                                onPressed: () => setLocal(() {
                                  if (pendingParts.contains(part.$1)) {
                                    pendingParts.remove(part.$1);
                                  } else {
                                    pendingParts.add(part.$1);
                                  }
                                }),
                                child: Text(part.$2),
                              ),
                          ],
                        ),
                        const SizedBox(height: 8),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          colorPreset: TButtonColorPreset.primary,
                          onPressed: () {
                            if (pendingParts.isEmpty) {
                              TToast.showText(
                                '证据至少勾选一项',
                                context: context,
                              );
                              return;
                            }
                            if (pendingSubs.length >= 5) {
                              TToast.showText(
                                '一个问题最多 5 份证据',
                                context: context,
                              );
                              return;
                            }
                            final name = pendingName.text.trim();
                            if (name.length > 100) {
                              TToast.showText(
                                '子项名称过长',
                                context: context,
                              );
                              return;
                            }
                            final labels = [
                              for (final o in checkEvidencePartOpts)
                                if (pendingParts.contains(o.$1)) o.$2,
                            ];
                            setLocal(() {
                              pendingSubs.add(
                                CheckEvidenceReqDraft(
                                  name: name,
                                  parts: {...pendingParts},
                                  label: name.isEmpty
                                      ? '证据（${labels.join('、')}）'
                                      : '$name（${labels.join('、')}）',
                                ),
                              );
                              pendingParts.clear();
                              pendingName.clear();
                            });
                          },
                          child: const Text('添加证据'),
                        ),
                      ],
                    ),
                  ),
                ),
                Padding(
                  padding: EdgeInsets.fromLTRB(
                    td.spacer2,
                    td.spacer1,
                    td.spacer2,
                    td.spacer2,
                  ),
                  child: TButton(
                    size: TButtonSize.large,
                    variant: TButtonVariant.fill,
                    colorPreset: TButtonColorPreset.primary,
                    onPressed: () {
                      if (itemId == null) {
                        TToast.showText('请选择关联条目', context: context);
                        return;
                      }
                      if (desc.text.trim().isEmpty) {
                        TToast.showText('请填写问题描述', context: context);
                        return;
                      }
                      if (owner == null || owner!.empNo.trim().isEmpty) {
                        TToast.showText('请指定整改责任人', context: context);
                        return;
                      }
                      submitted = true;
                      sheetHandle.close();
                    },
                    child: const Text('添加'),
                  ),
                ),
              ],
            );
          },
      ),
    );
    await done.future;
    final description = desc.text.trim();
    final pickedItemId = itemId;
    final pickedOwner = owner;
    final pickedSev = severity;
    final pickedDue = dueDate;
    final pickedSubs = List<CheckEvidenceReqDraft>.from(pendingSubs);
    desc.dispose();
    pendingName.dispose();
    if (!submitted || !mounted) return;
    await _run(
      () => _vm.createIssueApi(
            _vm.createIssueBody(
              itemId: pickedItemId,
              description: description,
              severity: pickedSev,
              ownerEmpNo: pickedOwner?.empNo,
              ownerName: pickedOwner?.name,
              dueDate: pickedDue,
              evidenceReqs: pickedSubs,
            ),
          ),
      ok: '已添加整改问题',
    );
  }
}
