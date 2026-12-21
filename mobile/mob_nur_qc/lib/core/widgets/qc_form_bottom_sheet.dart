import 'dart:math' as math;

import 'package:tdesign_flutter/tdesign_flutter.dart';

/// [showQcFormBottomSheet] 返回值，用于主动关闭。
class QcFormBottomSheetHandle {
  VoidCallback? _close;

  void close() => _close?.call();
}

/// 带输入的底部表单弹层（内置键盘避让）。
///
/// Flutter 3.41+ 的 [showModalBottomSheet] 不再自动按 IME 垫高；
/// edge-to-edge 下弹层内 [MediaQuery.viewInsets] 也常为 0 且不触发重建。
/// 这里用 [WidgetsBindingObserver] 读 View 级 insets，整层抬高。
///
/// 纯选择列表请继续用 [showHalfBottomListSheet]。
QcFormBottomSheetHandle showQcFormBottomSheet({
  required BuildContext context,
  required Widget child,
  String? title,
  double heightFraction = 0.5,
  double? height,
  VoidCallback? onClosed,
  String closeText = '关闭',
  bool useRootNavigator = true,
  bool useSafeArea = true,
  bool closeOnClickOverlay = true,
  Widget Function(BuildContext ctx, VoidCallback close)? headerBuilder,
}) {
  assert(
    title != null || headerBuilder != null,
    'showQcFormBottomSheet: 请传 title 或 headerBuilder',
  );

  final handle = QcFormBottomSheetHandle();
  final preferred = height ?? MediaQuery.sizeOf(context).height * heightFraction;

  showModalBottomSheet<void>(
    context: context,
    useRootNavigator: useRootNavigator,
    isScrollControlled: true,
    useSafeArea: useSafeArea,
    enableDrag: false,
    isDismissible: closeOnClickOverlay,
    backgroundColor: Colors.transparent,
    barrierColor: Colors.black54,
    builder: (sheetCtx) {
      handle._close = () {
        final nav = Navigator.of(sheetCtx);
        if (nav.canPop()) nav.pop();
      };
      final close = handle.close;
      final td = sheetCtx.tTheme;

      return _ImeLiftedSheet(
        preferredHeight: preferred,
        child: Material(
          color: td.bgColorContainer,
          elevation: 0,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(12)),
          clipBehavior: Clip.antiAlias,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              headerBuilder?.call(sheetCtx, close) ??
                  TPopupHeader(
                    title: Text(title!),
                    cancelButton: TButton(
                      size: TButtonSize.small,
                      variant: TButtonVariant.text,
                      onPressed: close,
                      child: Text(closeText),
                    ),
                  ),
              Expanded(child: child),
            ],
          ),
        ),
      );
    },
  ).whenComplete(() => onClosed?.call());

  return handle;
}

/// 按键盘高度抬高；高度取 preferred 与「屏高 − 键盘」的较小值。
class _ImeLiftedSheet extends StatefulWidget {
  const _ImeLiftedSheet({
    required this.preferredHeight,
    required this.child,
  });

  final double preferredHeight;
  final Widget child;

  @override
  State<_ImeLiftedSheet> createState() => _ImeLiftedSheetState();
}

class _ImeLiftedSheetState extends State<_ImeLiftedSheet>
    with WidgetsBindingObserver {
  double _kb = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _kb = _readKeyboardInset();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeMetrics() {
    final next = _readKeyboardInset();
    if ((next - _kb).abs() < 0.5) return;
    setState(() => _kb = next);
  }

  double _readKeyboardInset() {
    final views = WidgetsBinding.instance.platformDispatcher.views;
    if (views.isEmpty) return 0;
    // 取当前最大 bottom inset（多窗口时仍覆盖键盘）
    var maxPx = 0.0;
    var dpr = 1.0;
    for (final v in views) {
      final b = v.viewInsets.bottom;
      if (b > maxPx) {
        maxPx = b;
        dpr = v.devicePixelRatio;
      }
    }
    return maxPx / dpr;
  }

  @override
  Widget build(BuildContext context) {
    final mq = MediaQuery.viewInsetsOf(context).bottom;
    final kb = math.max(_kb, mq);
    final screenH = MediaQuery.sizeOf(context).height;
    final topSafe = MediaQuery.paddingOf(context).top;
    final maxH = math.max(160.0, screenH - kb - topSafe - 8);
    final sheetH = widget.preferredHeight.clamp(160.0, maxH);

    // 子树高度 = sheetH + kb；Modal 贴底布局，整层抬到键盘上方。
    return AnimatedPadding(
      duration: const Duration(milliseconds: 120),
      curve: Curves.easeOut,
      padding: EdgeInsets.only(bottom: kb),
      child: SizedBox(
        height: sheetH,
        width: double.infinity,
        child: widget.child,
      ),
    );
  }
}
