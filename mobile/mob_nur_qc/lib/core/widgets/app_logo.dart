import 'package:flutter/material.dart';

/// 移动质控品牌标（移动端专属：护士帽 + 记录板 +「质控」）。
class AppLogo extends StatelessWidget {
  const AppLogo({
    super.key,
    this.size = 72,
    this.brand = const Color(0xFF18A8E8),
    this.brandStrong = const Color(0xFF128FC9),
    this.showShadow = true,
  });

  final double size;

  /// 保留参数以兼容调用方；图标为位图资源，不再按肤色重绘。
  final Color brand;
  final Color brandStrong;
  final bool showShadow;

  static const assetPath = 'assets/brand/app_logo.png';

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(size * 0.22);
    final mark = ClipRRect(
      borderRadius: radius,
      child: Image.asset(
        assetPath,
        width: size,
        height: size,
        fit: BoxFit.cover,
        filterQuality: FilterQuality.high,
        gaplessPlayback: true,
      ),
    );
    if (!showShadow) return mark;
    return DecoratedBox(
      decoration: BoxDecoration(
        borderRadius: radius,
        boxShadow: [
          BoxShadow(
            color: Color.lerp(brand, brandStrong, 0.35)!.withValues(alpha: 0.28),
            blurRadius: size * 0.18,
            offset: Offset(0, size * 0.06),
          ),
        ],
      ),
      child: mark,
    );
  }
}
