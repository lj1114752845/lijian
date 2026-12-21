import 'package:flutter/material.dart';
import 'package:mobile_nursing/core/theme/skins.dart';
import 'package:mobile_nursing/core/theme/td_theme_from_skin.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

ThemeData buildAppTheme(AppSkin skin) {
  final token = buildTdThemeData(skin);
  final base = skin.isDark
      ? TThemeBuilder.dark(token)
      : TThemeBuilder.light(token);
  final primary = Color(skin.primary);

  // cardPadding 是圆角容器内边距：留空会让白底露直角。外边距交给页面 ListView。
  final cellTheme = (base.extension<TCellThemeData>() ?? const TCellThemeData())
      .copyWith(
        cardPadding: EdgeInsets.zero,
        cardBorderRadius: BorderRadius.circular(12),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      );
  final collapseTheme =
      (base.extension<TCollapseThemeData>() ?? const TCollapseThemeData())
          .copyWith(cardMargin: const EdgeInsets.symmetric(horizontal: 8));
  final navBarTheme =
      (base.extension<TNavBarThemeData>() ?? const TNavBarThemeData()).copyWith(
        padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 4),
        titleMargin: 4,
      );
  final inputTheme =
      (base.extension<TInputThemeData>() ?? const TInputThemeData()).copyWith(
        borderRadius: 10,
        backgroundColor: Color(skin.surface),
        contentPadding: const EdgeInsets.symmetric(
          horizontal: 12,
          vertical: 10,
        ),
        borderWidth: 1,
      );

  return base
      .mergeExtension(cellTheme)
      .mergeExtension(collapseTheme)
      .mergeExtension(navBarTheme)
      .mergeExtension(inputTheme)
      .copyWith(
        scaffoldBackgroundColor: Color(skin.page),
        appBarTheme: AppBarTheme(
          backgroundColor: Color(skin.header),
          foregroundColor: Color(skin.text),
          elevation: 0,
          scrolledUnderElevation: 0,
          toolbarHeight: 48,
          centerTitle: true,
          surfaceTintColor: Colors.transparent,
          shadowColor: Colors.transparent,
          shape: _AppBarBottomLine(Color(skin.border)),
        ),
        cardTheme: CardThemeData(
          color: Color(skin.surface),
          elevation: 0,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
            side: BorderSide(color: Color(skin.border)),
          ),
        ),
        dividerColor: Color(skin.border),
        bottomNavigationBarTheme: BottomNavigationBarThemeData(
          backgroundColor: Color(skin.header),
          selectedItemColor: primary,
          unselectedItemColor: Color(skin.textMuted),
          type: BottomNavigationBarType.fixed,
          elevation: 8,
        ),
      );
}

/// 顶栏底边一条分隔线。内容区和顶栏同为白底时，靠这条线拉开层次。
class _AppBarBottomLine extends ShapeBorder {
  const _AppBarBottomLine(this.color);

  final Color color;

  @override
  EdgeInsetsGeometry get dimensions => EdgeInsets.zero;

  @override
  Path getInnerPath(Rect rect, {TextDirection? textDirection}) =>
      Path()..addRect(rect);

  @override
  Path getOuterPath(Rect rect, {TextDirection? textDirection}) =>
      Path()..addRect(rect);

  @override
  void paint(Canvas canvas, Rect rect, {TextDirection? textDirection}) {
    canvas.drawLine(
      Offset(rect.left, rect.bottom),
      Offset(rect.right, rect.bottom),
      Paint()
        ..color = color
        ..strokeWidth = 1,
    );
  }

  @override
  ShapeBorder scale(double t) => this;
}
