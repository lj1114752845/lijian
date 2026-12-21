part of 'qc_tasks_page.dart';

/// 质控待办：不良事件卡片的措施分组、打回信息与执行行。

class _AdverseEventCard extends ConsumerWidget {
  const _AdverseEventCard({
    required this.title,
    required this.meta,
    required this.measures,
    required this.allDone,
    required this.busyKey,
    required this.onRun,
  });

  final String title;
  final String meta;
  final List<QcAdverseMeasureGroup> measures;
  final bool allDone;
  final String? busyKey;
  final Future<void> Function(QcAdversePendingLine line) onRun;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final accent = Color(skin.error);
    return DecoratedBox(
      decoration: BoxDecoration(
        color: Color(skin.surface),
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: Color(skin.border), width: 0.5),
      ),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(10),
        child: IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Container(width: 3, color: accent),
              Expanded(
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(10, 10, 8, 8),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          const TTag(
                            '不良事件',
                            colorPreset: TTagColorPreset.danger,
                            variant: TTagVariant.light,
                            size: TTagSize.small,
                          ),
                          const SizedBox(width: 6),
                          Flexible(
                            child: Text(
                              title.isEmpty ? '不良事件' : title,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: allDone
                                    ? Color(skin.textMuted)
                                    : Color(skin.text),
                                fontWeight: allDone
                                    ? FontWeight.w500
                                    : FontWeight.w600,
                                fontSize: 14,
                              ),
                            ),
                          ),
                          if (allDone) ...[
                            const SizedBox(width: 6),
                            _DoneChip(),
                          ],
                        ],
                      ),
                      if (meta.isNotEmpty) ...[
                        const SizedBox(height: 2),
                        Text(
                          meta,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            color: Color(skin.textMuted),
                            fontSize: 12,
                          ),
                        ),
                      ],
                      for (var mi = 0; mi < measures.length; mi++) ...[
                        if (mi > 0)
                          Padding(
                            padding: const EdgeInsets.only(top: 8),
                            child: Divider(
                              height: 1,
                              color: Color(skin.border),
                            ),
                          ),
                        const SizedBox(height: 8),
                        _AdverseMeasureHeader(measure: measures[mi]),
                        for (var i = 0; i < measures[mi].lines.length; i++) ...[
                          if (i > 0) const SizedBox(height: 4),
                          _AdverseLineRow(
                            line: measures[mi].lines[i],
                            showBrace: measures[mi].lines.length > 1,
                            first: i == 0,
                            last: i == measures[mi].lines.length - 1,
                            busy: busyKey == measures[mi].lines[i].key,
                            onRun: () => onRun(measures[mi].lines[i]),
                          ),
                        ],
                      ],
                    ],
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _AdverseMeasureHeader extends StatelessWidget {
  const _AdverseMeasureHeader({required this.measure});

  final QcAdverseMeasureGroup measure;

  @override
  Widget build(BuildContext context) {
    final content = measure.content.isEmpty ? '整改措施' : measure.content;
    final td = context.tTheme;
    final returnChip = measure.returned
        ? '被打回${measure.returnLabel.isEmpty ? '' : ' · ${measure.returnLabel}'}'
        : null;
    return Padding(
      padding: const EdgeInsets.only(bottom: 4),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: 6,
            runSpacing: 4,
            children: [
              Text(
                '措施 · $content',
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  color: td.textColorSecondary,
                  fontSize: 12,
                  fontWeight: FontWeight.w500,
                ),
              ),
              if (returnChip != null)
                TTag(
                  returnChip,
                  colorPreset: TTagColorPreset.danger,
                  variant: TTagVariant.light,
                  size: TTagSize.small,
                  shape: TTagShape.round,
                ),
            ],
          ),
          if (measure.returned && measure.returnReason.isNotEmpty) ...[
            const SizedBox(height: 4),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
              decoration: BoxDecoration(
                color: td.warningColor.withValues(alpha: 0.14),
                borderRadius: BorderRadius.circular(6),
              ),
              child: Text(
                '打回原因：${measure.returnReason}',
                style: TextStyle(
                  color: td.warningColor,
                  fontSize: 12,
                  height: 1.35,
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _AdverseLineRow extends ConsumerWidget {
  const _AdverseLineRow({
    required this.line,
    required this.showBrace,
    required this.first,
    required this.last,
    required this.busy,
    required this.onRun,
  });

  final QcAdversePendingLine line;
  final bool showBrace;
  final bool first;
  final bool last;
  final bool busy;
  final VoidCallback onRun;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final actionLabel = line.done
        ? (line.kind == QcAdverseLineKind.evidence ? '查看' : null)
        : (line.kind == QcAdverseLineKind.evidence ? '填写' : '执行');
    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        if (showBrace)
          Padding(
            padding: const EdgeInsets.only(right: 6),
            child: CustomPaint(
              size: const Size(10, 28),
              painter: _BracePainter(
                color: Color(skin.border),
                first: first,
                last: last,
              ),
            ),
          ),
        Expanded(
          child: Row(
            children: [
              Flexible(
                child: Text(
                  line.title,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: line.done ? Color(skin.textMuted) : Color(skin.text),
                    fontWeight: line.done ? FontWeight.w500 : FontWeight.w600,
                    fontSize: 13,
                  ),
                ),
              ),
              if (line.done) ...[const SizedBox(width: 6), _DoneChip()],
            ],
          ),
        ),
        if (actionLabel != null) ...[
          const SizedBox(width: 6),
          TButton(
            size: TButtonSize.extraSmall,
            variant: line.done ? TButtonVariant.outline : TButtonVariant.fill,
            colorPreset: TButtonColorPreset.primary,
            onPressed: busy ? null : onRun,
            child: busy
                ? const SizedBox(
                    width: 14,
                    height: 14,
                    child: TLoading(size: 14),
                  )
                : Text(actionLabel),
          ),
        ],
      ],
    );
  }
}
