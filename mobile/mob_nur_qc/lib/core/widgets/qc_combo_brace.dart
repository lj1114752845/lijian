import 'package:flutter/material.dart';

/// 多条证据 / 子措施左侧树形括号（不良事件与质控检查共用）。
class QcComboBracePainter extends CustomPainter {
  QcComboBracePainter({
    required this.color,
    required this.first,
    required this.last,
  });

  final Color color;
  final bool first;
  final bool last;

  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = color
      ..strokeWidth = 2
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.square;
    const x = 4.0;
    canvas.drawLine(
      Offset(x, first ? 4 : 0),
      Offset(x, last ? size.height - 4 : size.height),
      p,
    );
    if (first) {
      canvas.drawLine(const Offset(x, 4), Offset(size.width - 1, 4), p);
    }
    if (last) {
      canvas.drawLine(
        Offset(x, size.height - 4),
        Offset(size.width - 1, size.height - 4),
        p,
      );
    }
  }

  @override
  bool shouldRepaint(covariant QcComboBracePainter old) =>
      old.color != color || old.first != first || old.last != last;
}
