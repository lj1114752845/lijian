import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/features/bedside/bedside_step_exec_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

import '../bedside/bedside_labels.dart';

/// 输液开始 / 结束：走统一床旁动作入口，动作码由流程配置给出。
class InfusionExecViewModel {
  InfusionExecViewModel(this._ref);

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
      if (context.mounted) TToast.showText('当前作业无可执行步骤', context: context);
      return;
    }
    final action = '${work['currentAction'] ?? ''}'.trim().toUpperCase();
    if (action.isEmpty) {
      if (context.mounted) TToast.showText('当前作业无可执行动作', context: context);
      return;
    }
    final actionName = '${work['nextActionName'] ?? ''}'.trim();
    final isStart = action == 'START';

    String? dripRate;
    String? pumpRate;
    // 步骤 ui_options.promptRates；缺省/false 不弹（多数医院关掉）
    if (isStart && work['promptRates'] == true) {
      final rates = await _promptRates(context);
      if (rates == null || !context.mounted) return;
      dripRate = rates.$1;
      pumpRate = rates.$2;
    }

    final ok = await _ref
        .read(bedsideStepExecViewModelProvider)
        .run(
          context,
          work,
          action: action,
          title: '输液',
          actionHint: actionName,
          dripRate: dripRate,
          pumpRate: pumpRate,
          successText: isStart ? '已开始输液' : '已结束输液',
        );
    if (ok) onDone();
  }

  Future<(String?, String?)?> _promptRates(BuildContext context) async {
    final dripCtrl = TextEditingController();
    final pumpCtrl = TextEditingController();
    final result = await showModalBottomSheet<(String?, String?)>(
      context: context,
      isScrollControlled: true,
      builder: (ctx) {
        final bottom = MediaQuery.viewInsetsOf(ctx).bottom;
        return Padding(
          padding: EdgeInsets.only(bottom: bottom),
          child: SafeArea(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 12),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const Text(
                    '滴速 / 泵速（可选）',
                    style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600),
                  ),
                  const SizedBox(height: 12),
                  TInput(controller: dripCtrl, hintText: '滴速'),
                  const SizedBox(height: 8),
                  TInput(controller: pumpCtrl, hintText: '泵速'),
                  const SizedBox(height: 12),
                  Row(
                    children: [
                      Expanded(
                        child: TButton(
                          variant: TButtonVariant.outline,
                          onPressed: () => Navigator.of(ctx).pop(null),
                          child: const Text('取消'),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: TButton(
                          colorPreset: TButtonColorPreset.primary,
                          onPressed: () {
                            final drip = dripCtrl.text.trim();
                            final pump = pumpCtrl.text.trim();
                            Navigator.of(ctx).pop((
                              drip.isEmpty ? null : drip,
                              pump.isEmpty ? null : pump,
                            ));
                          },
                          child: const Text('确认开始'),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
    dripCtrl.dispose();
    pumpCtrl.dispose();
    return result;
  }
}

final infusionExecViewModelProvider = Provider<InfusionExecViewModel>((ref) {
  return InfusionExecViewModel(ref);
});
