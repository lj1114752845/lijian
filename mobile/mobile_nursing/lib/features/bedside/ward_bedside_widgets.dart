import 'package:flutter/material.dart';
import 'package:mobile_nursing/features/bedside/bedside_row.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 床旁作业列表行：标题/类别/状态/床位 + 详情与执行按钮。
class BedsideWorkTile extends StatelessWidget {
  const BedsideWorkTile({
    super.key,
    required this.row,
    required this.bed,
    required this.onDetail,
    required this.onRun,
  });

  final BedsideRow row;
  final String bed;
  final VoidCallback onDetail;
  final VoidCallback onRun;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return Material(
      color: td.bgColorContainer,
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 10, 8, 10),
        decoration: BoxDecoration(
          border: Border(bottom: BorderSide(color: td.componentStroke, width: 0.5)),
        ),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  TText(
                    row.title,
                    font: td.fontTitleSmall,
                    style: TextStyle(
                      fontWeight: FontWeight.w600,
                      color: td.textColorPrimary,
                    ),
                  ),
                  const SizedBox(height: 2),
                  TText(
                    [
                      row.category.label,
                      row.statusLabel,
                      if (bed.isNotEmpty) bed,
                      if (row.cureNo.isNotEmpty) row.cureNo,
                    ].join(' · '),
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                ],
              ),
            ),
            TButton(
              size: TButtonSize.small,
              variant: TButtonVariant.outline,
              colorPreset: TButtonColorPreset.defaultTheme,
              onPressed: onDetail,
              child: const Text('详情'),
            ),
            if (row.canAct) ...[
              const SizedBox(width: 6),
              TButton(
                size: TButtonSize.small,
                variant: TButtonVariant.outline,
                colorPreset: TButtonColorPreset.primary,
                onPressed: onRun,
                child: Text(row.actionLabel),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// 顶栏筛选下拉项。
class BedsideFilterTile extends StatelessWidget {
  const BedsideFilterTile({
    super.key,
    required this.title,
    required this.selected,
    required this.onTap,
  });

  final String title;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return InkWell(
      onTap: onTap,
      child: Container(
        color: selected ? td.brandColorLight : null,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        child: Row(
          children: [
            Expanded(
              child: TText(
                title,
                font: td.fontBodyLarge,
                style: TextStyle(
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                  color: selected ? td.brandColor : td.textColorPrimary,
                ),
              ),
            ),
            if (selected) Icon(TIcons.check, size: 18, color: td.brandColor),
          ],
        ),
      ),
    );
  }
}
