import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 列表卡片：与不良事件列表同款圆角描边容器，统一各模块视觉。
class QcListCard extends StatelessWidget {
  const QcListCard({
    super.key,
    required this.child,
    this.onTap,
    this.borderColor,
  });

  final Widget child;
  final VoidCallback? onTap;
  final Color? borderColor;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final box = DecoratedBox(
      decoration: BoxDecoration(
        color: td.bgColorContainer,
        borderRadius: BorderRadius.circular(td.radiusLarge),
        border: Border.all(color: borderColor ?? td.componentStroke, width: 0.5),
      ),
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: child,
      ),
    );
    if (onTap == null) return box;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: onTap,
      child: box,
    );
  }
}
