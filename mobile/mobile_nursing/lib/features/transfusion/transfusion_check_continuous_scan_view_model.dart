import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/scan/hardware_scan.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_labels.dart';

typedef TransfusionCheckScanArgs = ({
  List<Map<String, dynamic>> initialChecks,
  String typeFilter,
});

enum TransfusionCheckScanOutcome { ignored, success, failure }

enum TransfusionCheckScanPhase { loading, ready, error }

class TransfusionCheckScanResult {
  const TransfusionCheckScanResult._({
    required this.ok,
    required this.title,
    required this.subtitle,
    this.doneCount = 0,
  });

  factory TransfusionCheckScanResult.ok({
    required String title,
    required String subtitle,
    required int doneCount,
  }) => TransfusionCheckScanResult._(
    ok: true,
    title: '已核对 · $title',
    subtitle: '$subtitle\n本会话已核 $doneCount 条 · 可继续扫下一袋',
    doneCount: doneCount,
  );

  factory TransfusionCheckScanResult.fail(String reason, String barcode) =>
      TransfusionCheckScanResult._(
        ok: false,
        title: '核对失败',
        subtitle: '$reason\n条码 $barcode',
      );

  final bool ok;
  final String title;
  final String subtitle;
  final int doneCount;
}

class TransfusionCheckScanState {
  const TransfusionCheckScanState({
    this.openChecks = const [],
    this.busy = false,
    this.doneCount = 0,
    this.result,
    this.phase = TransfusionCheckScanPhase.loading,
    this.useHardware = false,
    this.hardwareProvider = 'none',
    this.initializationError,
  });

  final List<Map<String, dynamic>> openChecks;
  final bool busy;
  final int doneCount;
  final TransfusionCheckScanResult? result;
  final TransfusionCheckScanPhase phase;
  final bool useHardware;
  final String hardwareProvider;
  final String? initializationError;

  TransfusionCheckScanState copyWith({
    List<Map<String, dynamic>>? openChecks,
    bool? busy,
    int? doneCount,
    TransfusionCheckScanResult? result,
    TransfusionCheckScanPhase? phase,
    bool? useHardware,
    String? hardwareProvider,
    String? initializationError,
    bool clearResult = false,
    bool clearInitializationError = false,
  }) {
    return TransfusionCheckScanState(
      openChecks: openChecks ?? this.openChecks,
      busy: busy ?? this.busy,
      doneCount: doneCount ?? this.doneCount,
      result: clearResult ? null : (result ?? this.result),
      phase: phase ?? this.phase,
      useHardware: useHardware ?? this.useHardware,
      hardwareProvider: hardwareProvider ?? this.hardwareProvider,
      initializationError: clearInitializationError
          ? null
          : (initializationError ?? this.initializationError),
    );
  }
}

final transfusionCheckContinuousScanViewModelProvider = NotifierProvider
    .autoDispose
    .family<
      TransfusionCheckContinuousScanViewModel,
      TransfusionCheckScanState,
      TransfusionCheckScanArgs
    >(TransfusionCheckContinuousScanViewModel.new);

/// 发血连续扫码：条码匹配、核对提交和会话内本地完成状态。
class TransfusionCheckContinuousScanViewModel
    extends
        AutoDisposeFamilyNotifier<
          TransfusionCheckScanState,
          TransfusionCheckScanArgs
        > {
  DateTime? _lastHit;
  String? _lastRaw;
  bool _disposed = false;

  NursingRepository get _repo => ref.read(nursingRepositoryProvider);

  @override
  TransfusionCheckScanState build(TransfusionCheckScanArgs arg) {
    _disposed = false;
    ref.onDispose(() => _disposed = true);
    final type = arg.typeFilter.trim().toUpperCase();
    return TransfusionCheckScanState(
      openChecks: arg.initialChecks
          .where(
            (e) =>
                transfusionCheckIsOpen(e['status']) &&
                '${e['checkType'] ?? ''}'.trim().toUpperCase() == type,
          )
          .map((e) => Map<String, dynamic>.from(e))
          .toList(),
    );
  }

  /// 初始化扫码输入；硬件探测失败进入可重试错误态，不再永久 loading。
  Future<void> bootstrap(
    void Function(String) onBarcode, {
    Future<HardwareScanProbe> Function()? probe,
    Future<bool> Function(void Function(String))? start,
  }) async {
    state = state.copyWith(
      phase: TransfusionCheckScanPhase.loading,
      clearInitializationError: true,
    );
    try {
      final result = await (probe ?? HardwareScan.probe)().timeout(
        const Duration(seconds: 8),
      );
      final hardware = result.hardware
          ? await (start ?? HardwareScan.start)(
              onBarcode,
            ).timeout(const Duration(seconds: 8))
          : false;
      if (_disposed) {
        if (hardware) await HardwareScan.stop();
        return;
      }
      state = state.copyWith(
        phase: TransfusionCheckScanPhase.ready,
        useHardware: hardware,
        hardwareProvider: hardware ? result.provider : 'none',
      );
    } catch (e) {
      if (_disposed) return;
      state = state.copyWith(
        phase: TransfusionCheckScanPhase.error,
        useHardware: false,
        hardwareProvider: 'none',
        initializationError: '$e',
      );
    }
  }

  void failInitialization(String message) {
    if (_disposed) return;
    state = state.copyWith(
      phase: TransfusionCheckScanPhase.error,
      useHardware: false,
      hardwareProvider: 'none',
      initializationError: message,
    );
  }

  List<Map<String, dynamic>> get candidates => state.openChecks;

  Future<TransfusionCheckScanOutcome> accept(String raw) async {
    if (state.phase != TransfusionCheckScanPhase.ready || state.busy) {
      return TransfusionCheckScanOutcome.ignored;
    }
    if (state.busy) return TransfusionCheckScanOutcome.ignored;
    final value = raw.trim();
    if (value.isEmpty) return TransfusionCheckScanOutcome.ignored;
    final now = DateTime.now();
    if (_lastRaw == value &&
        _lastHit != null &&
        now.difference(_lastHit!) < const Duration(milliseconds: 1200)) {
      return TransfusionCheckScanOutcome.ignored;
    }
    _lastRaw = value;
    _lastHit = now;
    return _handleBarcode(value);
  }

  void dismissResult() => state = state.copyWith(clearResult: true);

  Future<TransfusionCheckScanOutcome> _handleBarcode(String barcode) async {
    state = state.copyWith(busy: true);
    try {
      final hits = candidates
          .where((e) => '${e['barcode'] ?? ''}'.trim() == barcode)
          .toList();
      if (hits.isEmpty) {
        return _fail('未找到待核条码', barcode);
      }
      if (hits.length > 1) {
        return _fail('同条码待核多条，请先处理列表', barcode);
      }

      final check = hits.first;
      final id = '${check['id'] ?? ''}'.trim();
      if (id.isEmpty) return _fail('核对数据不完整', barcode);

      // 血袋核对只核血袋码；床号/腕带留给床旁执行。
      final proofs = <Map<String, String>>[
        {'expect': 'plan.barcode', 'value': barcode},
      ];
      await _repo.completeBloodCheck(id, proofs: proofs);

      final patients =
          ref.read(patientsProvider).valueOrNull ?? const <BedPatient>[];
      final cureNo = '${check['cureNo'] ?? ''}'.trim();
      final bedLabel = cureNo.isEmpty ? '' : _bedLabel(patients, cureNo);
      final title = '${check['title'] ?? ''}'.trim();
      final type = _typeLabel('${check['checkType'] ?? ''}');
      state = state.copyWith(
        openChecks: state.openChecks
            .where((e) => '${e['id'] ?? ''}'.trim() != id)
            .toList(),
        doneCount: state.doneCount + 1,
        result: TransfusionCheckScanResult.ok(
          title: title.isEmpty ? type : title,
          subtitle: [
            type,
            if (bedLabel.isNotEmpty) bedLabel,
            barcode,
          ].join(' · '),
          doneCount: state.doneCount + 1,
        ),
      );
      return TransfusionCheckScanOutcome.success;
    } catch (e) {
      final message = e is ApiException ? e.message : '$e';
      return _fail(message, barcode);
    } finally {
      if (state.busy) state = state.copyWith(busy: false);
    }
  }

  TransfusionCheckScanOutcome _fail(String reason, String barcode) {
    state = state.copyWith(
      result: TransfusionCheckScanResult.fail(reason, barcode),
    );
    return TransfusionCheckScanOutcome.failure;
  }

  static String _bedLabel(List<BedPatient> patients, String cureNo) {
    for (final patient in patients) {
      if (patient.cureNo.trim() != cureNo) continue;
      final bed = patient.bedNo.trim();
      final name = patient.name.trim();
      if (bed.isEmpty && name.isEmpty) return '';
      if (bed.isEmpty) return name;
      if (name.isEmpty) return '$bed床';
      return '$bed床 $name';
    }
    return '';
  }

  static String _typeLabel(String type) {
    switch (type.trim().toUpperCase()) {
      case 'ISSUE':
        return '发血';
      default:
        return type.isEmpty ? '核对' : type;
    }
  }
}
