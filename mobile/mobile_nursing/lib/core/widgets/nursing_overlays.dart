import 'dart:async';

import 'package:mobile_nursing/core/utils/keyboard_dismiss.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 动作面板选值；关闭后 [dismissSoftKeyboard]。
Future<T?> pickFromActionSheet<T>({
  required BuildContext context,
  required String subtitle,
  required List<(T value, String label)> options,
  String cancelText = '取消',
}) async {
  if (options.isEmpty) return null;
  T? picked;
  final done = Completer<void>();
  TActionSheet.showList<T>(
    context,
    subtitle: subtitle,
    cancelText: cancelText,
    items: [
      for (final o in options) TActionSheetItem(value: o.$1, label: o.$2),
    ],
    onSelected: (it) => picked = it.value,
    onClosed: () {
      if (!done.isCompleted) done.complete();
    },
  );
  await done.future;
  dismissSoftKeyboard();
  return picked;
}

/// 选项较多的选择弹层：限高并内部滚动，避免选项过多时弹层顶出屏幕。
/// 选中返回对应值，点取消/蒙层/返回键返回 null。
Future<T?> pickFromScrollableSheet<T>({
  required BuildContext context,
  required String title,
  String? subtitle,
  required List<(T value, String label)> options,
  String cancelText = '取消',
  double heightFraction = 0.7,
}) async {
  if (options.isEmpty) return null;
  final picked = await showModalBottomSheet<T>(
    context: context,
    useRootNavigator: true,
    isScrollControlled: true,
    useSafeArea: true,
    backgroundColor: Colors.transparent,
    barrierColor: Colors.black54,
    builder: (sheetCtx) {
      final td = sheetCtx.tTheme;
      final sub = (subtitle ?? '').trim();
      return ConstrainedBox(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.sizeOf(sheetCtx).height * heightFraction,
        ),
        child: Material(
          color: td.bgColorContainer,
          clipBehavior: Clip.antiAlias,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(12)),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 16,
                        fontWeight: FontWeight.w600,
                        color: td.textColorPrimary,
                      ),
                    ),
                    if (sub.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Text(
                        sub,
                        style: TextStyle(
                          fontSize: 12,
                          color: td.textColorPlaceholder,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              Flexible(
                child: ListView.separated(
                  shrinkWrap: true,
                  padding: EdgeInsets.zero,
                  itemCount: options.length,
                  separatorBuilder: (_, _) => Divider(
                    height: 0.5,
                    thickness: 0.5,
                    color: td.componentStroke,
                  ),
                  itemBuilder: (_, i) {
                    final option = options[i];
                    return InkWell(
                      onTap: () => Navigator.of(sheetCtx).pop(option.$1),
                      child: Container(
                        height: 52,
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                        alignment: Alignment.center,
                        child: Text(
                          option.$2,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 16,
                            color: td.textColorPrimary,
                          ),
                        ),
                      ),
                    );
                  },
                ),
              ),
              Container(
                decoration: BoxDecoration(
                  border: Border(
                    top: BorderSide(color: td.componentStroke, width: 0.5),
                  ),
                ),
                child: SafeArea(
                  top: false,
                  child: InkWell(
                    onTap: () => Navigator.of(sheetCtx).pop(),
                    child: Container(
                      constraints: const BoxConstraints(minHeight: 52),
                      alignment: Alignment.center,
                      child: Text(
                        cancelText,
                        style: TextStyle(
                          fontSize: 16,
                          color: td.textColorPrimary,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      );
    },
  );
  dismissSoftKeyboard();
  return picked;
}

/// 日期时间选择；关闭后 [dismissSoftKeyboard]。
Future<DateTime?> pickDateTimePopup({
  required BuildContext context,
  required String title,
  required DateTime initial,
  required DateTimePickerMode mode,
  TDateTimePickerValue? start,
  TDateTimePickerValue? end,
}) async {
  var draft = TDateTimePickerValue(
    year: initial.year,
    month: initial.month,
    day: initial.day,
    hour: initial.hour,
    minute: initial.minute,
    second: 0,
  );
  var confirmed = false;
  final done = Completer<void>();
  TPickerPopup.show(
    context,
    useSafeArea: true,
    useRootNavigator: true,
    headerBuilder: (ctx, close) => TPopupHeader(
      title: Text(title),
      cancelButton: TButton(
        size: TButtonSize.small,
        variant: TButtonVariant.text,
        onPressed: close,
        child: const Text('取消'),
      ),
      confirmButton: TButton(
        size: TButtonSize.small,
        variant: TButtonVariant.text,
        colorPreset: TButtonColorPreset.primary,
        onPressed: () {
          confirmed = true;
          close();
        },
        child: const Text('确定'),
      ),
    ),
    child: StatefulBuilder(
      builder: (ctx, setLocal) => TDateTimePicker(
        value: draft,
        mode: mode,
        start: start,
        end: end,
        onChanged: (v) => setLocal(() => draft = v),
      ),
    ),
    onClosed: () {
      if (!done.isCompleted) done.complete();
    },
  );
  await done.future;
  dismissSoftKeyboard();
  if (!confirmed) return null;
  return draft.toDateTime(fallback: initial);
}
