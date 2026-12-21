part of 'check_home_page.dart';

/// 新建检查计划表单（从首页拆出，行为不变）。
extension _CheckHomeCreateFormUi on _CheckHomePageState {
  Future<void> _createPlan() async {
    final vm = ref.read(checkHomeVmProvider.notifier);
    List<QcChecklist> lists = const [];
    List<QcDeptLookup> wards = const [];
    List<QcCheckAssigneeTpl> tpls = const [];
    List<String> assigneeRoles = const [];
    try {
      lists = await vm.listChecklists(enabledOnly: true);
      final depts = await vm.listDeptLookups();
      wards = depts.where((d) => d.type.toUpperCase() == 'WARD').toList();
      tpls = await vm.listCheckAssigneeTpls();
      assigneeRoles = await vm.listCheckAssigneeRoles();
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    }
    if (!mounted) return;
    if (lists.isEmpty) {
      TToast.showText('请先启用检查表', context: context);
      return;
    }

    var checklist = lists.first;
    final titleCtrl = TextEditingController();
    final remarkCtrl = TextEditingController();
    var plannedDate = DateTime.now();
    plannedDate = DateTime(plannedDate.year, plannedDate.month, plannedDate.day);
    final targets = <_PlanTargetRow>[_PlanTargetRow()];
    var submitted = false;
    final done = Completer<void>();

    Future<void> pickAssignee(_PlanTargetRow row, void Function(VoidCallback) setLocal) async {
      final ward = row.ward;
      if (ward == null) {
        TToast.showText('请先选择病区', context: context);
        return;
      }
      try {
        final users = await vm.listUserLookups(wardCode: ward.code);
        if (!mounted) return;
        final opts = buildAssigneeOptions(
          users,
          assigneeRoles,
          keepEmpNo: row.assignee?.empNo,
          labelStyle: QcAssigneeLabelStyle.nameRole,
        );
        if (opts.isEmpty) {
          TToast.showText('该病区无可用执行人', context: context);
          return;
        }
        final picked = await showHalfBottomListSheet<QcAssigneeOption>(
          context: context,
          subtitle: '选择执行人',
          options: [for (final o in opts) (o, o.label)],
        );
        if (picked != null) setLocal(() => row.assignee = picked);
      } on ApiException catch (e) {
        if (mounted) qcShowApiError(context, e);
      }
    }

    late final QcFormBottomSheetHandle sheetHandle;
    sheetHandle = showQcFormBottomSheet(
      context: context,
      title: '新建检查计划',
      heightFraction: 0.92,
      onClosed: () {
        if (!done.isCompleted) done.complete();
      },
      child: StatefulBuilder(
          builder: (context, setLocal) {
            final td = context.tTheme;
            Set<String> usedWards({int? except}) {
              final s = <String>{};
              for (var i = 0; i < targets.length; i++) {
                if (except != null && i == except) continue;
                final c = targets[i].ward?.code.trim() ?? '';
                if (c.isNotEmpty) s.add(c);
              }
              return s;
            }

            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(
                  child: SingleChildScrollView(
                    padding: EdgeInsets.fromLTRB(td.spacer2, 0, td.spacer2, td.spacer1),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        qcFieldLabel('检查表', required: true),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: () async {
                            final picked = await showHalfBottomListSheet<QcChecklist>(
                              context: context,
                              subtitle: '选择检查表',
                              options: [
                                for (final c in lists) (c, '${c.name}（${c.code}）'),
                              ],
                            );
                            if (picked != null) setLocal(() => checklist = picked);
                          },
                          child: Text('${checklist.name}（${checklist.code}）'),
                        ),
                        const SizedBox(height: 8),
                        qcFieldLabel('标题', required: true),
                        qcDialogInput(
                          controller: titleCtrl,
                          hintText: '如：全院卫生检查',
                        ),
                        const SizedBox(height: 8),
                        qcFieldLabel('计划日', required: true),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: () async {
                            final picked =
                                await qcPickDate(context, title: '计划日', initial: plannedDate);
                            if (picked != null) {
                              setLocal(() => plannedDate = picked);
                            }
                          },
                          child: Text(formatDate(plannedDate)),
                        ),
                        const SizedBox(height: 10),
                        qcFieldLabel('下发病区', required: true),
                        Row(
                          children: [
                            if (tpls.isNotEmpty) ...[
                              Expanded(
                                child: TButton(
                                  size: TButtonSize.small,
                                  variant: TButtonVariant.outline,
                                  onPressed: () async {
                                    final picked =
                                        await showHalfBottomListSheet<QcCheckAssigneeTpl>(
                                      context: context,
                                      subtitle: '调用模板',
                                      options: [
                                        for (final t in tpls)
                                          (t, '${t.name}（${t.itemCount}病区）'),
                                      ],
                                    );
                                    if (picked == null) return;
                                    try {
                                      final full =
                                          await vm.getCheckAssigneeTpl(picked.id);
                                      final its =
                                          full.items ?? const <QcCheckAssigneeTplItem>[];
                                      if (its.isEmpty) {
                                        if (context.mounted) {
                                          TToast.showText('模板无病区条目', context: context);
                                        }
                                        return;
                                      }
                                      setLocal(() {
                                        targets
                                          ..clear()
                                          ..addAll([
                                            for (final it in its)
                                              _PlanTargetRow()
                                                ..ward = _findWard(wards, it.wardCode)
                                                ..assignee = QcAssigneeOption(
                                                  empNo: it.assigneeEmpNo,
                                                  name: it.assigneeName,
                                                  label: it.assigneeName,
                                                ),
                                          ]);
                                      });
                                      if (context.mounted) {
                                        TToast.showSuccess(
                                          '已调用「${picked.name}」，可继续调整',
                                          context: context,
                                        );
                                      }
                                    } on ApiException catch (e) {
                                      if (context.mounted) {
                                        qcShowApiError(context, e);
                                      }
                                    }
                                  },
                                  child: const Text('调用模板'),
                                ),
                              ),
                              const SizedBox(width: 8),
                            ],
                            Expanded(
                              child: TButton(
                                size: TButtonSize.small,
                                variant: TButtonVariant.outline,
                                colorPreset: TButtonColorPreset.primary,
                                onPressed: () => setLocal(
                                  () => targets.add(_PlanTargetRow()),
                                ),
                                child: const Text('添加病区'),
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: 8),
                        for (var i = 0; i < targets.length; i++) ...[
                          DecoratedBox(
                            decoration: BoxDecoration(
                              border: Border.all(
                                color: td.componentStroke,
                                width: 0.5,
                              ),
                              borderRadius: BorderRadius.circular(td.radiusDefault),
                            ),
                            child: Padding(
                              padding: const EdgeInsets.fromLTRB(8, 8, 8, 8),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  Row(
                                    children: [
                                      Expanded(
                                        child: TText(
                                          '病区 ${i + 1}',
                                          font: td.fontBodySmall,
                                          style: TextStyle(
                                            color: td.textColorSecondary,
                                          ),
                                        ),
                                      ),
                                      if (targets.length > 1)
                                        TButton(
                                          size: TButtonSize.extraSmall,
                                          variant: TButtonVariant.text,
                                          colorPreset: TButtonColorPreset.danger,
                                          onPressed: () => setLocal(
                                            () => targets.removeAt(i),
                                          ),
                                          child: const Text('删除'),
                                        ),
                                    ],
                                  ),
                                  const SizedBox(height: 4),
                                  qcFieldLabel('病区', required: true),
                                  TButton(
                                    size: TButtonSize.small,
                                    variant: TButtonVariant.outline,
                                    onPressed: wards.isEmpty
                                        ? null
                                        : () async {
                                            final used = usedWards(except: i);
                                            final opts = [
                                              for (final w in wards)
                                                if (!used.contains(w.code) ||
                                                    targets[i].ward?.code == w.code)
                                                  (w, '${w.name}（${w.code}）'),
                                            ];
                                            if (opts.isEmpty) {
                                              TToast.showText(
                                                '没有可选病区',
                                                context: context,
                                              );
                                              return;
                                            }
                                            final picked =
                                                await showHalfBottomListSheet<
                                                    QcDeptLookup>(
                                              context: context,
                                              subtitle: '选择病区',
                                              options: opts,
                                            );
                                            if (picked != null) {
                                              setLocal(() {
                                                targets[i].ward = picked;
                                                targets[i].assignee = null;
                                              });
                                            }
                                          },
                                    child: Text(
                                      targets[i].ward == null
                                          ? '请选择'
                                          : '${targets[i].ward!.name}（${targets[i].ward!.code}）',
                                    ),
                                  ),
                                  const SizedBox(height: 6),
                                  qcFieldLabel('执行人', required: true),
                                  TButton(
                                    size: TButtonSize.small,
                                    variant: TButtonVariant.outline,
                                    onPressed: () =>
                                        pickAssignee(targets[i], setLocal),
                                    child: Text(
                                      targets[i].assignee?.label ?? '本病区职工',
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                          const SizedBox(height: 8),
                        ],
                        qcFieldLabel('备注'),
                        qcDialogInput(
                          controller: remarkCtrl,
                          hintText: '选填',
                          maxLines: 3,
                          minLines: 2,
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
                  child: Row(
                    children: [
                      Expanded(
                        child: TButton(
                          size: TButtonSize.medium,
                          variant: TButtonVariant.fill,
                          colorPreset: TButtonColorPreset.light,
                          onPressed: () => sheetHandle.close(),
                          child: const Text('取消'),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: TButton(
                          size: TButtonSize.medium,
                          variant: TButtonVariant.fill,
                          colorPreset: TButtonColorPreset.primary,
                          onPressed: () {
                            if (titleCtrl.text.trim().isEmpty) {
                              TToast.showText('请填写计划标题', context: context);
                              return;
                            }
                            final seen = <String>{};
                            for (final r in targets) {
                              final w = r.ward?.code.trim() ?? '';
                              final emp = r.assignee?.empNo.trim() ?? '';
                              if (w.isEmpty) {
                                TToast.showText('请为每一行选择病区', context: context);
                                return;
                              }
                              if (emp.isEmpty) {
                                TToast.showText(
                                  '请为每个病区指定执行人',
                                  context: context,
                                );
                                return;
                              }
                              if (!seen.add(w)) {
                                TToast.showText('病区重复：$w', context: context);
                                return;
                              }
                            }
                            submitted = true;
                            sheetHandle.close();
                          },
                          child: const Text('创建'),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            );
          },
      ),
    );
    await done.future;

    final title = titleCtrl.text.trim();
    final remark = remarkCtrl.text.trim();
    final payload = [
      for (final r in targets)
        {
          'wardCode': r.ward!.code,
          'assigneeEmpNo': r.assignee!.empNo,
          'assigneeName': r.assignee!.name,
        },
    ];
    titleCtrl.dispose();
    remarkCtrl.dispose();
    if (!submitted || !mounted) return;

    try {
      final result = await vm.createCheckPlan(vm.createPlanBody(
        checklistId: checklist.id,
        title: title,
        plannedDate: plannedDate,
        targets: payload,
        remark: remark,
      ));
      if (!mounted) return;
      TToast.showSuccess(
        result.planIds.length > 1
            ? '已下发检查组 ${result.batchNo}（${result.planIds.length} 个病区）'
            : '计划已创建',
        context: context,
      );
      ref.invalidate(checkPlansProvider);
      if (result.planIds.length == 1) {
        context.push('/check/plans/${result.planIds.first}');
      }
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
    }
  }
}
