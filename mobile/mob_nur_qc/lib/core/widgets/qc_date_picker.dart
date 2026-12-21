import 'dart:async';

import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 日期选择（年月日）；取消返回 null。
Future<DateTime?> qcPickDate(
  BuildContext context, {
  required String title,
  required DateTime initial,
}) async {
  var draft = TDateTimePickerValue(
    year: initial.year,
    month: initial.month,
    day: initial.day,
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
        mode: DateTimePickerMode(dateMode: DateMode.date),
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

/// 月份选择（年月）；取消返回 null。日固定为 1。
Future<DateTime?> qcPickYm(
  BuildContext context, {
  required String title,
  required DateTime initial,
}) async {
  var draft = TDateTimePickerValue(
    year: initial.year,
    month: initial.month,
    day: 1,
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
        mode: DateTimePickerMode(dateMode: DateMode.month),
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

/// 可选日期：null = 取消；`(date: null)` = 清除；有 date = 选中。
Future<({DateTime? date})?> qcPickOptionalDate(
  BuildContext context, {
  required String title,
  DateTime? current,
}) async {
  if (current != null) {
    String? action;
    final done = Completer<void>();
    TActionSheet.showList<String>(
      context,
      subtitle: title,
      cancelText: '取消',
      items: const [
        TActionSheetItem(value: 'edit', label: '重新选择'),
        TActionSheetItem(value: 'clear', label: '清除'),
      ],
      onSelected: (it) => action = it.value,
      onClosed: () {
        if (!done.isCompleted) done.complete();
      },
    );
    await done.future;
    dismissSoftKeyboard();
    if (action == null) return null;
    if (action == 'clear') return (date: null);
  }
  if (!context.mounted) return null;
  final picked = await qcPickDate(
    context,
    title: title,
    initial: current ?? DateTime.now(),
  );
  if (picked == null) return null;
  return (date: picked);
}
