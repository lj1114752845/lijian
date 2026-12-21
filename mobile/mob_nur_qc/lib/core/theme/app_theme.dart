import 'package:flutter/material.dart';
import 'package:mob_nur_qc/core/theme/skins.dart';
import 'package:mob_nur_qc/core/theme/td_theme_from_skin.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

ThemeData buildAppTheme(AppSkin skin) {
  final token = buildTdThemeData(skin);
  final base = skin.isDark ? TThemeBuilder.dark(token) : TThemeBuilder.light(token);

  // cardPadding 是圆角容器内边距：留空会让白底露直角。外边距交给页面 ListView。
  final cellTheme = (base.extension<TCellThemeData>() ?? const TCellThemeData()).copyWith(
    cardPadding: EdgeInsets.zero,
    cardBorderRadius: BorderRadius.circular(12),
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
  );
  final collapseTheme = (base.extension<TCollapseThemeData>() ?? const TCollapseThemeData()).copyWith(
    cardMargin: const EdgeInsets.symmetric(horizontal: 8),
  );
  final navBarTheme = (base.extension<TNavBarThemeData>() ?? const TNavBarThemeData()).copyWith(
    padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 4),
    titleMargin: 4,
  );
  final inputTheme = (base.extension<TInputThemeData>() ?? const TInputThemeData()).copyWith(
    borderRadius: 10,
    backgroundColor: Color(skin.surface),
    contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
    borderWidth: 1,
  );

  return base
      .mergeExtension(cellTheme)
      .mergeExtension(collapseTheme)
      .mergeExtension(navBarTheme)
      .mergeExtension(inputTheme)
      .copyWith(
        scaffoldBackgroundColor: Color(skin.page),
        dividerColor: Color(skin.border),
      );
}
