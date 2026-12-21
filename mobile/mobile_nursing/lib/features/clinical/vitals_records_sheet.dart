import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_form_bottom_sheet.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 当前 Tab 的当日录入记录，从底部弹出。
void showVitalsRecordsSheet(
  BuildContext context, {
  required bool day,
  required String ymd,
  required List<VitalGroup> rows,
}) {
  final title = day ? '录入记录 · $ymd' : '录入记录 · $ymd（全天各时点）';
  final empty = day ? '当日暂无日项目录入' : '当日暂无体征录入';
  showNursingFormBottomSheet(
    context: context,
    title: title,
    heightFraction: 0.55,
    child: rows.isEmpty
        ? Center(child: TEmpty(emptyText: empty))
        : ListView(
            padding: const EdgeInsets.fromLTRB(8, 0, 8, 12),
            children: [
              TCellGroup(
                variant: TCellGroupVariant.card,
                cells: [
                  for (final g in rows)
                    TCell(
                      title: Text(
                        g.summary.isNotEmpty ? g.summary : formatDateTime(g.recordTime),
                      ),
                      subtitle: Text(
                        day
                            ? '${g.createName ?? ''} · ${formatDateTime(g.recordTime)}'
                            : '${g.latest ? '最新 · ' : ''}${g.createName ?? ''} · ${formatDateTime(g.recordTime)}',
                      ),
                    ),
                ],
              ),
            ],
          ),
  );
}
