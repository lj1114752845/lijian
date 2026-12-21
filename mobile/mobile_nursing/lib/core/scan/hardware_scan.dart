import 'dart:async';
import 'dart:developer' as developer;

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// 扫码管线调试日志：仅 debug；禁止 print；禁止条码/腕带明文。
void _scanLog(String msg) {
  if (!kDebugMode) return;
  developer.log(msg, name: 'ScanPipe');
}

String _safeLen(String? value) {
  final v = value?.trim() ?? '';
  return v.isEmpty ? '0' : '${v.length}';
}

/// 原生激光头探测结果。未匹配厂家时 [hardware] 为 false，页面应走摄像头。
class HardwareScanProbe {
  const HardwareScanProbe({
    required this.manufacturer,
    required this.brand,
    required this.model,
    required this.provider,
    required this.hardware,
  });

  final String manufacturer;
  final String brand;
  final String model;
  /// `ubx` / `none` …
  final String provider;
  final bool hardware;

  factory HardwareScanProbe.fromMap(Map<dynamic, dynamic> m) => HardwareScanProbe(
        manufacturer: (m['manufacturer'] ?? '').toString(),
        brand: (m['brand'] ?? '').toString(),
        model: (m['model'] ?? '').toString(),
        provider: (m['provider'] ?? 'none').toString(),
        hardware: m['hardware'] == true,
      );

  static const none = HardwareScanProbe(
    manufacturer: '',
    brand: '',
    model: '',
    provider: 'none',
    hardware: false,
  );
}

/// PDA 厂家激光扫码桥。按 manufacturer 分流；未匹配则不要调用 [start]。
class HardwareScan {
  HardwareScan._();

  static const _method = MethodChannel('mobile/mobile_nursing/hardware_scan');
  static const _events = EventChannel('mobile/mobile_nursing/hardware_scan_events');

  static StreamSubscription<dynamic>? _sub;

  /// 硬件通道当前是否被占用（任意页面 start 后为 true，stop 后 false）。
  /// 页面据此判断是否需重启，避免本地标志与通道实际状态脱节。
  static bool get isActive => _sub != null;

  static Future<HardwareScanProbe> probe() async {
    try {
      final raw = await _method.invokeMethod<dynamic>('probe');
      if (raw is Map) {
        final p = HardwareScanProbe.fromMap(raw);
        _scanLog(
          'L3 probe hardware=${p.hardware} provider=${p.provider} '
          'mfr=${p.manufacturer} brand=${p.brand} model=${p.model}',
        );
        return p;
      }
    } catch (e) {
      _scanLog('L3 probe error $e');
    }
    return HardwareScanProbe.none;
  }

  /// 开始收码；返回是否真正启用了硬件通道。
  /// 先订 EventChannel，再调原生 start，避免广播早到时 eventSink 仍为 null。
  static Future<bool> start(void Function(String value) onBarcode) async {
    await stop();
    try {
      _sub = _events.receiveBroadcastStream().listen(
        (event) {
          if (event is Map) {
            final value = (event['value'] ?? '').toString().trim();
            if (value.isEmpty) {
              _scanLog('L3 EventChannel value empty');
              return;
            }
            _scanLog('L3 deliver barcode len=${_safeLen(value)}');
            onBarcode(value);
          } else {
            _scanLog('L3 EventChannel non-Map ${event.runtimeType}');
          }
        },
        onError: (Object e, StackTrace st) {
          _scanLog('L3 EventChannel onError $e');
        },
      );
      await Future<void>.delayed(Duration.zero);
      final raw = await _method.invokeMethod<dynamic>('start');
      final ok = raw is Map && raw['ok'] == true && raw['hardware'] != false;
      _scanLog('L3 start ok=$ok');
      if (!ok) {
        await stop();
        return false;
      }
      return true;
    } catch (e) {
      _scanLog('L3 start error $e');
      await stop();
      return false;
    }
  }

  static Future<void> stop() async {
    final sub = _sub;
    _sub = null;
    await sub?.cancel();
    try {
      await _method.invokeMethod<void>('stop');
    } catch (_) {}
    _scanLog('L3 stop');
  }
}
