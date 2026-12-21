import 'dart:io';

import 'package:flutter/services.dart';

/// 设备系统信息（含文书所用 WebView / WebKit 内核）。
class DeviceSystemInfo {
  const DeviceSystemInfo({
    required this.platform,
    this.osVersion,
    this.sdkInt,
    this.manufacturer,
    this.model,
    this.totalMemoryBytes,
    this.availMemoryBytes,
    this.totalStorageBytes,
    this.availStorageBytes,
    this.packageName,
    this.packageVersion,
    this.userAgent,
    this.chromeMajor,
  });

  final String platform;
  final String? osVersion;
  final int? sdkInt;
  final String? manufacturer;
  final String? model;
  final int? totalMemoryBytes;
  final int? availMemoryBytes;
  final int? totalStorageBytes;
  final int? availStorageBytes;
  final String? packageName;
  final String? packageVersion;
  final String? userAgent;
  final int? chromeMajor;

  /// 文书页打包目标：Chrome 51（与 sheet-embed vite legacy targets 对齐）。
  static const minChromeMajor = 51;

  bool get meetsSheetEmbedMin => chromeMajor != null && chromeMajor! >= minChromeMajor;

  String get osLabel {
    if (platform == 'android') {
      final v = osVersion ?? '-';
      final sdk = sdkInt == null ? '' : '（API $sdkInt）';
      return 'Android $v$sdk';
    }
    if (platform == 'ios') {
      return 'iOS ${osVersion ?? '-'}';
    }
    return platform;
  }

  String get deviceLabel {
    final parts = <String>[
      if (manufacturer != null && manufacturer!.trim().isNotEmpty) manufacturer!.trim(),
      if (model != null && model!.trim().isNotEmpty) model!.trim(),
    ];
    return parts.isEmpty ? '-' : parts.join(' ');
  }

  String get memoryLabel {
    if (totalMemoryBytes == null) return '-';
    final total = formatBytes(totalMemoryBytes!);
    if (availMemoryBytes == null) return total;
    return '可用 ${formatBytes(availMemoryBytes!)} / 共 $total';
  }

  String get storageLabel {
    if (totalStorageBytes == null) return '-';
    final total = formatBytes(totalStorageBytes!);
    if (availStorageBytes == null) return total;
    return '可用 ${formatBytes(availStorageBytes!)} / 共 $total';
  }

  String get webViewLabel {
    if (platform == 'android') {
      final pkg = packageName ?? 'WebView';
      final ver = packageVersion ?? '-';
      final chrome = chromeMajor == null ? '未知' : 'Chrome $chromeMajor';
      return '$pkg $ver · $chrome';
    }
    if (platform == 'ios') {
      final ver = packageVersion ?? osVersion ?? '-';
      return 'WebKit · iOS $ver';
    }
    return platform;
  }

  /// 列表副标题：一行摘要。
  String get summary {
    final mem = totalMemoryBytes == null ? null : formatBytes(totalMemoryBytes!);
    if (mem == null) return osLabel;
    return '$osLabel · 内存 $mem';
  }

  factory DeviceSystemInfo.fromMap(Map<Object?, Object?> raw) {
    return DeviceSystemInfo(
      platform: (raw['platform'] ?? '').toString(),
      osVersion: raw['osVersion']?.toString(),
      sdkInt: (raw['sdkInt'] as num?)?.toInt(),
      manufacturer: raw['manufacturer']?.toString(),
      model: raw['model']?.toString(),
      totalMemoryBytes: (raw['totalMemoryBytes'] as num?)?.toInt(),
      availMemoryBytes: (raw['availMemoryBytes'] as num?)?.toInt(),
      totalStorageBytes: (raw['totalStorageBytes'] as num?)?.toInt(),
      availStorageBytes: (raw['availStorageBytes'] as num?)?.toInt(),
      packageName: raw['packageName']?.toString(),
      packageVersion: raw['packageVersion']?.toString(),
      userAgent: raw['userAgent']?.toString(),
      chromeMajor: (raw['chromeMajor'] as num?)?.toInt(),
    );
  }
}

String formatBytes(int bytes) {
  if (bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  var value = bytes.toDouble();
  var i = 0;
  while (value >= 1024 && i < units.length - 1) {
    value /= 1024;
    i++;
  }
  final digits = value >= 100 || i <= 1 ? 0 : (value >= 10 ? 1 : 2);
  return '${value.toStringAsFixed(digits)} ${units[i]}';
}

const _channel = MethodChannel('mobile/mob_nur_qc/device_info');

Future<DeviceSystemInfo?> readDeviceSystemInfo() async {
  if (!(Platform.isAndroid || Platform.isIOS)) return null;
  try {
    final raw = await _channel.invokeMethod<Map<Object?, Object?>>('getSystemInfo');
    if (raw == null) return null;
    return DeviceSystemInfo.fromMap(raw);
  } catch (_) {
    return null;
  }
}

/// 申请相机、麦克风与相册读取。已授权时不再弹窗。非 Android 视为可用（iOS 首次用时由系统弹）。
Future<bool> requestCapturePermissions() async {
  if (!Platform.isAndroid) return true;
  try {
    final ok = await _channel.invokeMethod<bool>('requestCapturePermissions');
    return ok == true;
  } catch (_) {
    return false;
  }
}
