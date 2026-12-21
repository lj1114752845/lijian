part of 'check_plan_detail_page.dart';

/// 检查条目打分区 UI（从详情页按业务块拆出）。
extension _CheckPlanScoreSectionUi on _CheckPlanDetailPageState {
  Widget _scoreSectionCompact(
    TThemeData td,
    QcCheckPlan p,
    QcCheckRecord rec, {
    required ({num got, num max})? liveScore,
    required bool editing,
  }) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: TText('检查条目', font: td.fontTitleSmall)),
            if (liveScore != null)
              TText(
                '得分 ${_vm.fmtScore(liveScore.got)} / ${_vm.fmtScore(liveScore.max)}',
                font: td.fontBodySmall,
                style: TextStyle(
                  fontWeight: FontWeight.w600,
                  color: td.brandColor,
                ),
              ),
          ],
        ),
        if (editing) ...[
          const SizedBox(height: 4),
          TText(
            '检查项：①交证 → ②打分；自查项：等护理端交证后再打分。合格计满分，不合格/不适用不计分。',
            font: td.fontBodySmall,
            style: TextStyle(color: td.textColorSecondary),
          ),
          const SizedBox(height: 8),
          for (final s in rec.scores)
            Padding(
              padding: const EdgeInsets.only(bottom: 10),
              child: _scoreItemCard(td, p, s, editing: true),
            ),
        ] else ...[
          const SizedBox(height: 4),
          _box(
            td,
            [
              for (var i = 0; i < rec.scores.length; i++) ...[
                if (i > 0)
                  Divider(height: 1, thickness: 0.5, color: td.componentStroke),
                _scoreListRow(td, p, rec.scores[i]),
              ],
            ],
            dense: true,
          ),
        ],
      ],
    );
  }

  /// 整改/完成后：条目行（得分）+ 其下树形证据列表（可查看）。
  Widget _scoreListRow(TThemeData td, QcCheckPlan p, QcCheckScore s) {
    final resultLabel = (s.resultLabel ?? s.result ?? '未评').trim();
    final r = (s.result ?? '').toUpperCase();
    final Color resultColor;
    if (r == 'PASS') {
      resultColor = td.successColor;
    } else if (r == 'FAIL') {
      resultColor = td.errorColor;
    } else if (r == 'NA') {
      resultColor = td.textColorSecondary;
    } else {
      resultColor = td.textColorPlaceholder;
    }
    final forms = _vm.mergedEvidenceForms(s.id, s.evidenceForms);

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Expanded(
                child: TText(
                  s.itemContent,
                  font: td.fontBodyMedium,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              const SizedBox(width: 6),
              TText(
                '${_vm.fmtScore(s.score)}/${_vm.fmtScore(s.maxScore)}',
                font: td.fontBodySmall,
                style: TextStyle(
                  fontWeight: FontWeight.w700,
                  color: td.brandColor,
                ),
              ),
              const SizedBox(width: 4),
              TText(
                resultLabel,
                font: td.fontBodySmall,
                style: TextStyle(
                  fontWeight: FontWeight.w600,
                  color: resultColor,
                ),
              ),
            ],
          ),
          if (forms.isEmpty) ...[
            const SizedBox(height: 2),
            TText(
              '无需交证',
              font: td.fontBodySmall,
              style: TextStyle(color: td.textColorPlaceholder),
            ),
          ] else ...[
            for (var i = 0; i < forms.length; i++)
              _scoreEvidenceListLine(
                td,
                p,
                s,
                forms[i],
                first: i == 0,
              ),
          ],
        ],
      ),
    );
  }

  Widget _scoreEvidenceListLine(
    TThemeData td,
    QcCheckPlan p,
    QcCheckScore s,
    QcCheckEvidenceForm f, {
    required bool first,
  }) {
    final name = f.name.trim().isEmpty ? '整改证据' : f.name.trim();
    final labels = (f.labels ?? const <String>[])
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .join('、');
    final hint = labels.isEmpty ? '证据' : '证据 · $labels';
    final viewable = f.done == true || (f.data ?? '').trim().isNotEmpty;
    final Widget statusTag;
    if (f.status == 1) {
      statusTag = qcTag('草稿', color: TTagColorPreset.warning);
    } else if (f.status == 2 || viewable) {
      statusTag = qcTag('已完成', color: TTagColorPreset.defaultTheme);
    } else {
      statusTag = qcTag('待交', color: TTagColorPreset.warning);
    }

    return Padding(
      padding: EdgeInsets.only(top: first ? 2 : 4),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Expanded(
                child: TText(
                  name,
                  font: td.fontBodySmall,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              statusTag,
              if (viewable) ...[
                const SizedBox(width: 2),
                TButton(
                  size: TButtonSize.extraSmall,
                  variant: TButtonVariant.text,
                  colorPreset: TButtonColorPreset.primary,
                  style: const ButtonStyle(
                    visualDensity: VisualDensity.compact,
                    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                    minimumSize: WidgetStatePropertyAll(Size(0, 20)),
                    padding: WidgetStatePropertyAll(
                      EdgeInsets.symmetric(horizontal: 4),
                    ),
                  ),
                  onPressed: () => _openEvidence(
                    p: p,
                    f: f,
                    actionId: s.id,
                    submitKind: 'check-score-evidence',
                    readOnly: true,
                  ),
                  child: Text(
                    '查看证据',
                    style: TextStyle(
                      fontSize: (td.fontBodySmall?.size ?? 12),
                      height: 1.1,
                      fontWeight: FontWeight.w500,
                    ),
                  ),
                ),
              ],
            ],
          ),
          TText(
            hint,
            font: td.fontBodySmall,
            style: TextStyle(
              color: td.textColorSecondary,
              height: 1.25,
            ),
          ),
        ],
      ),
    );
  }

  Widget _scoreItemCard(
    TThemeData td,
    QcCheckPlan p,
    QcCheckScore s, {
    required bool editing,
  }) {
    final self = _vm.isSelfScore(s);
    final forms = _vm.mergedEvidenceForms(s.id, s.evidenceForms);
    final evidenceReady = _vm.scoreEvidenceReady(s);
    final selfPending = self && !evidenceReady;
    final d = _vm.scoreDrafts.putIfAbsent(
      s.itemId,
      () => CheckScoreDraft(result: s.result, remark: s.remark ?? ''),
    );
    _vm.syncScoreDraftCache();

    return _box(td, [
      Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          qcTag(
            s.itemRoleLabel.isNotEmpty ? s.itemRoleLabel : (self ? '自查项' : '检查项'),
            color: self ? TTagColorPreset.warning : TTagColorPreset.primary,
          ),
          const SizedBox(width: 8),
          Expanded(
            child: qcTextWithRequired(
              s.itemContent,
              required: s.required,
              font: td.fontTitleSmall,
              style: const TextStyle(fontWeight: FontWeight.w600),
            ),
          ),
          TText(
            () {
              final r = editing ? d.result : s.result;
              if ((r ?? '').toUpperCase() == 'PASS') {
                return '${_vm.fmtScore(s.maxScore)}/${_vm.fmtScore(s.maxScore)}';
              }
              if ((r ?? '').toUpperCase() == 'FAIL') {
                return '0/${_vm.fmtScore(s.maxScore)}';
              }
              if ((r ?? '').toUpperCase() == 'NA') {
                return '不计分';
              }
              return '满分 ${_vm.fmtScore(s.maxScore)}';
            }(),
            font: td.fontBodySmall,
            style: TextStyle(
              fontWeight: FontWeight.w600,
              color: td.brandColor,
            ),
          ),
        ],
      ),
      if (self) ...[
        const SizedBox(height: 8),
        DecoratedBox(
          decoration: BoxDecoration(
            color: td.bgColorSecondaryContainer,
            borderRadius: BorderRadius.circular(td.radiusDefault),
          ),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
            child: TText(
              evidenceReady
                  ? '自查证据已由护理端交齐，请质控打分'
                  : '自查由护理端责任人交证，质控端只打分、不可代填',
              font: td.fontBodySmall,
              style: TextStyle(color: td.textColorSecondary),
            ),
          ),
        ),
      ],
      if (forms.isNotEmpty) ...[
        const SizedBox(height: 10),
        qcTextWithRequired(
          self ? '病区证据' : '现场证据',
          required: true,
          font: td.fontBodySmall,
          style: TextStyle(
            fontWeight: FontWeight.w600,
            color: td.textColorSecondary,
          ),
        ),
        const SizedBox(height: 6),
        Wrap(
          spacing: 6,
          runSpacing: 6,
          children: [
            for (final f in forms)
              TButton(
                size: TButtonSize.small,
                variant: (!self && editing && f.done != true)
                    ? TButtonVariant.fill
                    : TButtonVariant.outline,
                colorPreset: (!self && editing && f.done != true)
                    ? TButtonColorPreset.primary
                    : (self && f.done != true)
                        ? TButtonColorPreset.danger
                        : TButtonColorPreset.defaultTheme,
                onPressed: () => _openScoreEvidence(
                  p: p,
                  s: s,
                  f: f,
                  editing: editing,
                ),
                child: Text(
                  self
                      ? (f.done == true ? '查看 · ${f.name}' : '待交证 · ${f.name}')
                      : (editing && f.done != true
                          ? '交证 · ${f.name}'
                          : '查看 · ${f.name}${f.done == true ? ' ' : ''}'),
                ),
              ),
          ],
        ),
      ],
      const SizedBox(height: 4),
      qcTextWithRequired(
        forms.isEmpty ? '评定结果' : '评定结果',
        required: s.required,
        font: td.fontBodySmall,
        style: TextStyle(
          fontWeight: FontWeight.w600,
          color: td.textColorSecondary,
        ),
      ),
      const SizedBox(height: 6),
      if (editing) ...[
        if (selfPending)
          TText(
            '待护理端交证后再打分',
            font: td.fontBodySmall,
            style: TextStyle(color: td.warningColor),
          )
        else ...[
          Row(
            children: [
              for (final o in checkResultOpts) ...[
                if (o != checkResultOpts.first) const SizedBox(width: 6),
                Expanded(
                  child: TButton(
                    size: TButtonSize.small,
                    variant: d.result == o.$1
                        ? TButtonVariant.fill
                        : TButtonVariant.outline,
                    colorPreset: d.result == o.$1
                        ? (o.$1 == 'FAIL'
                            ? TButtonColorPreset.danger
                            : TButtonColorPreset.primary)
                        : TButtonColorPreset.defaultTheme,
                    onPressed: () => _vm.setScoreResult(s.itemId, o.$1),
                    child: Text(o.$2),
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 6),
          TText(
            _vm.itemScoreHint(d.result, s.maxScore),
            font: td.fontBodySmall,
            style: TextStyle(
              fontWeight: FontWeight.w600,
              color: (d.result ?? '').toUpperCase() == 'FAIL'
                  ? td.errorColor
                  : td.brandColor,
            ),
          ),
        ],
        if (!selfPending) ...[
          const SizedBox(height: 10),
          TText(
            '备注（选填）',
            font: td.fontBodySmall,
            style: TextStyle(
              fontWeight: FontWeight.w600,
              color: td.textColorSecondary,
            ),
          ),
          const SizedBox(height: 6),
          GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: () => _editRemark(d),
            child: DecoratedBox(
              decoration: BoxDecoration(
                color: td.bgColorSecondaryContainer,
                borderRadius: BorderRadius.circular(td.radiusDefault),
                border: Border.all(color: td.componentStroke, width: 0.5),
              ),
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
                child: Row(
                  children: [
                    Expanded(
                      child: TText(
                        d.remark.trim().isEmpty ? '点击填写备注' : d.remark.trim(),
                        font: td.fontBodyMedium,
                        style: TextStyle(
                          color: d.remark.trim().isEmpty
                              ? td.textColorPlaceholder
                              : td.textColorPrimary,
                        ),
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                    Icon(
                      Icons.edit_outlined,
                      size: 18,
                      color: td.textColorPlaceholder,
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ] else
        TText(
          '${s.resultLabel ?? s.result ?? '未评'} · ${s.score}/${s.maxScore}'
          '${(s.remark ?? '').isNotEmpty ? ' · ${s.remark}' : ''}',
          font: td.fontBodyMedium,
        ),
    ]);
  }
}
