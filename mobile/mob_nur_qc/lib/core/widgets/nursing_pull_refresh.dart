import 'package:easy_refresh/easy_refresh.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 下拉刷新（TDesign 文案 / Loading，裁剪正确）。
///
/// 不直接套 [TPullDownRefresh]：其 Header 在 `offset < extent` 时把完整高度文案
/// **垂直居中**塞进矮盒子，顶部会露出半截「下拉刷新」。这里用 ClipRect + 底对齐，
/// 提示只出现在下拉露出的高度里（与护理 App 同口径）。
class NursingPullRefresh extends StatelessWidget {
  const NursingPullRefresh({
    super.key,
    required this.onRefresh,
    required this.child,
  });

  final Future<void> Function() onRefresh;
  final Widget child;

  /// Header 设计高度（触发阈值）；略高于单行中文，避免字被挤扁。
  static const _bar = 52.0;

  @override
  Widget build(BuildContext context) {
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
                  child: ColoredBox(
                    color: context.tTheme.bgColorContainer,
                    child: Center(
                      child: _QcRefreshHint(mode: state.mode),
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

class _QcRefreshHint extends StatelessWidget {
  const _QcRefreshHint({required this.mode});

  final IndicatorMode mode;

  String get _text => switch (mode) {
        IndicatorMode.processing => '刷新中…',
        IndicatorMode.processed || IndicatorMode.done => '刷新完成',
        IndicatorMode.ready || IndicatorMode.armed => '松开刷新',
        _ => '下拉刷新',
      };

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final refreshing = mode == IndicatorMode.processing;
    if (refreshing) {
      final loadingTheme = (Theme.of(context).extension<TLoadingThemeData>() ??
              const TLoadingThemeData())
          .copyWith(
            axis: Axis.horizontal,
            textColor: td.textColorDisabled,
          );
      return Theme(
        data: Theme.of(context).mergeExtension(loadingTheme),
        child: TLoading(size: 20, text: _text),
      );
    }
    return TText(
      _text,
      style: TextStyle(
        fontSize: 13,
        height: 1.2,
        color: td.textColorPlaceholder,
        fontWeight: FontWeight.w400,
      ),
    );
  }
}
