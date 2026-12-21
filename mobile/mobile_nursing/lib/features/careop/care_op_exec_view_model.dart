import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/features/bedside/bedside_step_exec_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

import '../bedside/bedside_labels.dart';

/// 护理治疗两类（CARE_OP / CARE_OP_SCAN）：走统一床旁步骤入口，扫码内容由流程配置驱动。
class CareOpExecViewModel {
  CareOpExecViewModel(this._ref);

  final Ref _ref;

  Future<void> run(
    BuildContext context,
    Map<String, dynamic> work, {
    required void Function() onDone,
  }) async {
    final id = '${work['id'] ?? ''}'.trim();
    if (id.isEmpty) {
      if (context.mounted) TToast.showText('作业号缺失', context: context);
      return;
    }
    if (!bedsideIsPending(work['status'])) {
      if (context.mounted) TToast.showText('当前作业不可完成', context: context);
      return;
    }
    final action = '${work['currentAction'] ?? ''}'.trim();
    final actionName = '${work['nextActionName'] ?? ''}'.trim();

    final ok = await _ref
        .read(bedsideStepExecViewModelProvider)
        .run(
          context,
          work,
          action: action,
          title: '护理治疗',
          actionHint: actionName,
          successText: '已完成',
        );
    if (ok) onDone();
  }
}

final careOpExecViewModelProvider = Provider<CareOpExecViewModel>((ref) {
  return CareOpExecViewModel(ref);
});
