part of 'check_plan_detail_page.dart';

/// 整改问题区 UI（从详情页按业务块拆出）。
extension _CheckPlanIssueSectionUi on _CheckPlanDetailPageState {
  Widget _issueSectionHead(
    TThemeData td,
    QcCheckPlan p, {
    required bool editing,
    required bool improving,
  }) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              TText('整改问题', font: td.fontTitleSmall),
              if (editing) ...[
                const SizedBox(height: 2),
                TText(
                  '执行中只打分；提交后进入整改再添加问题',
                  font: td.fontBodySmall,
                  style: TextStyle(color: td.textColorSecondary),
                ),
              ] else if (improving &&
                  (p.assigneeEmpNo ?? '').trim().isNotEmpty) ...[
                const SizedBox(height: 2),
                TText(
                  '默认责任人：${p.assigneeName ?? p.assigneeEmpNo}（可改）',
                  font: td.fontBodySmall,
                  style: TextStyle(color: td.textColorSecondary),
                ),
              ],
            ],
          ),
        ),
        if (improving)
          TButton(
            size: TButtonSize.small,
            variant: TButtonVariant.outline,
            onPressed: _busy ? null : () => _addIssue(p),
            child: const Text('添加问题'),
          ),
      ],
    );
  }

  List<Widget> _issueSectionBody(
    TThemeData td,
    QcCheckPlan p,
    QcCheckRecord rec, {
    required bool editing,
    required bool improving,
  }) {
    if (editing) {
      return [
        TText(
          '提交打分后进入整改，再在本区添加问题',
          font: td.fontBodySmall,
          style: TextStyle(color: td.textColorSecondary),
        ),
      ];
    }
    if (_vm.issueDrafts.isEmpty && rec.issues.isEmpty) {
      return [
        TText(
          '暂无问题（可不添加，直接完成检查）',
          font: td.fontBodySmall,
          style: TextStyle(color: td.textColorSecondary),
        ),
      ];
    }
    return [
      for (var i = 0; i < _vm.issueDrafts.length; i++)
        Padding(
          padding: const EdgeInsets.only(bottom: 8),
          child: _issueCard(
            td,
            p,
            _vm.issueDrafts[i],
            server: () {
              final id = _vm.issueDrafts[i].id;
              if (id == null) return null;
              for (final x in rec.issues) {
                if (x.id == id) return x;
              }
              return null;
            }(),
            editing: editing,
            improving: improving,
            index: i,
          ),
        ),
    ];
  }
}
