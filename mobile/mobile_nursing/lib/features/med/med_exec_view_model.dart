import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/features/bedside/bedside_step_exec_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

import '../bedside/bedside_labels.dart';

/// 用药（口服/注射）：走统一床旁动作入口，动作码由流程配置给出。
class MedExecViewModel {
  MedExecViewModel(this._ref);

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
          title: '用药',
          actionHint: actionName,
          successText: '已完成',
        );
    if (ok) onDone();
  }
}

final medExecViewModelProvider = Provider<MedExecViewModel>((ref) {
  return MedExecViewModel(ref);
});
