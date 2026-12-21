import 'dart:async';

import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

const qcToolbarHeight = 48.0;

/// 单行顶栏：Tab 根页可不传 [title]；内部页标题单行省略，不换行。
class QcAppBar extends StatelessWidget implements PreferredSizeWidget {
  const QcAppBar({
    super.key,
    this.title,
    this.actions = const [],
    this.useDefaultBack = false,
  });

  /// 为空则不占位；内部页单行展示，过长省略。
  final String? title;
  final List<Widget> actions;
  final bool useDefaultBack;

  @override
  Size get preferredSize => const Size.fromHeight(qcToolbarHeight);

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final canPop = useDefaultBack || (ModalRoute.of(context)?.canPop ?? false);
    final titleText = (title ?? '').trim();
    final showTitle = titleText.isNotEmpty;
    // Scaffold 会把 statusBar 加进 appBar 最大高度；这里再 SafeArea，避免标题顶进系统栏。
    return Material(
      color: td.bgColorContainer,
      child: SafeArea(
        bottom: false,
        maintainBottomViewPadding: true,
        child: SizedBox(
          height: qcToolbarHeight,
          child: Row(
            children: [
              if (canPop)
                TButton(
                  size: TButtonSize.extraSmall,
                  variant: TButtonVariant.text,
                  shape: TButtonShape.square,
                  onPressed: () => Navigator.of(context).maybePop(),
                  icon: const Icon(TIcons.chevron_left, size: 20),
                )
              else
                const SizedBox(width: 8),
              if (showTitle) ...[
                Expanded(
                  child: TText(
                    titleText,
                    style: TextStyle(
                      fontWeight: FontWeight.w600,
                      color: td.textColorPrimary,
                      fontSize: 12,
                      height: 1.15,
                    ),
                    maxLines: 1,
                    softWrap: false,
                    overflow: TextOverflow.ellipsis,
                    textAlign: TextAlign.left,
                  ),
                ),
                const SizedBox(width: 8),
              ],
              if (actions.isNotEmpty)
                if (showTitle)
                  ConstrainedBox(
                    constraints: BoxConstraints(
                      maxWidth: MediaQuery.sizeOf(context).width * 0.42,
                    ),
                    child: ListView(
                      scrollDirection: Axis.horizontal,
                      reverse: true,
                      shrinkWrap: true,
                      padding: const EdgeInsets.only(right: 4),
                      children: [
                        for (final a in actions.reversed)
                          Center(child: a),
                      ],
                    ),
                  )
                else
                  Expanded(
                    child: ListView(
                      scrollDirection: Axis.horizontal,
                      reverse: true,
                      padding: const EdgeInsets.only(right: 4),
                      children: [
                        for (final a in actions.reversed)
                          Center(child: a),
                      ],
                    ),
                  )
              else if (!showTitle)
                const Spacer(),
            ],
          ),
        ),
      ),
    );
  }
}

/// 顶栏筛选（小字号）。
Widget qcFilterChip({
  required String label,
  required VoidCallback onTap,
}) {
  return TButton(
    size: TButtonSize.extraSmall,
    variant: TButtonVariant.text,
    colorPreset: TButtonColorPreset.primary,
    onPressed: onTap,
    child: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 72),
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
          ),
        ),
        const Icon(TIcons.chevron_down, size: 12),
      ],
    ),
  );
}

/// 顶栏主操作（新建 / 生成 / 保存）。
Widget qcTextAction({
  required String label,
  VoidCallback? onTap,
}) {
  return TButton(
    size: TButtonSize.extraSmall,
    variant: TButtonVariant.text,
    colorPreset: TButtonColorPreset.primary,
    onPressed: onTap,
    child: Text(
      label,
      style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
    ),
  );
}

/// [TActionSheet.showList] 的 Future 封装；取消返回 null，点选返回 [TdSheetPick]。
class TdSheetPick<T> {
  const TdSheetPick(this.value);
  final T value;
}

Future<TdSheetPick<T>?> pickFromActionSheet<T>({
  required BuildContext context,
  required String subtitle,
  required List<(T value, String label)> options,
}) async {
  T? picked;
  var selected = false;
  final done = Completer<void>();
  TActionSheet.showList<T>(
    context,
    subtitle: subtitle,
    cancelText: '取消',
    items: [
      for (final o in options) TActionSheetItem(value: o.$1, label: o.$2),
    ],
    onSelected: (it) {
      selected = true;
      picked = it.value;
    },
    onClosed: () {
      if (!done.isCompleted) done.complete();
    },
  );
  await done.future;
  dismissSoftKeyboard();
  if (!selected) return null;
  return TdSheetPick(picked as T);
}
