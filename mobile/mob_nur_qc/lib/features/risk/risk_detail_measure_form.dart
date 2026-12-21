part of 'risk_detail_page.dart';

/// 加码措施表单（自定义 / 模板）（从详情页拆出，行为不变）。
extension _RiskDetailMeasureFormUi on RiskDetailPage {
  Future<void> _addMeasure(BuildContext context, WidgetRef ref, QcRiskCase c) async {
    if ((c.wardCode ?? '').trim().isEmpty) {
      TToast.showText('个案无病区，无法指派责任人', context: context);
      return;
    }
    final vm = _vm(ref);
    List<QcAssigneeOption> users;
    try {
      users = await vm.loadRiskAssignees(c);
    } on ApiException catch (e) {
      if (context.mounted) qcShowApiError(context, e);
      return;
    }
    if (!context.mounted) return;
    if (users.isEmpty) {
      TToast.showText(
        '本病区职工未能匹配责任人角色配置，请检查 QC.RISK_ASSIGNEE_ROLES',
        context: context,
      );
      return;
    }

    final content = TextEditingController();
    QcAssigneeOption? owner = () {
      final emp = (c.ownerEmpNo ?? '').trim();
      if (emp.isEmpty) return null;
      for (final u in users) {
        if (u.empNo == emp) return u;
      }
      return QcAssigneeOption(
        empNo: emp,
        name: (c.ownerName ?? '').trim().isEmpty ? emp : c.ownerName!.trim(),
        label: (c.ownerName ?? '').trim().isEmpty ? emp : c.ownerName!.trim(),
      );
    }();
    DateTime? dueDate;
    final evidenceName = TextEditingController(text: '完成证据');
    final evidenceParts = <String>{};
    BuildContext? dialogCtx;
    final ok = await qcShowDialog<bool>(
      context,
      dialog: TDialog(
        title: const Text('自定义措施'),
        content: StatefulBuilder(
          builder: (context, setLocal) {
            dialogCtx = context;
            return Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                qcFieldLabel('措施内容', required: true),
                TInput(controller: content, hintText: '必填'),
                const SizedBox(height: 8),
                qcFieldLabel('责任人'),
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.outline,
                  onPressed: () async {
                    final picked = await _pickAssignee(
                      context: context,
                      users: users,
                    );
                    if (picked != null) setLocal(() => owner = picked);
                  },
                  child: Text(owner?.label ?? '选填 · 本病区职工'),
                ),
                const SizedBox(height: 8),
                qcFieldLabel('到期日'),
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.outline,
                  onPressed: () async {
                    final r = await qcPickOptionalDate(
                      context,
                      title: '到期日',
                      current: dueDate,
                    );
                    if (r != null) setLocal(() => dueDate = r.date);
                  },
                  child: Text(
                    dueDate == null ? '选填' : formatDate(dueDate!),
                  ),
                ),
                const SizedBox(height: 8),
                qcFieldLabel('证据名称'),
                TInput(controller: evidenceName, hintText: '完成证据（可选）'),
                const SizedBox(height: 8),
                qcFieldLabel('完成证据'),
                Wrap(
                  spacing: 6,
                  runSpacing: 4,
                  children: [
                    for (final part in const [
                      ('note', '说明'),
                      ('photo', '拍照'),
                      ('video', '视频'),
                      ('file', '附件'),
                    ])
                      TButton(
                        size: TButtonSize.extraSmall,
                        variant: evidenceParts.contains(part.$1)
                            ? TButtonVariant.fill
                            : TButtonVariant.outline,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: () => setLocal(() {
                          if (evidenceParts.contains(part.$1)) {
                            evidenceParts.remove(part.$1);
                          } else {
                            evidenceParts.add(part.$1);
                          }
                        }),
                        child: Text(part.$2),
                      ),
                  ],
                ),
                const SizedBox(height: 6),
                Text(
                  '不勾选则护理端一键完成；勾选后须按项交证。',
                  style: TextStyle(
                    fontSize: 12,
                    color: Theme.of(context)
                        .textTheme
                        .bodySmall
                        ?.color
                        ?.withValues(alpha: 0.65),
                  ),
                ),
              ],
            );
          },
        ),
        actions: [
          const TDialogAction(child: Text('取消'), result: false),
          qcDialogConfirmAction(
            label: '添加',
            dialogContext: () => dialogCtx,
            validate: () =>
                content.text.trim().isEmpty ? '请填写措施内容' : null,
          ),
        ],
      ),
    );
    final text = content.text.trim();
    final emp = (owner?.empNo ?? '').trim();
    final name = (owner?.name ?? '').trim();
    final evName = evidenceName.text.trim();
    final parts = Set<String>.from(evidenceParts);
    content.dispose();
    evidenceName.dispose();
    if (ok != true || !context.mounted) return;
    await _run(
      context,
      ref,
      () async {
        await vm.addRiskMeasure({
          'content': text,
          if (emp.isNotEmpty) 'ownerEmpNo': emp,
          if (name.isNotEmpty) 'ownerName': name,
          if (dueDate != null) 'dueDate': formatDate(dueDate!),
          'evidenceReqs': parts.isEmpty
              ? <Map<String, dynamic>>[]
              : [
                  {
                    'name': evName.isEmpty ? '完成证据' : evName,
                    'requireNote': parts.contains('note'),
                    'requirePhoto': parts.contains('photo'),
                    'requireVideo': parts.contains('video'),
                    'requireFile': parts.contains('file'),
                  },
                ],
        });
      },
      ok: '已添加',
    );
  }

  Future<void> _appendTplMeasure(
    BuildContext context,
    WidgetRef ref,
    QcRiskCase c,
  ) async {
    final vm = _vm(ref);
    try {
      final tpls = await vm.listRiskTplItems();
      if (!context.mounted) return;
      if (tpls.isEmpty) {
        TToast.showText('无可用模板措施', context: context);
        return;
      }
      final available = tpls.where((t) => !t.blocked).toList();
      if (available.isEmpty) {
        TToast.showText('无可追加模板措施', context: context);
        return;
      }
      QcRiskTplItem? picked;
      final done = Completer<void>();
      TActionSheet.showList<QcRiskTplItem>(
        context,
        subtitle: '选择模板措施',
        cancelText: '取消',
        items: [
          for (final t in tpls)
            TActionSheetItem(
              value: t,
              // 对齐 PC：禁用项灰显，文案 name(原因)
              disabled: t.blocked,
              label: () {
                final base = t.itemName.isEmpty ? t.itemCode : t.itemName;
                final freq = (t.freq ?? '').trim();
                final withFreq = freq.isEmpty ? base : '$base（$freq）';
                final reason = t.blockReasonOrDefault;
                return reason.isEmpty ? withFreq : '$withFreq($reason)';
              }(),
            ),
        ],
        onSelected: (it) {
          if (it.disabled || it.value.blocked) return;
          picked = it.value;
        },
        onClosed: () {
          if (!done.isCompleted) done.complete();
        },
      );
      await done.future;
      dismissSoftKeyboard();
      if (picked == null || !context.mounted) return;
      if (picked!.blocked) {
        final reason = picked!.blockReasonOrDefault;
        TToast.showText(reason.isEmpty ? '该措施不可追加' : '该措施不可追加：$reason', context: context);
        return;
      }

      List<QcAssigneeOption> users = const [];
      if ((c.wardCode ?? '').trim().isNotEmpty) {
        try {
          users = await vm.loadRiskAssignees(c);
        } on ApiException catch (e) {
          if (context.mounted) qcShowApiError(context, e);
          return;
        }
      }
      if (!context.mounted) return;
      QcAssigneeOption? owner = () {
        final emp = (c.ownerEmpNo ?? '').trim();
        if (emp.isEmpty) return null;
        for (final u in users) {
          if (u.empNo == emp) return u;
        }
        return QcAssigneeOption(
          empNo: emp,
          name: (c.ownerName ?? '').trim().isEmpty ? emp : c.ownerName!.trim(),
          label: (c.ownerName ?? '').trim().isEmpty ? emp : c.ownerName!.trim(),
        );
      }();

      final assignOk = await qcShowDialog<bool>(
        context,
        dialog: TDialog(
          title: const Text('责任人（选填）'),
          content: StatefulBuilder(
            builder: (ctx, setLocal) {
              return Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  qcFieldLabel('责任人'),
                  TButton(
                    size: TButtonSize.small,
                    variant: TButtonVariant.outline,
                    onPressed: users.isEmpty
                        ? null
                        : () async {
                            final pickedOwner = await _pickAssignee(
                              context: ctx,
                              users: users,
                            );
                            if (pickedOwner != null) {
                              setLocal(() => owner = pickedOwner);
                            }
                          },
                    child: Text(
                      owner?.label ??
                          (users.isEmpty ? '无可选责任人' : '选填 · 本病区职工'),
                    ),
                  ),
                ],
              );
            },
          ),
          actions: const [
            TDialogAction(child: Text('跳过'), result: false),
            TDialogAction(
              child: Text('确定'),
              role: TDialogActionRole.primary,
              result: true,
            ),
          ],
        ),
      );
      if (!context.mounted) return;
      final emp = assignOk == true ? (owner?.empNo ?? '').trim() : '';
      final name = assignOk == true ? (owner?.name ?? '').trim() : '';
      await _run(
        context,
        ref,
        () async {
          await vm.appendRiskTplMeasure({
            'tplCode': picked!.tplCode,
            'itemCode': picked!.itemCode,
            if (emp.isNotEmpty) 'ownerEmpNo': emp,
            if (name.isNotEmpty) 'ownerName': name,
          });
        },
        ok: '已追加模板措施',
      );
    } on ApiException catch (e) {
      if (context.mounted) qcShowApiError(context, e);
    }
  }
}
