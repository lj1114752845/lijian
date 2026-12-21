import 'dart:async';

import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/bedside/bedside_row.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 多命中消歧：后端把同条码的开放作业作为 candidates 返回，这里让护士选一条。
/// 返回选中的作业 id；未选择时返回空串。
Future<String> pickBedsideMatchCandidate(
  BuildContext context,
  Map<String, dynamic> hit,
) async {
  final raw = hit['candidates'];
  final list = (raw is List ? raw : const [])
      .whereType<Map>()
      .map((e) => e.cast<String, dynamic>())
      .where((e) => '${e['id'] ?? ''}'.trim().isNotEmpty)
      .toList();
  if (list.isEmpty) return '';
  if (!context.mounted) return '';
  var picked = '';
  final done = Completer<String>();
  TActionSheet.showList<String>(
    context,
    subtitle: '同一条码命中多条作业，请按计划时间确认',
    cancelText: '取消',
    items: [
      for (final c in list)
        TActionSheetItem(
          value: '${c['id'] ?? ''}'.trim(),
          label: '${c['title'] ?? ''}'.trim().isEmpty
              ? '待执行作业'
              : '${c['title']}'.trim(),
          subtitle: () {
            final action =
                '${c['currentActionName'] ?? c['currentAction'] ?? ''}'.trim();
            final plan = formatDateTime('${c['planTime'] ?? ''}'.trim());
            final status = bedsideWorkStatusLabel(c['status'], work: c);
            final parts = [
              if (action.isNotEmpty) action,
              if (status.isNotEmpty) status,
            ];
            if (plan.isNotEmpty) parts.add('计划 $plan');
            return parts.isEmpty ? '无计划时间' : parts.join(' · ');
          }(),
        ),
    ],
    onSelected: (item) => picked = item.value,
    onClosed: () => done.complete(picked),
  );
  return done.future;
}

/// 扫码命中的作业执行前确认，展示类别/任务/操作/病人/条码/提醒。
Future<bool?> confirmBedsideMatchedWork(
  BuildContext context, {
  required BedsideRow row,
  required List<BedPatient> patients,
}) {
  final bed = bedsideBedLabel(patients, row.cureNo);
  final barcode = '${row.raw['barcode'] ?? row.raw['_matchedBarcode'] ?? ''}'
      .trim();
  final overdue = bedsideOverdueLabel(row.raw);
  final td = context.tTheme;
  final lines = <(String, String)>[
    ('类别', row.category.label),
    ('任务', row.title),
    (
      '操作',
      row.actionLabel.isEmpty
          ? row.statusLabel
          : '${row.statusLabel} · ${row.actionLabel}',
    ),
    if (bed.isNotEmpty) ('病人', bed),
    if (barcode.isNotEmpty) ('条码', barcode),
    if (overdue.isNotEmpty) ('提醒', overdue),
  ];
  return TDialog.show<bool>(
    context,
    barrierDismissible: true,
    dialog: TDialog(
      title: const Text('确认匹配结果'),
      content: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            for (final r in lines) ...[
              Text(
                r.$1,
                style: TextStyle(
                  fontSize: 12,
                  color: td.textColorSecondary,
                  height: 1.3,
                ),
              ),
              const SizedBox(height: 2),
              Text(
                r.$2,
                style: const TextStyle(
                  fontSize: 15,
                  fontWeight: FontWeight.w600,
                  height: 1.35,
                ),
              ),
              const SizedBox(height: 10),
            ],
          ],
        ),
      ),
      actions: [
        const TDialogAction(child: Text('取消'), result: false),
        TDialogAction(
          child: Text('确认${row.actionLabel.isEmpty ? '执行' : row.actionLabel}'),
          role: TDialogActionRole.primary,
          result: true,
        ),
      ],
    ),
  );
}
