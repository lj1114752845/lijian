import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog_input.dart';
import 'package:mob_nur_qc/core/widgets/qc_field_label.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 文本输入对话框。[required] 为 true 时未填点确定不关弹窗，标题旁标 *。
Future<String?> qcAskText(
  BuildContext context, {
  required String title,
  String hint = '',
  String initial = '',
  bool required = false,
  String emptyMessage = '请填写内容',
  String confirmText = '确定',
}) async {
  final ctrl = TextEditingController(text: initial);
  BuildContext? dialogCtx;
  final ok = await qcShowDialog<bool>(
    context,
    dialog: TDialog(
      title: required
          ? Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(title),
                qcRequiredStar(),
              ],
            )
          : Text(title),
      content: Builder(
        builder: (ctx) {
          dialogCtx = ctx;
          return qcDialogInput(
            controller: ctrl,
            hintText: hint.isEmpty && required ? '必填' : hint,
          );
        },
      ),
      actions: [
        const TDialogAction(child: Text('取消'), result: false),
        TDialogAction(
          child: Text(confirmText),
          role: TDialogActionRole.primary,
          closeOnPressed: false,
          onPressed: () {
            final ctx = dialogCtx;
            if (ctx == null || !ctx.mounted) return;
            if (required && ctrl.text.trim().isEmpty) {
              TToast.showText(emptyMessage, context: ctx);
              return;
            }
            Navigator.of(ctx).pop(true);
          },
        ),
      ],
    ),
  );
  final text = ctrl.text.trim();
  ctrl.dispose();
  if (ok != true) return null;
  return text;
}

/// 带校验的确认按钮：不通过则 Toast 并保持弹窗。
TDialogAction qcDialogConfirmAction({
  required String label,
  required BuildContext? Function() dialogContext,
  required String? Function() validate,
  Object? result = true,
  TDialogActionRole role = TDialogActionRole.primary,
}) {
  return TDialogAction(
    child: Text(label),
    role: role,
    closeOnPressed: false,
    onPressed: () {
      final ctx = dialogContext();
      if (ctx == null || !ctx.mounted) return;
      final err = validate();
      if (err != null) {
        TToast.showText(err, context: ctx);
        return;
      }
      Navigator.of(ctx).pop(result);
    },
  );
}
