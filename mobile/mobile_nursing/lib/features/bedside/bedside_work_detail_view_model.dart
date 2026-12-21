import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';

final bedsideWorkDetailProvider = FutureProvider.autoDispose
    .family<Map<String, dynamic>, String>(
      (ref, workId) =>
          ref.watch(nursingRepositoryProvider).getBedsideWork(workId),
    );

String _detailText(Map<String, dynamic> item, String key) =>
    '${item[key] ?? ''}'.trim();

/// 启用项或已有执行事件的停用历史项；仅控制详情展示。
List<Map<String, dynamic>> visibleBedsideDetailSteps({
  required Iterable<Map<String, dynamic>> steps,
  required Iterable<Map<String, dynamic>> events,
}) {
  final executedActions = events
      .map((event) => _detailText(event, 'action').toUpperCase())
      .toSet();
  final visible =
      steps.where((step) {
        final action = _detailText(step, 'action').toUpperCase();
        return step['enabled'] != false || executedActions.contains(action);
      }).toList()..sort((a, b) {
        final left = int.tryParse(_detailText(a, 'sortNo')) ?? 0;
        final right = int.tryParse(_detailText(b, 'sortNo')) ?? 0;
        return left.compareTo(right);
      });
  return visible;
}
