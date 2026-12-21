part of 'risk_detail_page.dart';

const _compactTextBtn = ButtonStyle(
  visualDensity: VisualDensity.compact,
  tapTargetSize: MaterialTapTargetSize.shrinkWrap,
  minimumSize: WidgetStatePropertyAll(Size(0, 22)),
  padding: WidgetStatePropertyAll(EdgeInsets.symmetric(horizontal: 4)),
);

/// 临床/加码措施行 UI（从详情页拆出，行为不变）。
extension _RiskDetailMeasureSectionUi on RiskDetailPage {
  Widget _clinicalMeasureRow(
    TThemeData td,
    BuildContext context,
    WidgetRef ref,
    RiskDetailVm vm,
    QcRiskClinicalMeasure m,
  ) {
    final meta = vm.clinicalMeta(m);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                TText(
                  m.itemName,
                  font: td.fontBodyMedium,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                ),
                if (meta.isNotEmpty) ...[
                  const SizedBox(height: 2),
                  TText(
                    meta,
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(width: 8),
          Wrap(
            spacing: 4,
            runSpacing: 4,
            crossAxisAlignment: WrapCrossAlignment.center,
            alignment: WrapAlignment.end,
            children: [
              if (m.defaultMeasure)
                qcTag('默认', color: TTagColorPreset.primary),
              qcTag(
                m.statusLabel,
                color: qcRiskClinicalStatusColor(
                  status: m.status,
                  executed: m.executed,
                ),
              ),
              if (m.canCancel)
                TButton(
                  size: TButtonSize.extraSmall,
                  variant: TButtonVariant.text,
                  style: _compactTextBtn,
                  onPressed: () async {
                    final ok = await qcShowDialog<bool>(
                      context,
                      dialog: TDialog(
                        title: const Text('取消临床措施'),
                        content: Text('确认取消「${m.itemName}」？将停止该项并取消未完成护理任务。'),
                        actions: const [
                          TDialogAction(child: Text('返回'), result: false),
                          TDialogAction(
                            child: Text('确认取消'),
                            role: TDialogActionRole.primary,
                            result: true,
                          ),
                        ],
                      ),
                    );
                    if (ok != true || !context.mounted) return;
                    await _run(
                      context,
                      ref,
                      () => vm.cancelRiskClinicalMeasure(m.itemId),
                      ok: '已取消临床措施',
                    );
                  },
                  child: Text(
                    '取消',
                    style: TextStyle(
                      fontSize: td.fontBodySmall?.size ?? 12,
                      height: 1.1,
                      color: td.textColorSecondary,
                    ),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _qcMeasureRow(
    TThemeData td,
    BuildContext context,
    WidgetRef ref,
    RiskDetailVm vm,
    QcRiskCase c,
    QcRiskMeasure m,
  ) {
    final meta = vm.qcMeasureMeta(m);
    final forms = m.evidenceForms ?? const <QcRiskEvidenceForm>[];
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    TText(
                      m.content,
                      font: td.fontBodyMedium,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                    ),
                    if (meta.isNotEmpty) ...[
                      const SizedBox(height: 2),
                      TText(
                        meta,
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.textColorSecondary),
                      ),
                    ],
                    if ((m.doneNote ?? '').trim().isNotEmpty &&
                        (m.status == qcWorkDone ||
                            m.status == qcWorkCancelled)) ...[
                      const SizedBox(height: 2),
                      TText(
                        '${m.status == qcWorkCancelled ? '取消说明' : '完成说明'}：${m.doneNote!.trim()}',
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.textColorSecondary),
                      ),
                    ],
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Wrap(
                spacing: 4,
                runSpacing: 4,
                crossAxisAlignment: WrapCrossAlignment.center,
                alignment: WrapAlignment.end,
                children: [
                  qcTag(
                    vm.measureStatusLabel(m),
                    color: qcWorkStatusColor(m.status),
                  ),
                  if (c.status == 'ACTIVE' && m.status == qcWorkPending)
                    TButton(
                      size: TButtonSize.extraSmall,
                      variant: TButtonVariant.text,
                      colorPreset: TButtonColorPreset.danger,
                      style: _compactTextBtn,
                      onPressed: () async {
                        final ok = await qcShowDialog<bool>(
                          context,
                          dialog: const TDialog(
                            title: Text('删除措施'),
                            content: Text('将取消对应护理任务，确认删除？'),
                            actions: [
                              TDialogAction(child: Text('取消'), result: false),
                              TDialogAction(
                                child: Text('删除'),
                                role: TDialogActionRole.primary,
                                result: true,
                              ),
                            ],
                          ),
                        );
                        if (ok != true || !context.mounted) return;
                        await _run(
                          context,
                          ref,
                          () => vm.deleteRiskMeasure(m.id),
                          ok: '已删除',
                        );
                      },
                      child: Text(
                        '删除',
                        style: TextStyle(
                          fontSize: td.fontBodySmall?.size ?? 12,
                          height: 1.1,
                        ),
                      ),
                    ),
                ],
              ),
            ],
          ),
          if (forms.isNotEmpty) ...[
            const SizedBox(height: 4),
            for (final f in forms)
              Padding(
                padding: const EdgeInsets.only(top: 2),
                child: Row(
                  children: [
                    Expanded(
                      child: TText(
                        f.name.trim().isEmpty ? '完成证据' : f.name.trim(),
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.textColorSecondary),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                    if (f.done == true || (f.data ?? '').trim().isNotEmpty)
                      TButton(
                        size: TButtonSize.extraSmall,
                        variant: TButtonVariant.text,
                        colorPreset: TButtonColorPreset.primary,
                        style: _compactTextBtn,
                        onPressed: () => _openEvidence(context, c, f),
                        child: Text(
                          '查看证据',
                          style: TextStyle(fontSize: td.fontBodySmall?.size ?? 12),
                        ),
                      ),
                  ],
                ),
              ),
          ],
        ],
      ),
    );
  }
}
