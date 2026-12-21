import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_labels.dart';

final transfusionDetailProvider = FutureProvider.autoDispose
    .family<Map<String, dynamic>, String>(
      (ref, transfusionId) => ref
          .watch(nursingRepositoryProvider)
          .getTransfusionDetail(transfusionId),
    );

/// 与服务端 deriveNextAction 同口径：current_action 停用或为独立入口时，
/// 跳到 sortNo 更大的首个启用主链节点；终态不产生待执行节点。
String _detailText(Map<String, dynamic> item, String key) =>
    '${item[key] ?? ''}'.trim();

/// 启用项或当前血袋已执行的停用历史项；仅控制详情展示。
List<Map<String, dynamic>> visibleTransfusionDetailSteps({
  required Iterable<Map<String, dynamic>> steps,
  required Iterable<Map<String, dynamic>> caseEvents,
  required String bagId,
}) {
  final executedActions = caseEvents
      .where(
        (event) =>
            _detailText(event, 'category').toUpperCase() == 'BLOOD' &&
            _detailText(event, 'bagId') == bagId,
      )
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

String resolveTransfusionNextAction({
  required Map<String, dynamic> bag,
  required Iterable<Map<String, dynamic>> allSteps,
}) {
  final status = transfusionBagStatusCode(bag['status']);
  if (status == WorkStatus.done ||
      status == WorkStatus.cancelled ||
      status == WorkStatus.voided ||
      status == WorkStatus.doneCancelled) {
    return '';
  }
  String text(Map<String, dynamic> step, String key) => _detailText(step, key);
  int sortNo(Map<String, dynamic> step) =>
      int.tryParse(text(step, 'sortNo')) ?? 0;
  final current = text(bag, 'currentAction').toUpperCase();
  if (current.isEmpty) return '';
  final steps = allSteps.toList()
    ..sort((a, b) => sortNo(a).compareTo(sortNo(b)));
  final currentStep = steps
      .where((step) => text(step, 'action').toUpperCase() == current)
      .firstOrNull;
  if (currentStep == null) return '';
  if (currentStep['enabled'] != false && currentStep['isEntry'] != true) {
    return text(currentStep, 'action').toUpperCase();
  }
  for (final step in steps) {
    if (sortNo(step) <= sortNo(currentStep) ||
        step['enabled'] == false ||
        step['isEntry'] == true) {
      continue;
    }
    return text(step, 'action').toUpperCase();
  }
  return '';
}
