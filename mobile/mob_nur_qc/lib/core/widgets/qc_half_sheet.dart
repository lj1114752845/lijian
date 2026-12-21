import 'dart:async';
import 'dart:math' as math;

import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 底部半屏列表选择（长列表可滚）。
///
/// 在 [TDialog] 内打开时须用根 Navigator，并用句柄 [TPopupHandle.close] 关闭，
/// 避免 [Navigator.maybePop] 误关外层对话框。
Future<T?> showHalfBottomListSheet<T>({
  required BuildContext context,
  required String subtitle,
  required List<(T value, String label)> options,
  String cancelText = '取消',
  double maxHeightFraction = 0.5,
}) async {
  assert(maxHeightFraction > 0 && maxHeightFraction <= 1);
  if (options.isEmpty) return null;

  T? picked;
  final done = Completer<void>();
  final screenH = MediaQuery.sizeOf(context).height;
  final maxH = screenH * maxHeightFraction;
  const chrome = 44.0 + 8.0 + 56.0;
  final contentH = chrome + options.length * 56.0;
  final height = math.min(maxH, contentH).clamp(chrome + 56.0, maxH);

  late final TPopupHandle handle;
  handle = TPopup.show(
    context,
    useRootNavigator: true,
    options: TPopupOptions.bottom(
      height: height,
      useSafeArea: true,
      overlay: const TPopupOverlayConfig(
        showOverlay: true,
        closeOnClick: true,
      ),
      onClosed: () {
        if (!done.isCompleted) done.complete();
      },
      child: Builder(
        builder: (ctx) {
          final td = ctx.tTheme;
          return Column(
            children: [
              Container(
                width: double.infinity,
                padding: EdgeInsets.symmetric(
                  horizontal: td.spacer2,
                  vertical: td.spacer1,
                ),
                decoration: BoxDecoration(
                  border: Border(
                    bottom: BorderSide(color: td.componentStroke, width: 0.5),
                  ),
                ),
                child: TText(
                  subtitle,
                  font: td.fontBodyMedium,
                  textAlign: TextAlign.center,
                  style: TextStyle(color: td.textColorPlaceholder),
                ),
              ),
              Expanded(
                child: ListView.builder(
                  itemCount: options.length,
                  itemExtent: 56,
                  padding: EdgeInsets.zero,
                  itemBuilder: (context, index) {
                    final o = options[index];
                    return GestureDetector(
                      behavior: HitTestBehavior.opaque,
                      onTap: () {
                        picked = o.$1;
                        handle.close();
                      },
                      child: Container(
                        height: 56,
                        alignment: Alignment.center,
                        padding: EdgeInsets.symmetric(horizontal: td.spacer2),
                        decoration: BoxDecoration(
                          border: Border(
                            bottom: BorderSide(
                              color: td.componentStroke,
                              width: 0.5,
                            ),
                          ),
                        ),
                        child: TText(
                          o.$2,
                          font: td.fontBodyLarge,
                          textAlign: TextAlign.center,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                    );
                  },
                ),
              ),
              SizedBox(height: td.spacer),
              GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: () => handle.close(),
                child: Container(
                  height: 56,
                  alignment: Alignment.center,
                  color: td.bgColorContainer,
                  child: TText(
                    cancelText,
                    font: td.fontBodyLarge,
                    style: TextStyle(color: td.textColorPrimary),
                  ),
                ),
              ),
            ],
          );
        },
      ),
    ),
  );
  await done.future;
  dismissSoftKeyboard();
  return picked;
}
