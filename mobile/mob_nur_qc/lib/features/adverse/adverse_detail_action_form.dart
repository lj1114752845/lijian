part of 'adverse_detail_page.dart';

/// 添加整改措施表单（从详情页拆出，行为不变）。
extension _AdverseDetailActionFormUi on _AdverseDetailPageState {
  Future<void> _addAction() async {
    final ev = ref.read(adverseDetailProvider(widget.id)).valueOrNull;
    late final ({
      List<QcUserLookup> rawUsers,
      List<String> actionPresets,
      List<String> assigneeRoles,
    }) lookups;
    try {
      lookups = await _vm.loadAddActionLookups(wardCode: ev?.wardCode);
    } on ApiException catch (e) {
      if (mounted) qcShowApiError(context, e);
      return;
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
      return;
    }
    if (!mounted) return;
    if ((ev?.wardCode ?? '').trim().isEmpty) {
      TToast.showText('事件无病区，无法指派', context: context);
      return;
    }
    if (lookups.rawUsers.isEmpty) {
      TToast.showText('本病区暂无职工，无法指派', context: context);
      return;
    }
    final users = _vm.buildAddActionAssignees(
      lookups.rawUsers,
      lookups.assigneeRoles,
    );
    if (users.isEmpty) {
      TToast.showText(
        '本病区职工未能匹配责任人角色配置，请检查 QC.ADVERSE_ASSIGNEE_ROLES',
        context: context,
      );
      return;
    }
    final actionPresets = lookups.actionPresets;

    final content = TextEditingController();
    String? ownerEmpNo;
    String? ownerName;
    String? ownerLabel;
    DateTime? dueDate;
    final pendingName = TextEditingController();
    final pendingParts = <String>{};
    final pendingSubs = <Map<String, dynamic>>[];
    var submitted = false;
    final done = Completer<void>();

    late final QcFormBottomSheetHandle sheetHandle;
    sheetHandle = showQcFormBottomSheet(
      context: context,
      title: '添加措施',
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
                        qcFieldLabel('措施内容', required: true),
                        qcDialogInput(
                          controller: content,
                          hintText: '措施组主题，可点快捷填',
                        ),
                        if (actionPresets.isNotEmpty) ...[
                          const SizedBox(height: 6),
                          Wrap(
                            spacing: 4,
                            runSpacing: 4,
                            children: [
                              for (final pre in actionPresets)
                                TButton(
                                  size: TButtonSize.extraSmall,
                                  variant: TButtonVariant.outline,
                                  onPressed: () =>
                                      setLocal(() => content.text = pre),
                                  child: Text(pre),
                                ),
                            ],
                          ),
                        ],
                        const SizedBox(height: 8),
                        qcFieldLabel('责任人', required: true),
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
                              setLocal(() {
                                ownerEmpNo = picked.empNo;
                                ownerName = picked.name;
                                ownerLabel = picked.label;
                              });
                            }
                          },
                          child: Text(ownerLabel ?? '本病区职工'),
                        ),
                        const SizedBox(height: 8),
                        qcFieldLabel('计划日'),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          onPressed: () async {
                            final r = await qcPickOptionalDate(
                              context,
                              title: '计划日',
                              current: dueDate,
                            );
                            if (r != null) setLocal(() => dueDate = r.date);
                          },
                          child: Text(
                            dueDate == null ? '选填' : formatDate(dueDate!),
                          ),
                        ),
                        const SizedBox(height: 12),
                        qcFieldLabel('证据子措施'),
                        qcDialogInput(
                          controller: pendingName,
                          hintText: '名称（选填）',
                        ),
                        const SizedBox(height: 8),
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
                          onPressed: () {
                            final name = pendingName.text.trim();
                            if (pendingParts.isEmpty) {
                              TToast.showText('证据至少勾选一项', context: context);
                              return;
                            }
                            if (pendingSubs.length >= 5) {
                              TToast.showText(
                                '一份措施最多 5 份证据',
                                context: context,
                              );
                              return;
                            }
                            const partLabels = {
                              'note': '说明',
                              'photo': '拍照',
                              'video': '视频',
                              'file': '附件',
                            };
                            final labels = [
                              for (final k in [
                                'note',
                                'photo',
                                'video',
                                'file',
                              ])
                                if (pendingParts.contains(k)) partLabels[k]!,
                            ];
                            final seq = pendingSubs.length + 1;
                            setLocal(() {
                              pendingSubs.add({
                                'key': 'evidence:$seq',
                                'kind': 'evidence',
                                'name': name,
                                'parts': pendingParts.toList(),
                                'label': name.isEmpty
                                    ? '证据（${labels.join('、')}）'
                                    : '$name（${labels.join('、')}）',
                              });
                              pendingParts.clear();
                              pendingName.clear();
                            });
                          },
                          child: const Text('加入'),
                        ),
                        const SizedBox(height: 8),
                        if (pendingSubs.isEmpty)
                          TText(
                            '尚未加入证据',
                            font: td.fontBodySmall,
                            style: TextStyle(color: td.textColorPlaceholder),
                          )
                        else
                          Wrap(
                            spacing: 6,
                            runSpacing: 4,
                            children: [
                              for (final s in pendingSubs)
                                qcTag(
                                  '${s['label']}',
                                  onClose: () => setLocal(
                                    () => pendingSubs.removeWhere(
                                      (e) => e['key'] == s['key'],
                                    ),
                                  ),
                                ),
                            ],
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
                            if (content.text.trim().isEmpty) {
                              TToast.showText('请填写措施内容', context: context);
                              return;
                            }
                            if ((ownerEmpNo ?? '').trim().isEmpty ||
                                (ownerName ?? '').trim().isEmpty) {
                              TToast.showText('请选择责任人', context: context);
                              return;
                            }
                            submitted = true;
                            sheetHandle.close();
                          },
                          child: const Text('添加措施'),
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

    final c = content.text.trim();
    final emp = (ownerEmpNo ?? '').trim();
    final name = (ownerName ?? '').trim();
    final due = dueDate == null ? null : formatDate(dueDate!);
    final subs = List<Map<String, dynamic>>.from(pendingSubs);
    content.dispose();
    pendingName.dispose();
    if (!submitted) return;
    if (!mounted) return;
    await _run(
      () => _vm.addActionApi(
        _vm.buildAddActionBody(
          content: c,
          ownerEmpNo: emp,
          ownerName: name,
          dueDate: due,
          pendingSubs: subs,
        ),
      ),
      ok: '已添加措施',
    );
  }
}
