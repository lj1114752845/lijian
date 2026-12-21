import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 质控弹窗：统一右上角关闭（返回 null），避免业务页误用 [Navigator.pop] 把 go_router 栈弹空。
Future<T?> qcShowDialog<T>(
  BuildContext context, {
  required TDialog dialog,
  bool barrierDismissible = false,
  T? barrierResult,
}) {
  return TDialog.show<T>(
    context,
    dialog: TDialog(
      key: dialog.key,
      title: dialog.title,
      content: dialog.content,
      actions: dialog.actions,
      actionsWidget: dialog.actionsWidget,
      showCloseButton: true,
      closeButtonResult: dialog.closeButtonResult,
      semanticLabel: dialog.semanticLabel,
      actionsPadding: dialog.actionsPadding,
      actionSpacing: dialog.actionSpacing,
    ),
    barrierDismissible: barrierDismissible,
    barrierResult: barrierResult,
  );
}
