import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/features/bedside/bedside_step_exec_view_model.dart';
import 'package:mobile_nursing/features/skin/skin_phase.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

import '../bedside/bedside_labels.dart';

/// 皮试执行：动作码 / 文书码均来自流程配置（currentAction / nextSheetCode），
/// 不写死 VERIFY/RESULT；有挂接文书的步骤走文书归档，否则走统一床旁步骤。
class SkinExecViewModel {
  SkinExecViewModel(this._ref);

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
      if (context.mounted) TToast.showText('当前作业不可操作', context: context);
      return;
    }
    final action = currentActionOf(work);
    if (action.isEmpty) {
      if (context.mounted) TToast.showText('当前无可执行动作', context: context);
      return;
    }
    // 只认当前步骤配置的文书码（VO.nextSheetCode）；勿回落 payload.sheetCode，
    // 否则核对步可能误开结果单、跳过当前配置步骤。
    final sheetCode = '${work['nextSheetCode'] ?? ''}'.trim();
    if (sheetCode.isNotEmpty) {
      await _submitSheetStep(context, work, id, sheetCode, onDone: onDone);
      return;
    }
    final actionName = '${work['nextActionName'] ?? ''}'.trim();
    final ok = await _ref
        .read(bedsideStepExecViewModelProvider)
        .run(
          context,
          work,
          action: action,
          title: '皮试',
          actionHint: actionName.isEmpty ? null : actionName,
          successText: actionName.isEmpty ? '已完成' : '$actionName完成',
        );
    if (ok) onDone();
  }

  /// 文书归档后由服务端按当前步骤完结并抽数出站，此处不再单独调结果接口。
  Future<void> _submitSheetStep(
    BuildContext context,
    Map<String, dynamic> work,
    String id,
    String sheetCode, {
    required void Function() onDone,
  }) async {
    final payload = work['payload'];
    final extra = payload is Map ? Map<String, dynamic>.from(payload) : null;
    final draftId = '${extra?['sheetRecordId'] ?? ''}'.trim();
    final cureNo = '${work['cureNo'] ?? ''}'.trim();
    final title = '${work['title'] ?? ''}'.trim();
    final actionName = '${work['nextActionName'] ?? ''}'.trim();

    if (!context.mounted) return;

    final saved = await openSheetPage(
      context,
      sheetCode: sheetCode,
      sheetName: title.isEmpty
          ? (actionName.isEmpty ? '皮试文书' : actionName)
          : title,
      cureNo: cureNo,
      accessPermission: Perm.clinicalBedside,
      recordId: draftId.isEmpty ? null : draftId,
      nurseTaskId: id,
      extraParams: extra,
      archiveOnly: true,
    );
    if (!saved || !context.mounted) return;
    onDone();
    if (context.mounted) {
      TToast.showSuccess(
        actionName.isEmpty ? '已提交' : '$actionName已提交',
        context: context,
      );
    }
  }
}

final skinExecViewModelProvider = Provider<SkinExecViewModel>((ref) {
  return SkinExecViewModel(ref);
});
