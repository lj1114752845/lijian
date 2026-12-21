import 'dart:math' as math;

import 'package:easy_refresh/easy_refresh.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 下拉刷新。静止时不绘制提示；提示只出现在下拉露出的高度里。
///
/// 刷新中用品牌色柔和弧线 + 轻脉搏，偏床旁护理工具气质，避免消费级弹跳。
class NursingPullRefresh extends StatelessWidget {
  const NursingPullRefresh({
    super.key,
    required this.onRefresh,
    required this.child,
  });

  final Future<void> Function() onRefresh;
  final Widget child;

  static const _bar = 48.0;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return EasyRefresh(
      header: BuilderHeader(
        triggerOffset: _bar,
        clamping: false,
        safeArea: false,
        position: IndicatorPosition.above,
        processedDuration: const Duration(milliseconds: 400),
        builder: (context, state) {
          if (state.offset <= 0) return const SizedBox.shrink();
          return ClipRect(
            child: SizedBox(
              height: state.offset,
              width: double.infinity,
              child: OverflowBox(
                minHeight: 0,
                maxHeight: _bar,
                alignment: Alignment.bottomCenter,
                child: SizedBox(
                  height: _bar,
                  child: Center(
                    child: _NurseRefreshHint(
                      mode: state.mode,
                      pullProgress: (state.offset / _bar).clamp(0.0, 1.0),
                      brand: td.brandColor,
                      muted: td.textColorPlaceholder,
                    ),
                  ),
                ),
              ),
            ),
          );
        },
      ),
      onRefresh: onRefresh,
      child: child,
    );
  }
}

class _NurseRefreshHint extends StatefulWidget {
  const _NurseRefreshHint({
    required this.mode,
    required this.pullProgress,
    required this.brand,
    required this.muted,
  });

  final IndicatorMode mode;
  final double pullProgress;
  final Color brand;
  final Color muted;

  @override
  State<_NurseRefreshHint> createState() => _NurseRefreshHintState();
}

class _NurseRefreshHintState extends State<_NurseRefreshHint>
    with TickerProviderStateMixin {
  late final AnimationController _spin;
  late final AnimationController _pulse;

  bool get _busy =>
      widget.mode == IndicatorMode.processing ||
      widget.mode == IndicatorMode.processed ||
      widget.mode == IndicatorMode.done;

  @override
  void initState() {
    super.initState();
    _spin = AnimationController(vsync: this, duration: const Duration(milliseconds: 900));
    _pulse = AnimationController(vsync: this, duration: const Duration(milliseconds: 1100));
    _syncAnim();
  }

  @override
  void didUpdateWidget(covariant _NurseRefreshHint oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.mode != widget.mode) _syncAnim();
  }

  void _syncAnim() {
    if (widget.mode == IndicatorMode.processing) {
      if (!_spin.isAnimating) _spin.repeat();
      if (!_pulse.isAnimating) _pulse.repeat(reverse: true);
    } else {
      _spin.stop();
      _spin.value = 0;
      _pulse.stop();
      _pulse.value = 0.35;
    }
  }

  @override
  void dispose() {
    _spin.dispose();
    _pulse.dispose();
    super.dispose();
  }

  String get _text => switch (widget.mode) {
        IndicatorMode.processing => '同步中',
        IndicatorMode.processed || IndicatorMode.done => '已同步',
        IndicatorMode.ready || IndicatorMode.armed => '松手同步',
        _ => '下拉同步',
      };

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: Listenable.merge([_spin, _pulse]),
      builder: (context, _) {
        final pulse = _busy ? (0.72 + 0.28 * _pulse.value) : (0.55 + 0.45 * widget.pullProgress);
        return Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Transform.scale(
              scale: pulse,
              child: CustomPaint(
                size: const Size(18, 18),
                painter: _NursePulseRingPainter(
                  brand: widget.brand,
                  progress: _busy ? 0.72 : widget.pullProgress.clamp(0.12, 1.0),
                  rotation: _busy ? _spin.value * math.pi * 2 : 0,
                  trackAlpha: 0.18,
                ),
              ),
            ),
            const SizedBox(width: 8),
            Text(
              _text,
              style: TextStyle(fontSize: 13, color: widget.muted, fontWeight: FontWeight.w500),
            ),
          ],
        );
      },
    );
  }
}

/// 柔和圆环：下拉时弧长随进度增长，刷新时缓慢旋转（监护仪/体征气质）。
class _NursePulseRingPainter extends CustomPainter {
  _NursePulseRingPainter({
    required this.brand,
    required this.progress,
    required this.rotation,
    required this.trackAlpha,
  });

  final Color brand;
  final double progress;
  final double rotation;
  final double trackAlpha;

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final radius = size.shortestSide / 2 - 1.5;
    final track = Paint()
      ..color = brand.withValues(alpha: trackAlpha)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2
      ..strokeCap = StrokeCap.round;
    final active = Paint()
      ..color = brand
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.2
      ..strokeCap = StrokeCap.round;

    canvas.drawCircle(center, radius, track);
    final sweep = (math.pi * 2) * progress.clamp(0.0, 1.0);
    canvas.save();
    canvas.translate(center.dx, center.dy);
    canvas.rotate(rotation - math.pi / 2);
    canvas.drawArc(
      Rect.fromCircle(center: Offset.zero, radius: radius),
      0,
      sweep,
      false,
      active,
    );
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _NursePulseRingPainter oldDelegate) {
    return oldDelegate.brand != brand ||
        oldDelegate.progress != progress ||
        oldDelegate.rotation != rotation ||
        oldDelegate.trackAlpha != trackAlpha;
  }
}
