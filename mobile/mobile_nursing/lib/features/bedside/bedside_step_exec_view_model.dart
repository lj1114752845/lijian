import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/bedside/bedside_scan_steps.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/tasks/task_scan_page.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 统一床旁动作执行：双人核对（按需）→ 扫码 → `POST /bedside/works/{id}/steps/{action}`。
///
/// 用药 / 输液 / 皮试 / 标本采集共用；步骤差异全部在流程配置里，PDA 不再按域分端点。
class BedsideStepExecViewModel {
  BedsideStepExecViewModel(this._ref);

  final Ref _ref;

  NursingRepository get _repo => _ref.read(nursingRepositoryProvider);

  /// 返回 true 表示服务端已受理，调用方负责刷新列表。
  Future<bool> run(
    BuildContext context,
    Map<String, dynamic> work, {
    required String action,
    required String title,
    String? actionHint,
    Map<String, dynamic>? payload,
    String? dripRate,
    String? pumpRate,
    String? sheetRecordId,
    Map<String, dynamic>? details,
    String? successText,
  }) async {
    final id = '${work['id'] ?? ''}'.trim();
    final normalizedAction = action.trim().toUpperCase();
    if (id.isEmpty) {
      if (context.mounted) TToast.showText('作业号缺失', context: context);
      return false;
    }
    if (normalizedAction.isEmpty) {
      if (context.mounted) TToast.showText('当前无可执行动作', context: context);
      return false;
    }

    // 双人核对：后端会真校验「≠本人 / 在职 / 属本病区」，故先选人，再让本人扫对方工牌。
    String? verifierEmpNo;
    if (work['requireSecondCheck'] == true) {
      verifierEmpNo = await _pickVerifierEmpNo(context, work);
      if (verifierEmpNo == null || verifierEmpNo.isEmpty) return false;
      if (!context.mounted) return false;
    }

    final patients =
        _ref.read(patientsProvider).valueOrNull ?? const <BedPatient>[];
    final steps = bedsideScanStepsFromWork(
      work,
      patients: patients,
      staffEmpNoExpected: verifierEmpNo,
    );
    if (steps == null) {
      if (context.mounted) TToast.showText('扫码配置缺失，请刷新后重试', context: context);
      return false;
    }
    List<Map<String, String>> proofs = const [];
    if (steps.isNotEmpty) {
      final summary = [
        bedsideWorkScanSummary(work, patients: patients, fallbackTitle: title),
        if (actionHint != null && actionHint.trim().isNotEmpty) actionHint,
      ].where((s) => s.trim().isNotEmpty).join(' · ');
      final scanned = await Navigator.of(context, rootNavigator: true)
          .push<List<Map<String, String>>>(
            MaterialPageRoute(
              builder: (_) =>
                  TaskScanPage(title: title, summary: summary, steps: steps),
            ),
          );
      if (scanned == null || !context.mounted) return false;
      proofs = scanned;
    }
    if (verifierEmpNo != null && verifierEmpNo.isNotEmpty) {
      // 配置未含复核人工牌步骤时，仍需把复核人随事件上报。
      final hasStaff = proofs.any(
        (p) =>
            (p['expect'] ?? '').trim() == 'staff.empNo' ||
            (p['expect'] ?? '').trim() == 'task.staffEmpNo',
      );
      if (!hasStaff) {
        proofs = [
          ...proofs,
          {'expect': 'staff.empNo', 'value': verifierEmpNo},
        ];
      }
    }

    try {
      await _repo.execBedsideStep(
        id,
        normalizedAction,
        proofs: proofs,
        payload: payload,
        dripRate: dripRate,
        pumpRate: pumpRate,
        sheetRecordId: sheetRecordId,
        details: details,
      );
      if (context.mounted) {
        TToast.showSuccess(successText ?? '已完成', context: context);
      }
      return true;
    } catch (e) {
      if (context.mounted && !(e is ApiException && e.suppressToast)) {
        final msg = e is ApiException ? e.message : '$e';
        TToast.showText(msg, context: context);
      }
      return false;
    }
  }

  Future<String?> _pickVerifierEmpNo(
    BuildContext context,
    Map<String, dynamic> work,
  ) async {
    final ward = '${work['wardCode'] ?? ''}'.trim().isNotEmpty
        ? '${work['wardCode']}'.trim()
        : _ref.read(workingWardProvider).trim();
    if (ward.isEmpty) {
      if (context.mounted) TToast.showText('请先选择病区', context: context);
      return null;
    }
    List<({String empNo, String name})> candidates;
    try {
      candidates = await _repo.listBedsideVerifierCandidates(wardCode: ward);
    } catch (e) {
      if (context.mounted) TToast.showText('加载复核人失败：$e', context: context);
      return null;
    }
    if (!context.mounted) return null;
    if (candidates.isEmpty) {
      TToast.showText('本病区暂无可选复核人', context: context);
      return null;
    }
    return pickFromActionSheet<String>(
      context: context,
      subtitle: '选择复核人 · 选定后扫其工牌，与床旁扫码一并提交',
      options: [
        for (final c in candidates)
          (c.empNo, c.name.isEmpty ? c.empNo : '${c.name}（${c.empNo}）'),
      ],
    );
  }
}

final bedsideStepExecViewModelProvider = Provider<BedsideStepExecViewModel>((
  ref,
) {
  return BedsideStepExecViewModel(ref);
});
