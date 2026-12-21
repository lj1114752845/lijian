part of 'qc_tasks_page.dart';

/// 质控待办列表：检查计划卡片、问题/自查分组与行组件，以及跨卡片复用的徽标与括号线。

class _DoneChip extends StatelessWidget {
  const _DoneChip();

  @override
  Widget build(BuildContext context) => const TTag(
    '已完成',
    colorPreset: TTagColorPreset.success,
    variant: TTagVariant.light,
    size: TTagSize.small,
    shape: TTagShape.round,
  );
}

class _CheckPlanCard extends ConsumerWidget {
  const _CheckPlanCard({
    required this.title,
    required this.meta,
    required this.kindLabel,
    required this.groups,
    required this.allDone,
    required this.busyKey,
    required this.onRun,
    required this.onRunSelf,
  });

  final String title;
  final String meta;
  final String kindLabel;
  final List<QcCheckDisplayGroup> groups;
  final bool allDone;
  final String? busyKey;
  final Future<void> Function(QcCheckPendingLine line) onRun;
  final Future<void> Function(QcCheckItemPendingLine line) onRunSelf;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final accent = Color(skin.age);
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
                          TTag(
                            kindLabel,
                            colorPreset: TTagColorPreset.primary,
                            variant: TTagVariant.light,
                            size: TTagSize.small,
                          ),
                          const SizedBox(width: 6),
                          Flexible(
                            child: Text(
                              title.isEmpty ? '检查计划' : title,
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
                      for (var gi = 0; gi < groups.length; gi++) ...[
                        if (gi > 0)
                          Padding(
                            padding: const EdgeInsets.only(top: 8),
                            child: Divider(
                              height: 1,
                              color: Color(skin.border),
                            ),
                          ),
                        const SizedBox(height: 8),
                        switch (groups[gi]) {
                          final QcCheckSelfGroup self => Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Padding(
                                padding: const EdgeInsets.only(bottom: 4),
                                child: Text(
                                  '自查 · ${self.itemContent.isEmpty ? '自查项' : self.itemContent}',
                                  maxLines: 2,
                                  overflow: TextOverflow.ellipsis,
                                  style: TextStyle(
                                    color: Color(skin.textMuted),
                                    fontSize: 12,
                                    fontWeight: FontWeight.w500,
                                  ),
                                ),
                              ),
                              for (var i = 0; i < self.lines.length; i++) ...[
                                if (i > 0) const SizedBox(height: 4),
                                _CheckSelfLineRow(
                                  line: self.lines[i],
                                  showBrace: self.lines.length > 1,
                                  first: i == 0,
                                  last: i == self.lines.length - 1,
                                  busy: busyKey == self.lines[i].key,
                                  onRun: () => onRunSelf(self.lines[i]),
                                ),
                              ],
                            ],
                          ),
                          final QcCheckIssueGroup issue => Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              _CheckIssueHeader(issue: issue),
                              for (var i = 0; i < issue.lines.length; i++) ...[
                                if (i > 0) const SizedBox(height: 4),
                                _CheckLineRow(
                                  line: issue.lines[i],
                                  showBrace: issue.lines.length > 1,
                                  first: i == 0,
                                  last: i == issue.lines.length - 1,
                                  busy: busyKey == issue.lines[i].key,
                                  onRun: () => onRun(issue.lines[i]),
                                ),
                              ],
                            ],
                          ),
                        },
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

class _CheckIssueHeader extends StatelessWidget {
  const _CheckIssueHeader({required this.issue});

  final QcCheckIssueGroup issue;

  @override
  Widget build(BuildContext context) {
    final content = issue.description.isEmpty ? '检查整改' : issue.description;
    final td = context.tTheme;
    final returnChip = issue.returned
        ? '被打回${issue.returnLabel.isEmpty ? '' : ' · ${issue.returnLabel}'}'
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
                '问题 · $content',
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
          if (issue.returned && issue.returnReason.isNotEmpty) ...[
            const SizedBox(height: 4),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
              decoration: BoxDecoration(
                color: td.warningColor.withValues(alpha: 0.14),
                borderRadius: BorderRadius.circular(6),
              ),
              child: Text(
                '打回原因：${issue.returnReason}',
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

class _CheckLineRow extends ConsumerWidget {
  const _CheckLineRow({
    required this.line,
    required this.showBrace,
    required this.first,
    required this.last,
    required this.busy,
    required this.onRun,
  });

  final QcCheckPendingLine line;
  final bool showBrace;
  final bool first;
  final bool last;
  final bool busy;
  final VoidCallback onRun;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final actionLabel = line.done
        ? (line.kind == QcCheckLineKind.evidence ? '查看' : null)
        : (line.kind == QcCheckLineKind.evidence ? '填写' : '执行');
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

class _CheckSelfLineRow extends ConsumerWidget {
  const _CheckSelfLineRow({
    required this.line,
    required this.showBrace,
    required this.first,
    required this.last,
    required this.busy,
    required this.onRun,
  });

  final QcCheckItemPendingLine line;
  final bool showBrace;
  final bool first;
  final bool last;
  final bool busy;
  final VoidCallback onRun;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final actionLabel = line.done ? '查看' : '填写';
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
        const SizedBox(width: 6),
        TButton(
          size: TButtonSize.extraSmall,
          variant: line.done ? TButtonVariant.outline : TButtonVariant.fill,
          colorPreset: TButtonColorPreset.primary,
          onPressed: busy ? null : onRun,
          child: busy
              ? const SizedBox(width: 14, height: 14, child: TLoading(size: 14))
              : Text(actionLabel),
        ),
      ],
    );
  }
}

class _BracePainter extends CustomPainter {
  _BracePainter({required this.color, required this.first, required this.last});

  final Color color;
  final bool first;
  final bool last;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..strokeWidth = 2
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.square;
    final x = 2.0;
    final top = first ? 2.0 : 0.0;
    final bottom = last ? size.height - 2 : size.height;
    canvas.drawLine(Offset(x, top), Offset(x, bottom), paint);
    if (first) {
      canvas.drawLine(Offset(x, top), Offset(size.width - 1, top), paint);
    }
    if (last) {
      canvas.drawLine(Offset(x, bottom), Offset(size.width - 1, bottom), paint);
    }
  }

  @override
  bool shouldRepaint(covariant _BracePainter oldDelegate) {
    return oldDelegate.color != color ||
        oldDelegate.first != first ||
        oldDelegate.last != last;
  }
}
