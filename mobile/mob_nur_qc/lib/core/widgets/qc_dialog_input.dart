import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 弹窗内输入：压低 TInput 默认内边距；聚焦时滚入可视区（配合键盘避让）。
Widget qcDialogInput({
  TextEditingController? controller,
  String? hintText,
  int maxLines = 1,
  int? minLines,
  bool obscureText = false,
  FocusNode? focusNode,
}) {
  return _QcDialogInput(
    controller: controller,
    hintText: hintText,
    maxLines: maxLines,
    minLines: minLines,
    obscureText: obscureText,
    focusNode: focusNode,
  );
}

class _QcDialogInput extends StatefulWidget {
  const _QcDialogInput({
    this.controller,
    this.hintText,
    this.maxLines = 1,
    this.minLines,
    this.obscureText = false,
    this.focusNode,
  });

  final TextEditingController? controller;
  final String? hintText;
  final int maxLines;
  final int? minLines;
  final bool obscureText;
  final FocusNode? focusNode;

  @override
  State<_QcDialogInput> createState() => _QcDialogInputState();
}

class _QcDialogInputState extends State<_QcDialogInput> {
  late final FocusNode _focus;
  var _ownedFocus = false;

  @override
  void initState() {
    super.initState();
    final external = widget.focusNode;
    if (external != null) {
      _focus = external;
    } else {
      _focus = FocusNode();
      _ownedFocus = true;
    }
    _focus.addListener(_onFocusChange);
  }

  void _onFocusChange() {
    if (!_focus.hasFocus) return;
    void reveal() {
      if (!mounted || !_focus.hasFocus) return;
      Scrollable.ensureVisible(
        context,
        alignment: 0.2,
        duration: const Duration(milliseconds: 200),
        curve: Curves.easeOut,
      );
    }

    WidgetsBinding.instance.addPostFrameCallback((_) => reveal());
    // 等键盘动画完成后再滚一次
    Future<void>.delayed(const Duration(milliseconds: 300), reveal);
  }

  @override
  void dispose() {
    _focus.removeListener(_onFocusChange);
    if (_ownedFocus) _focus.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final base = Theme.of(context);
    return Theme(
      data: base.copyWith(
        extensions: const <ThemeExtension<dynamic>>[
          TInputThemeData(
            contentPadding: EdgeInsets.symmetric(horizontal: 0, vertical: 6),
          ),
        ],
      ),
      // TPopup 等浮层无 Material 祖先时，TextField 会红屏报错。
      child: Material(
        type: MaterialType.transparency,
        child: TInput(
          controller: widget.controller,
          focusNode: _focus,
          hintText: widget.hintText,
          maxLines: widget.maxLines,
          minLines: widget.minLines,
          obscureText: widget.obscureText,
        ),
      ),
    );
  }
}
