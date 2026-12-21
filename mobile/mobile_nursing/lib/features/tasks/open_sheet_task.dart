import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 打开文书类护理任务；保存成功时调用 [onSaved]。
Future<void> openNurseSheetTask(
  BuildContext context,
  NurseTask task, {
  required void Function() onSaved,
}) async {
  final code = (task.sheetCode ?? '').trim();
  if (code.isEmpty) {
    if (context.mounted) TToast.showText('任务未指定文书', context: context);
    return;
  }
  final draftId = '${task.payload?['sheetRecordId'] ?? ''}'.trim();
  final saved = await openSheetPage(
    context,
    sheetCode: code,
    sheetName: task.title,
    cureNo: task.cureNo,
    accessPermission: Perm.clinicalTasks,
    recordId: draftId.isEmpty ? null : draftId,
    nurseTaskId: task.id,
    extraParams: task.payload,
  );
  if (saved) onSaved();
}
