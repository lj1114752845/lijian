import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/scan/hardware_scan.dart';
import 'package:mobile_nursing/core/scan/scan_test_hook.dart';
import 'package:mobile_nursing/core/utils/scan_feedback.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_check_continuous_scan_view_model.dart';
import 'package:mobile_scanner/mobile_scanner.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 发血连续扫码核对：扫条码 → 命中待核对(status=-1) → 直接完结。
class TransfusionCheckContinuousScanPage extends ConsumerStatefulWidget {
  const TransfusionCheckContinuousScanPage({
    super.key,
    required this.initialChecks,
    required this.typeFilter,
  });

  final List<Map<String, dynamic>> initialChecks;

  /// 必填：ISSUE（用血核对）
  final String typeFilter;

  @override
  ConsumerState<TransfusionCheckContinuousScanPage> createState() =>
      _TransfusionCheckContinuousScanPageState();
}

class _TransfusionCheckContinuousScanPageState
    extends ConsumerState<TransfusionCheckContinuousScanPage> {
  MobileScannerController? _camera;
  bool _closed = false;
  late final TransfusionCheckScanArgs _args;
  ProviderSubscription<TransfusionCheckScanState>? _keepAlive;

  TransfusionCheckContinuousScanViewModel get _vm =>
      ref.read(transfusionCheckContinuousScanViewModelProvider(_args).notifier);

  @override
  void initState() {
    super.initState();
    _args = (
      initialChecks: widget.initialChecks,
      typeFilter: widget.typeFilter,
    );
    // autoDispose family 必须在异步 bootstrap 期间保持订阅，否则 probe/start
    // 返回时 notifier 已被回收，build 会新建一个仍为 loading 的实例。
    _keepAlive = ref.listenManual(
      transfusionCheckContinuousScanViewModelProvider(_args),
      (_, _) {},
    );
    if (kDebugMode) {
      ScanTestHook.bind(_onTestInject);
    }
    // Riverpod 不允许在 initState/首帧构建期间同步修改 provider；
    // 等 widget 树完成后启动硬件探测，避免 loading 状态更新被拦截。
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _bootstrap();
    });
  }

  Future<void> _bootstrap() async {
    await _vm.bootstrap(_accept);
    if (!mounted) return;
    final state = ref.read(
      transfusionCheckContinuousScanViewModelProvider(_args),
    );
    if (state.phase == TransfusionCheckScanPhase.error) {
      TMessage.show(
        context: context,
        content: state.initializationError ?? '扫码初始化失败',
        status: TMessageStatus.error,
      );
      return;
    }
    if (!state.useHardware) {
      try {
        _camera = MobileScannerController(
          detectionSpeed: DetectionSpeed.normal,
          facing: CameraFacing.back,
          formats: const [],
        );
      } catch (e) {
        _vm.failInitialization('摄像头初始化失败：$e');
        return;
      }
    }
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    _closed = true;
    _keepAlive?.close();
    if (kDebugMode) {
      ScanTestHook.unbind(_onTestInject);
    }
    HardwareScan.stop();
    _camera?.dispose();
    super.dispose();
  }

  Future<Map<String, Object?>> _onTestInject({
    String? value,
    bool useExpected = false,
    bool confirm = true,
  }) async {
    if (_closed || !mounted) return {'ok': false, 'error': '扫码页不可用'};
    final state = ref.read(
      transfusionCheckContinuousScanViewModelProvider(_args),
    );
    if (state.busy) return {'ok': false, 'error': '正在处理'};
    final raw = (value ?? '').trim();
    if (raw.isEmpty) {
      // 无期望码：取第一条待核条码便于 DEV
      final first = state.openChecks.isEmpty
          ? ''
          : '${state.openChecks.first['barcode'] ?? ''}'.trim();
      if (first.isEmpty) return {'ok': false, 'error': '无待核条码'};
      await _accept(first);
      return {'ok': true, 'value': first};
    }
    await _accept(raw);
    return {'ok': true, 'value': raw};
  }

  String get _moduleTitle => '发血';

  Future<void> _accept(String raw) async {
    if (_closed || !mounted) return;
    final state = ref.read(
      transfusionCheckContinuousScanViewModelProvider(_args),
    );
    if (state.phase != TransfusionCheckScanPhase.ready || state.busy) {
      return;
    }
    if (!state.useHardware) {
      try {
        await _camera?.stop();
      } catch (_) {}
    }
    try {
      final outcome = await _vm.accept(raw);
      if (!mounted || outcome == TransfusionCheckScanOutcome.ignored) return;
      if (outcome == TransfusionCheckScanOutcome.success) {
        await ScanFeedback.success();
        SystemChannels.textInput.invokeMethod<void>('TextInput.hide');
        FocusManager.instance.primaryFocus?.unfocus();
      } else {
        await ScanFeedback.fail();
      }
    } finally {
      if (!_closed && mounted && !state.useHardware) {
        try {
          await _camera?.start();
        } catch (_) {}
      }
    }
  }

  String _hintText(TransfusionCheckScanState state) {
    if (state.useHardware) {
      return '按设备侧键连续扫描血袋条码；成功后不必离开本页';
    }
    return '将血袋条码对准右下角摄像头；成功后可继续扫下一袋';
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final scanState = ref.watch(
      transfusionCheckContinuousScanViewModelProvider(_args),
    );

    return Scaffold(
      appBar: TNavBar(
        title: Text('批量$_moduleTitle'),
        useSafeArea: true,
        useDefaultBack: true,
        actions: [
          TNavBarItem(
            customWidget: Padding(
              padding: const EdgeInsets.only(right: 8),
              child: Center(
                child: TText(
                  '未核 ${scanState.openChecks.length}',
                  font: td.fontBodySmall,
                  style: TextStyle(color: td.textColorSecondary),
                ),
              ),
            ),
          ),
        ],
      ),
      body: switch (scanState.phase) {
        TransfusionCheckScanPhase.loading => const Center(child: TLoading()),
        TransfusionCheckScanPhase.error => TEmpty(
          emptyText: scanState.initializationError ?? '扫码初始化失败',
          operation: TButton(
            size: TButtonSize.small,
            onPressed: _bootstrap,
            child: const Text('重试'),
          ),
        ),
        TransfusionCheckScanPhase.ready => Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  TText(
                    '批量$_moduleTitle',
                    font: td.fontTitleLarge,
                    style: TextStyle(
                      fontWeight: FontWeight.w600,
                      color: td.textColorPrimary,
                    ),
                  ),
                  const SizedBox(height: 4),
                  TText(
                    _hintText(scanState),
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                  if (kDebugMode) ...[
                    const SizedBox(height: 10),
                    Semantics(
                      identifier: 'scan_test_inject',
                      button: true,
                      label: '注入待核条码',
                      child: TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.outline,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: scanState.busy
                            ? null
                            : () async {
                                final r = await _onTestInject();
                                if (!mounted || !context.mounted) return;
                                if (r['ok'] != true) {
                                  TToast.showText(
                                    '${r['error'] ?? '注入失败'}',
                                    context: context,
                                  );
                                }
                              },
                        child: const Text('DEV · 注入待核条码'),
                      ),
                    ),
                  ],
                ],
              ),
            ),
            if (scanState.result != null)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
                child: _ResultBanner(
                  result: scanState.result!,
                  onDismiss: _vm.dismissResult,
                ),
              ),
            Expanded(
              child: scanState.openChecks.isEmpty
                  ? TEmpty(emptyText: '本批核对已完成')
                  : Stack(
                      children: [
                        _IdlePane(
                          title: scanState.useHardware
                              ? '对准条码后按侧键'
                              : '请将条码对准摄像头小窗',
                          subtitle: scanState.useHardware
                              ? (scanState.hardwareProvider == 'ubx'
                                    ? '优博讯激光头 · 可连续扫'
                                    : '设备激光头 · 可连续扫')
                              : '设备摄像头 · 可连续扫',
                        ),
                        if (!scanState.useHardware && _camera != null)
                          _DraggableCameraPreview(
                            controller: _camera!,
                            paused: scanState.busy,
                            onDetect: (raw) {
                              if (!scanState.busy) _accept(raw);
                            },
                          ),
                      ],
                    ),
            ),
          ],
        ),
      },
    );
  }
}

class _ResultBanner extends StatelessWidget {
  const _ResultBanner({required this.result, required this.onDismiss});

  final TransfusionCheckScanResult result;
  final VoidCallback onDismiss;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final bg = result.ok
        ? td.successColor.withValues(alpha: 0.12)
        : td.errorColor.withValues(alpha: 0.12);
    final fg = result.ok ? td.successColor : td.errorColor;
    return DecoratedBox(
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(10),
      ),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 10, 4, 10),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(
              result.ok ? TIcons.check_circle : TIcons.error_circle,
              color: fg,
              size: 22,
            ),
            const SizedBox(width: 8),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  TText(
                    result.title,
                    font: td.fontTitleSmall,
                    style: TextStyle(fontWeight: FontWeight.w700, color: fg),
                  ),
                  const SizedBox(height: 2),
                  TText(
                    result.subtitle,
                    font: td.fontBodySmall,
                    style: TextStyle(
                      color: td.textColorSecondary,
                      height: 1.35,
                    ),
                  ),
                ],
              ),
            ),
            Semantics(
              label: '收起提示（可继续扫）',
              button: true,
              child: TButton(
                size: TButtonSize.extraSmall,
                variant: TButtonVariant.text,
                shape: TButtonShape.circle,
                onPressed: onDismiss,
                icon: Icon(
                  TIcons.close,
                  size: 18,
                  color: td.textColorSecondary,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _IdlePane extends StatelessWidget {
  const _IdlePane({required this.title, required this.subtitle});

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

/// 与 TaskScanPage 同口径的可拖拽摄像头小窗（本页自包含，避免跨文件私有类）。
class _DraggableCameraPreview extends StatefulWidget {
  const _DraggableCameraPreview({
    required this.controller,
    required this.paused,
    required this.onDetect,
  });

  final MobileScannerController controller;
  final bool paused;
  final ValueChanged<String> onDetect;

  @override
  State<_DraggableCameraPreview> createState() =>
      _DraggableCameraPreviewState();
}

class _DraggableCameraPreviewState extends State<_DraggableCameraPreview> {
  Offset _offset = Offset.zero;
  bool _placed = false;
  static const _size = Size(148, 148);

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        if (!_placed) {
          _placed = true;
          _offset = Offset(
            constraints.maxWidth - _size.width - 16,
            constraints.maxHeight - _size.height - 16,
          );
        }
        final maxX = (constraints.maxWidth - _size.width).clamp(
          0.0,
          double.infinity,
        );
        final maxY = (constraints.maxHeight - _size.height).clamp(
          0.0,
          double.infinity,
        );
        final x = _offset.dx.clamp(0.0, maxX);
        final y = _offset.dy.clamp(0.0, maxY);
        return Stack(
          children: [
            Positioned(
              left: x,
              top: y,
              child: GestureDetector(
                onPanUpdate: (d) {
                  setState(() {
                    _offset = Offset(
                      (_offset.dx + d.delta.dx).clamp(0.0, maxX),
                      (_offset.dy + d.delta.dy).clamp(0.0, maxY),
                    );
                  });
                },
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(12),
                  child: SizedBox(
                    width: _size.width,
                    height: _size.height,
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        MobileScanner(
                          controller: widget.controller,
                          onDetect: (capture) {
                            if (widget.paused) return;
                            final raw = capture.barcodes.isEmpty
                                ? null
                                : capture.barcodes.first.rawValue;
                            final v = (raw ?? '').trim();
                            if (v.isNotEmpty) widget.onDetect(v);
                          },
                        ),
                        if (widget.paused)
                          ColoredBox(
                            color: Colors.black45,
                            child: Center(
                              child: TText(
                                '处理中',
                                style: TextStyle(
                                  color: Colors.white.withValues(alpha: 0.9),
                                ),
                              ),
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
