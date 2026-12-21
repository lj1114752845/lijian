import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/scan/hardware_scan.dart';
import 'package:mobile_nursing/core/scan/scan_test_hook.dart';
import 'package:mobile_nursing/core/utils/scan_feedback.dart';
import 'package:mobile_scanner/mobile_scanner.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 一次打开、按顺序执行校验。关闭页面丢弃进度，再次进入从第 1 步开始。
/// 禁止手输：匹配到厂家激光头则用侧键；否则摄像头小窗实时识别。
/// 校验通过后自动进入下一步（无确认弹窗）。
class TaskScanPage extends StatefulWidget {
  const TaskScanPage({
    super.key,
    required this.steps,
    required this.title,
    this.summary,
    this.progressHint,
  });

  final List<TaskScanStep> steps;

  /// 当前模块名（AppBar）。
  final String title;

  /// 本次执行简略信息（病人 / 药品 / 任务标题等），显示在内容区顶部。
  final String? summary;
  final String? progressHint;

  @override
  State<TaskScanPage> createState() => _TaskScanPageState();
}

class _TaskScanPageState extends State<TaskScanPage> {
  MobileScannerController? _camera;
  final _proofs = <Map<String, String>>[];

  int _index = 0;
  bool _closed = false;
  bool _ready = false;
  bool _busy = false;
  bool _useHardware = false;
  String _provider = 'none';

  DateTime? _lastHit;
  String? _lastRaw;

  @override
  void initState() {
    super.initState();
    if (kDebugMode) {
      ScanTestHook.bind(_onTestInject);
    }
    _bootstrap();
  }

  Future<void> _bootstrap() async {
    final probe = await HardwareScan.probe();
    var hardware = false;
    if (probe.hardware) {
      hardware = await HardwareScan.start(_accept);
    }
    if (!mounted) {
      if (hardware) await HardwareScan.stop();
      return;
    }
    if (!hardware) {
      _camera = MobileScannerController(
        detectionSpeed: DetectionSpeed.normal,
        facing: CameraFacing.back,
        formats: const [],
      );
    }
    setState(() {
      _useHardware = hardware;
      _provider = hardware ? probe.provider : 'none';
      _ready = true;
    });
  }

  @override
  void dispose() {
    _closed = true;
    if (kDebugMode) {
      ScanTestHook.unbind(_onTestInject);
    }
    HardwareScan.stop();
    _camera?.dispose();
    super.dispose();
  }

  /// DEV：注入一条扫码原文，走与真扫相同比对；成功后自动进下一步。
  Future<Map<String, Object?>> _onTestInject({
    String? value,
    bool useExpected = false,
    bool confirm = true,
  }) async {
    if (_closed || !mounted || widget.steps.isEmpty) {
      return {'ok': false, 'error': '扫码页不可用'};
    }
    if (_busy) {
      return {'ok': false, 'error': '正在处理上一步'};
    }
    final raw = useExpected
        ? (_step.expectedValue ?? '').trim()
        : (value ?? '').trim();
    if (raw.isEmpty) {
      return {
        'ok': false,
        'error': useExpected ? '本步无 expectedValue' : 'value 为空',
        'step': _step.label,
        'index': _index,
      };
    }
    final matched = await _tryMatch(raw);
    if (!matched) {
      return {
        'ok': false,
        'error': '校验未通过（错码或无期望值）',
        'step': _step.label,
        'index': _index,
        'expected': (_step.expectedValue ?? '').trim(),
        'got': raw,
      };
    }
    return {
      'ok': true,
      'action': confirm ? 'matched+advance' : 'matched',
      'step': _step.label,
      'index': _index,
      'value': raw,
      'done': _closed,
    };
  }

  TaskScanStep get _step => widget.steps[_index];
  bool get _isLastStep => _index + 1 >= widget.steps.length;

  String _stepStatus(int i) {
    if (i < _index) return '已完成';
    if (i > _index) return '待执行';
    return '执行中';
  }

  Color _stepStatusColor(int i, TThemeData td) {
    if (i < _index) return td.successColor;
    if (i > _index) return td.textColorSecondary;
    return td.brandColor;
  }

  Future<void> _accept(String raw) async {
    if (_closed || !mounted || widget.steps.isEmpty || _busy) return;
    await _tryMatch(raw.trim());
  }

  /// 与摄像头/激光头共用的比对；成功则自动进入下一步并返回 true。
  Future<bool> _tryMatch(String value) async {
    if (value.isEmpty || _busy) return false;
    final now = DateTime.now();
    if (_lastRaw == value &&
        _lastHit != null &&
        now.difference(_lastHit!) < const Duration(milliseconds: 600)) {
      return false;
    }
    _lastRaw = value;
    _lastHit = now;

    final expected = (_step.expectedValue ?? '').trim();
    final label = _step.label.trim().isEmpty ? '校验项' : _step.label.trim();
    if (!_step.acceptAny && (expected.isEmpty || value != expected)) {
      await ScanFeedback.fail();
      if (!mounted) return false;
      TToast.showText('$label未校验无法执行', context: context);
      return false;
    }

    _busy = true;
    if (!_useHardware) {
      try {
        await _camera?.stop();
      } catch (_) {}
    }
    await ScanFeedback.success();
    // 防御：厂家若仍走键盘楔入，收起软键盘（扫码页无输入框）
    SystemChannels.textInput.invokeMethod<void>('TextInput.hide');
    FocusManager.instance.primaryFocus?.unfocus();
    if (!mounted || _closed) {
      _busy = false;
      return true;
    }
    await _advance(value);
    return true;
  }

  Future<void> _advance(String value) async {
    if (_closed || !mounted) {
      _busy = false;
      return;
    }
    _proofs.add({'expect': _step.expect, 'value': value});

    if (_isLastStep) {
      _closed = true;
      Navigator.of(context).pop(List<Map<String, String>>.from(_proofs));
      return;
    }

    setState(() {
      _index += 1;
      _lastRaw = null;
      _busy = false;
    });
    if (!_useHardware) {
      try {
        await _camera?.start();
      } catch (_) {}
    }
  }

  String get _hintText {
    if (_useHardware) {
      return '请按设备侧键扫描（二维码 / 条形码均可），不支持手动输入';
    }
    return '请将条码对准右下角摄像头小窗（可拖拽），不支持手动输入';
  }

  String get _paneTitle {
    if (_useHardware) return '对准条码后按侧键扫描';
    return '请将条码对准摄像头小窗';
  }

  String get _paneSubtitle {
    if (_useHardware) {
      return _provider == 'ubx' ? '优博讯激光头' : '设备激光头';
    }
    return '设备摄像头';
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final step = widget.steps.isEmpty ? null : _step;
    final label = (step?.label ?? '校验项').trim();

    final pageTitle = widget.title.trim().isEmpty
        ? '执行校验'
        : widget.title.trim();
    final summary = (widget.summary ?? '').trim();

    return Scaffold(
      appBar: TNavBar(
        title: Text(pageTitle),
        useSafeArea: true,
        useDefaultBack: true,
      ),
      body: !_ready
          ? const Center(child: TLoading())
          : Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      if (summary.isNotEmpty) ...[
                        DecoratedBox(
                          decoration: BoxDecoration(
                            color: td.brandColorLight,
                            borderRadius: BorderRadius.circular(8),
                            border: Border.all(color: td.componentStroke),
                          ),
                          child: Padding(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 10,
                            ),
                            child: Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Icon(
                                  TIcons.scan,
                                  size: 18,
                                  color: td.brandColor,
                                ),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: TText(
                                    summary,
                                    font: td.fontBodyLarge,
                                    style: TextStyle(
                                      fontWeight: FontWeight.w600,
                                      color: td.textColorPrimary,
                                      height: 1.35,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(height: 10),
                      ],
                      if ((widget.progressHint ?? '').trim().isNotEmpty) ...[
                        TText(
                          widget.progressHint!.trim(),
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                        const SizedBox(height: 8),
                      ],
                      if (widget.steps.isEmpty)
                        TText(
                          '没有执行步骤',
                          style: TextStyle(color: td.textColorSecondary),
                        )
                      else
                        DecoratedBox(
                          decoration: BoxDecoration(
                            color: td.bgColorContainer,
                            borderRadius: BorderRadius.circular(8),
                            border: Border.all(color: td.componentStroke),
                          ),
                          child: Column(
                            children: [
                              for (var i = 0; i < widget.steps.length; i++) ...[
                                if (i > 0)
                                  Divider(height: 1, color: td.componentStroke),
                                Padding(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 12,
                                    vertical: 10,
                                  ),
                                  child: Row(
                                    children: [
                                      Expanded(
                                        child: TText(
                                          widget.steps[i].label.trim().isEmpty
                                              ? '执行项${i + 1}'
                                              : widget.steps[i].label.trim(),
                                          style: TextStyle(
                                            fontWeight: i == _index
                                                ? FontWeight.w600
                                                : FontWeight.w400,
                                            color: i == _index
                                                ? td.textColorPrimary
                                                : td.textColorSecondary,
                                          ),
                                        ),
                                      ),
                                      TText(
                                        _stepStatus(i),
                                        style: TextStyle(
                                          color: _stepStatusColor(i, td),
                                          fontWeight: FontWeight.w500,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                            ],
                          ),
                        ),
                      const SizedBox(height: 10),
                      TText(
                        '请扫描$label',
                        font: td.fontTitleLarge,
                        style: TextStyle(
                          fontWeight: FontWeight.w600,
                          color: td.textColorPrimary,
                        ),
                      ),
                      const SizedBox(height: 4),
                      TText(
                        _hintText,
                        style: TextStyle(color: td.textColorSecondary),
                      ),
                      if (kDebugMode && widget.steps.isNotEmpty) ...[
                        const SizedBox(height: 10),
                        Semantics(
                          identifier: 'scan_test_inject',
                          button: true,
                          label: '注入本步期望码',
                          child: TButton(
                            size: TButtonSize.small,
                            variant: TButtonVariant.outline,
                            colorPreset: TButtonColorPreset.primary,
                            onPressed: _busy
                                ? null
                                : () async {
                                    final r = await _onTestInject(
                                      useExpected: true,
                                    );
                                    if (!mounted || !context.mounted) return;
                                    if (r['ok'] != true) {
                                      TToast.showText(
                                        '${r['error'] ?? '注入失败'}',
                                        context: context,
                                      );
                                    }
                                  },
                            child: const Text('DEV · 注入本步期望码'),
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                Expanded(
                  child: Stack(
                    children: [
                      _ScanIdlePane(title: _paneTitle, subtitle: _paneSubtitle),
                      if (!_useHardware && _camera != null)
                        _DraggableCameraPreview(
                          controller: _camera!,
                          paused: _busy,
                          onDetect: (raw) {
                            if (!_busy) _accept(raw);
                          },
                        ),
                    ],
                  ),
                ),
              ],
            ),
    );
  }
}

/// PDA / 摄像头共用的居中提示区（摄像头模式额外叠可拖拽预览小窗）。
class _ScanIdlePane extends StatelessWidget {
  const _ScanIdlePane({required this.title, required this.subtitle});

  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return ColoredBox(
      color: td.bgColorPage,
      child: Center(
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 32),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(TIcons.scan, size: 72, color: td.brandColor),
              const SizedBox(height: 16),
              TText(
                title,
                font: td.fontTitleLarge,
                textAlign: TextAlign.center,
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
              const SizedBox(height: 8),
              TText(
                subtitle,
                textAlign: TextAlign.center,
                style: TextStyle(color: td.textColorSecondary),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// 右下角默认的摄像头实时预览，可拖拽。
class _DraggableCameraPreview extends StatefulWidget {
  const _DraggableCameraPreview({
    required this.controller,
    required this.paused,
    required this.onDetect,
  });

  final MobileScannerController controller;
  final bool paused;
  final void Function(String raw) onDetect;

  @override
  State<_DraggableCameraPreview> createState() =>
      _DraggableCameraPreviewState();
}

class _DraggableCameraPreviewState extends State<_DraggableCameraPreview> {
  static const double _w = 168;
  static const double _h = 126;
  static const double _pad = 12;

  Offset? _offset;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return LayoutBuilder(
      builder: (context, constraints) {
        final maxLeft = (constraints.maxWidth - _w - _pad).clamp(
          _pad,
          double.infinity,
        );
        final maxTop = (constraints.maxHeight - _h - _pad).clamp(
          _pad,
          double.infinity,
        );
        final left = (_offset?.dx ?? maxLeft).clamp(_pad, maxLeft);
        final top = (_offset?.dy ?? maxTop).clamp(_pad, maxTop);

        return Stack(
          children: [
            Positioned(
              left: left,
              top: top,
              width: _w,
              height: _h,
              child: GestureDetector(
                onPanUpdate: (details) {
                  setState(() {
                    _offset = Offset(
                      (left + details.delta.dx).clamp(_pad, maxLeft),
                      (top + details.delta.dy).clamp(_pad, maxTop),
                    );
                  });
                },
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: td.brandColor, width: 2),
                    boxShadow: [
                      BoxShadow(
                        color: Colors.black.withValues(alpha: 0.22),
                        blurRadius: 10,
                        offset: const Offset(0, 4),
                      ),
                    ],
                  ),
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(8),
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        ColoredBox(
                          color: Colors.black,
                          child: MobileScanner(
                            controller: widget.controller,
                            onDetect: (capture) {
                              if (widget.paused) return;
                              final raw = capture.barcodes.isEmpty
                                  ? null
                                  : capture.barcodes.first.rawValue;
                              if (raw != null) widget.onDetect(raw);
                            },
                            errorBuilder: (context, error) {
                              return Center(
                                child: Padding(
                                  padding: const EdgeInsets.all(8),
                                  child: TText(
                                    '摄像头不可用',
                                    textAlign: TextAlign.center,
                                    style: TextStyle(
                                      color: Colors.white70,
                                      fontSize: 12,
                                    ),
                                  ),
                                ),
                              );
                            },
                          ),
                        ),
                        Positioned(
                          left: 0,
                          right: 0,
                          top: 0,
                          child: ColoredBox(
                            color: Colors.black.withValues(alpha: 0.45),
                            child: const SizedBox(
                              height: 22,
                              child: Icon(
                                Icons.drag_handle,
                                size: 16,
                                color: Colors.white70,
                              ),
                            ),
                          ),
                        ),
                        if (widget.paused)
                          ColoredBox(
                            color: Colors.black.withValues(alpha: 0.55),
                            child: Icon(
                              TIcons.check_circle,
                              color: td.successColor,
                              size: 36,
                            ),
                          ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}
