import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

/// 选择器 / 浮层关闭后收起软键盘。
///
/// 嵌套弹层关闭时 Flutter 常把焦点还原到下层 [TInput]，会误弹输入法；
/// 当帧 + 下一帧各收一次，避免还原抢在 unfocus 之后。
void dismissSoftKeyboard() {
  void hide() {
    FocusManager.instance.primaryFocus?.unfocus();
    SystemChannels.textInput.invokeMethod<void>('TextInput.hide');
  }

  hide();
  WidgetsBinding.instance.addPostFrameCallback((_) => hide());
}
