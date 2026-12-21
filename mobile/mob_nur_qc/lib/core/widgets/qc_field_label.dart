import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 表单项标签；[required] 时在右侧加红色 *（对齐 PC `require-mark-placement="right"`）。
Widget qcFieldLabel(String text, {bool required = false}) {
  return Builder(
    builder: (context) {
      final td = context.tTheme;
      return Padding(
        padding: const EdgeInsets.only(bottom: 4),
        child: Row(
          children: [
            TText(text, font: td.fontBodyMedium),
            if (required) qcRequiredStar(td),
          ],
        ),
      );
    },
  );
}

/// 红色必填星号（小号上标感，对齐常见表单 *）。
/// 半角 `*` + 关装饰即可；先前全角 ＊ 会显得过大。个别机型若再出黄线可再收。
Widget qcRequiredStar([TThemeData? td]) {
  return Builder(
    builder: (context) {
      final theme = td ?? context.tTheme;
      return Padding(
        padding: const EdgeInsets.only(left: 2),
        child: Transform.translate(
          offset: const Offset(0, -1),
          child: Text(
            '*',
            style: TextStyle(
              color: theme.errorColor,
              fontSize: 12,
              height: 1,
              fontWeight: FontWeight.w600,
              decoration: TextDecoration.none,
            ),
          ),
        ),
      );
    },
  );
}

/// 带可选必填 * 的文案行（检查条目标题、分区名等）。
Widget qcTextWithRequired(
  String text, {
  bool required = false,
  Font? font,
  TextStyle? style,
  int? maxLines,
  TextOverflow? overflow,
}) {
  return Builder(
    builder: (context) {
      final td = context.tTheme;
      return Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Flexible(
            child: TText(
              text,
              font: font,
              style: style,
              maxLines: maxLines,
              overflow: overflow,
            ),
          ),
          if (required) qcRequiredStar(td),
        ],
      );
    },
  );
}
