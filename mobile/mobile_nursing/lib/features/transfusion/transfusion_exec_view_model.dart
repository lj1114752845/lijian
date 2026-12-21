import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/bedside/bedside_scan_steps.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/tasks/task_scan_page.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_labels.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 输血执行：按 BLOOD 类别的动态 action 扫码 → 完成动作。
/// RECORD 节点直接打开输血记录文书，归档后完成该步骤。
class TransfusionExecViewModel {
  TransfusionExecViewModel(this._ref);

  final Ref _ref;

  NursingRepository get _repo => _ref.read(nursingRepositoryProvider);

  String get _ward => _ref.read(workingWardProvider);

  Future<List<Map<String, dynamic>>> loadOpenIssueChecks() async {
    final list = await _repo.listBloodChecks(
      wardCode: _ward,
      status: WorkStatus.pending,
      checkType: 'ISSUE',
    );
    return list.where((e) {
      if (!transfusionCheckIsOpen(e['status'])) return false;
      return '${e['checkType'] ?? ''}'.trim().toUpperCase() == 'ISSUE';
    }).toList();
  }

  Future<void> run(
    BuildContext context,
    Map<String, dynamic> bag, {
    String? action,
    required void Function() onDone,
  }) async {
    final id = '${bag['id'] ?? ''}'.trim();
    if (id.isEmpty) {
      if (context.mounted) TToast.showText('血袋号缺失', context: context);
      return;
    }
    final act = (action ?? '${bag['nextAction'] ?? ''}').trim().toUpperCase();
    if (act.isEmpty) {
      if (context.mounted) TToast.showText('当前血袋无可执行步骤', context: context);
      return;
    }
    final stepType = '${bag['nextActionType'] ?? ''}'.trim().toUpperCase();
    if (act == 'RECORD' || stepType == 'RECORD') {
      await _record(context, bag, id: id, action: act, onDone: onDone);
      return;
    }

    final work = _scanWork(bag);
    // 双人核对只认袋 VO.requireSecondCheck（后端：START 由 START 步配置派生，其余看当前步）。
    final needsVerifier = bag['requireSecondCheck'] == true;
    String? verifierEmpNo;
    if (needsVerifier) {
      verifierEmpNo = await _pickVerifierEmpNo(context);
      if (verifierEmpNo == null || verifierEmpNo.isEmpty) return;
      if (!context.mounted) return;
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
      return;
    }
    List<Map<String, String>> proofs = const [];
    if (steps.isNotEmpty) {
      final scanned = await Navigator.of(context, rootNavigator: true)
          .push<List<Map<String, String>>>(
            MaterialPageRoute(
              builder: (_) => TaskScanPage(
                title: '输血',
                summary: [
                  bedsideWorkScanSummary(
                    work,
                    patients: patients,
                    fallbackTitle: '输血',
                  ),
                  transfusionActionHint(act),
                ].where((s) => s.trim().isNotEmpty).join(' · '),
                steps: steps,
              ),
            ),
          );
      if (scanned == null || !context.mounted) return;
      proofs = scanned;
    }
    if (needsVerifier && verifierEmpNo != null && verifierEmpNo.isNotEmpty) {
      // 配置未包含复核人工牌步骤时，仍需把复核人随开始事件上报。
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
      await _repo.execBloodBag(id, act, proofs: proofs);
      onDone();
      if (context.mounted) TToast.showSuccess(_doneText(act), context: context);
    } catch (e) {
      if (context.mounted && !(e is ApiException && e.suppressToast)) {
        final msg = e is ApiException ? e.message : '$e';
        TToast.showText(msg, context: context);
      }
    }
  }

  /// 文书节点：打开 ui_options.sheetCode 对应文书，归档后完成该步骤。
  Future<void> _record(
    BuildContext context,
    Map<String, dynamic> bag, {
    required String id,
    required String action,
    required void Function() onDone,
  }) async {
    final sheetCode = '${bag['nextSheetCode'] ?? ''}'.trim();
    final cureNo = '${bag['cureNo'] ?? ''}'.trim();
    final sheetName = '${bag['nextActionName'] ?? ''}'.trim();
    if (sheetCode.isEmpty) {
      if (context.mounted) TToast.showText('未配置输血文书', context: context);
      return;
    }
    if (cureNo.isEmpty) {
      if (context.mounted) TToast.showText('诊疗号缺失', context: context);
      return;
    }
    final bloodProofs = await _recordProofs(context, bag);
    if (bloodProofs == null || !context.mounted) return;
    final saved = await openSheetPage(
      context,
      sheetCode: sheetCode,
      sheetName: sheetName.isEmpty ? '输血记录' : sheetName,
      cureNo: cureNo,
      accessPermission: Perm.clinicalBedside,
      wardCode: _ward.trim().isEmpty ? null : _ward.trim(),
      // 把当前血袋/病例数据注入文书 $Param，由文书脚本回填只读项与时间。
      extraParams: _sheetParams(bag),
      bloodBagId: id,
      bloodAction: action,
      bloodProofs: bloodProofs,
      // 一次提交完成 HIS ACK、归档与步骤推进，不提供草稿。
      archiveOnly: true,
    );
    if (!saved || !context.mounted) return;
    onDone();
    if (context.mounted) TToast.showSuccess('已完成$sheetName', context: context);
  }

  /// 文书步骤若配置双人核对，归档提交随带复核人工牌；取消选择返回 null。
  Future<List<Map<String, String>>?> _recordProofs(
    BuildContext context,
    Map<String, dynamic> bag,
  ) async {
    if (bag['requireSecondCheck'] != true) return const [];
    final empNo = await _pickVerifierEmpNo(context);
    if (empNo == null || empNo.isEmpty) return null;
    return [
      {'expect': 'staff.empNo', 'value': empNo},
    ];
  }

  /// 输血反应：由流程配置的独立入口 REACTION 控制；打开反应文书归档后上报，不推进主链。
  Future<void> reportReaction(
    BuildContext context,
    Map<String, dynamic> bag, {
    required void Function() onDone,
  }) async {
    final id = '${bag['id'] ?? ''}'.trim();
    final cureNo = '${bag['cureNo'] ?? ''}'.trim();
    final entry = transfusionEntry(bag, 'REACTION');
    final sheetCode = '${entry?['sheetCode'] ?? ''}'.trim();
    if (id.isEmpty || cureNo.isEmpty) {
      if (context.mounted) TToast.showText('血袋或诊疗号缺失', context: context);
      return;
    }
    if (entry == null || sheetCode.isEmpty) {
      if (context.mounted) {
        TToast.showText('未启用输血反应入口或未配置反应文书', context: context);
      }
      return;
    }
    final sheetName = '${entry['actionName'] ?? ''}'.trim();
    final saved = await openSheetPage(
      context,
      sheetCode: sheetCode,
      sheetName: sheetName.isEmpty ? '输血反应处置' : sheetName,
      cureNo: cureNo,
      accessPermission: Perm.clinicalBedside,
      wardCode: _ward.trim().isEmpty ? null : _ward.trim(),
      extraParams: _sheetParams(bag),
      bloodBagId: id,
      bloodAction: 'REACTION',
      archiveOnly: true,
    );
    if (!saved || !context.mounted) return;
    onDone();
    if (context.mounted) TToast.showSuccess('已报告输血反应', context: context);
  }

  /// 血袋/病例数据 → 文书 $Param（PascalCase），由文书脚本回填只读与时间字段。
  Map<String, dynamic> _sheetParams(Map<String, dynamic> bag) {
    String s(String key) => '${bag[key] ?? ''}'.trim();
    final bloodType = '${s('abo')}${s('rh')}';
    final params = <String, dynamic>{
      if (s('transfusionNo').isNotEmpty) 'TransfusionNo': s('transfusionNo'),
      if (s('bagNo').isNotEmpty) 'BagNo': s('bagNo'),
      if (s('productName').isNotEmpty) 'ProductName': s('productName'),
      if (bloodType.isNotEmpty) 'BloodType': bloodType,
      if (s('volumeText').isNotEmpty) 'Volume': s('volumeText'),
      if (s('donationCode').isNotEmpty) 'DonationCode': s('donationCode'),
      if (s('requestNo').isNotEmpty) 'RequestNo': s('requestNo'),
      if (s('issueNo').isNotEmpty) 'IssueNo': s('issueNo'),
      if (s('crossmatchResult').isNotEmpty)
        'CrossmatchResult': s('crossmatchResult'),
      if (s('expireAt').isNotEmpty) 'ExpireAt': formatDateTime(s('expireAt')),
      if (s('startedAt').isNotEmpty)
        'StartedAt': formatDateTime(s('startedAt')),
      if (s('endedAt').isNotEmpty) 'EndedAt': formatDateTime(s('endedAt')),
      if (s('wardCode').isNotEmpty) 'WardCode': s('wardCode'),
    };
    return params;
  }

  /// 血袋 VO 无 barcode 字段，补上以便扫码步骤校验血袋码。
  Map<String, dynamic> _scanWork(Map<String, dynamic> bag) {
    final bagNo = '${bag['bagNo'] ?? ''}'.trim();
    return {
      ...bag,
      if (bagNo.isNotEmpty) 'barcode': bagNo,
      'title': '${bag['productName'] ?? ''}'.trim(),
    };
  }

  static String transfusionActionHint(String action) {
    switch (action) {
      case 'RECEIVE':
        return '扫码核收血袋';
      case 'START':
        return '床旁双人核对后开始输注';
      case 'OBSERVE':
        return '开始后观察';
      case 'END':
        return '结束输血';
      case 'POST_OBSERVE':
        return '结束后观察';
      case 'RECYCLE':
        return '血袋回收';
      case 'PRE_ASSESS':
        return '填写输血前评估';
      case 'VITAL':
        return '记录输血中体征';
      case 'POST_ASSESS':
        return '填写输血后评估';
      default:
        return '';
    }
  }

  static String _doneText(String action) {
    switch (action) {
      case 'RECEIVE':
        return '已完成血袋核收';
      case 'START':
        return '已开始输注';
      case 'OBSERVE':
        return '已记录开始后观察';
      case 'END':
        return '已结束输血';
      case 'POST_OBSERVE':
        return '已记录结束后观察';
      case 'RECYCLE':
        return '已记录血袋回收';
      case 'RECORD':
        return '已完成输血记录';
      case 'PRE_ASSESS':
        return '已完成输血前评估';
      case 'VITAL':
        return '已记录输血中体征';
      case 'POST_ASSESS':
        return '已完成输血后评估';
      default:
        return '已完成';
    }
  }

  Future<String?> _pickVerifierEmpNo(BuildContext context) async {
    final ward = _ward.trim();
    if (ward.isEmpty) {
      if (context.mounted) TToast.showText('请先选择病区', context: context);
      return null;
    }
    List<({String empNo, String name})> candidates;
    try {
      candidates = await _repo.listBloodVerifierCandidates(wardCode: ward);
    } catch (e) {
      if (context.mounted) TToast.showText('加载复核人失败：$e', context: context);
      return null;
    }
    if (!context.mounted) return null;
    if (candidates.isEmpty) {
      TToast.showText('本病区暂无可选复核人', context: context);
      return null;
    }
    return pickFromScrollableSheet<String>(
      context: context,
      title: '选择复核人',
      subtitle: '选定后扫其工牌，与床旁扫码一并完成开始输注',
      options: [
        for (final c in candidates)
          (c.empNo, c.name.isEmpty ? c.empNo : '${c.name}（${c.empNo}）'),
      ],
    );
  }
}

final transfusionExecViewModelProvider = Provider<TransfusionExecViewModel>((
  ref,
) {
  return TransfusionExecViewModel(ref);
});
