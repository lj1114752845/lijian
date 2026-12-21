import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/tasks/task_scan_page.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 任务完成 / 证据查看：多步编排在 VM，页面只调 [complete] / [viewEvidence]。
class TaskCompleteViewModel {
  TaskCompleteViewModel(this._ref);

  final Ref _ref;

  NursingRepository get _repo => _ref.read(nursingRepositoryProvider);

  String? get _empNo => _ref.read(currentUserProvider)?.empNo;

  String get _ward => _ref.read(workingWardProvider);

  /// 无扫码步骤则直接完成；有步骤则一次按序扫完再提交。关闭扫码页不提交。
  /// 护理挂证：打开移动文书页（说明 / 图片 / 视频 / 附件）。
  Future<void> complete(
    BuildContext context,
    NurseTask task, {
    required void Function() onDone,
  }) async {
    final block = _assigneeBlockReason(task, _empNo);
    if (block != null) {
      if (context.mounted) TToast.showText(block, context: context);
      return;
    }
    if (task.isCareEvidence) {
      await _completeCareEvidence(context, task, onDone: onDone);
      return;
    }
    // 文书填写：走移动文书页归档完成（含扫码类之外的所有 sheet 任务）
    if (task.isSheetFill) {
      final code = (task.sheetCode ?? '').trim();
      if (code.isEmpty) {
        if (context.mounted) TToast.showText('任务未指定文书', context: context);
        return;
      }
      final draftId = '${task.payload?['sheetRecordId'] ?? ''}'.trim();
      final saved = await openSheetPage(
        context,
        sheetCode: code,
        sheetName: task.title,
        cureNo: task.cureNo,
        accessPermission: Perm.clinicalTasks,
        recordId: draftId.isEmpty ? null : draftId,
        nurseTaskId: task.id,
        extraParams: task.payload,
        archiveOnly: true,
      );
      if (saved) onDone();
      return;
    }
    List<Map<String, String>>? proofs;
    final scanSteps = _resolveScanSteps(task);
    if (scanSteps.isNotEmpty) {
      proofs = await Navigator.of(context, rootNavigator: true).push<List<Map<String, String>>>(
        MaterialPageRoute(
          builder: (_) => TaskScanPage(
            title: '护理任务',
            summary: _taskScanSummary(task),
            steps: scanSteps,
          ),
        ),
      );
      if (proofs == null || !context.mounted) return;
    }
    try {
      await _runWithPharmAckRetry(
        context,
        () => _repo.completeTask(task.id, proofs: proofs),
        (ack) => _repo.completeTask(task.id, proofs: proofs, pharmBarcodeAck: ack),
      );
      onDone();
      if (context.mounted) {
        TToast.showSuccess('已完成', context: context);
      }
    } catch (e) {
      // 401 踢出已统一跳登录并 toast，业务页勿再弹一次
      if (context.mounted && !(e is ApiException && e.suppressToast)) {
        final msg = e is ApiException ? e.message : '$e';
        TToast.showText(msg, context: context);
      }
    }
  }

  /// REMIND：缺静配条码时弹确认，带 pharmBarcodeAck=true 重试；REQUIRE 仍直接抛错。
  Future<void> _runWithPharmAckRetry(
    BuildContext context,
    Future<void> Function() first,
    Future<void> Function(bool ack) retry,
  ) async {
    try {
      await first();
    } on ApiException catch (e) {
      if (!e.message.contains('pharmBarcodeAck')) rethrow;
      if (!context.mounted) rethrow;
      final ok = await TDialog.show<bool>(
        context,
        barrierDismissible: true,
        dialog: TDialog(
          title: const Text('静配条码未关联'),
          content: const TText('确认仍要继续执行？'),
          actions: const [
            TDialogAction(child: Text('取消'), result: false),
            TDialogAction(
              child: Text('确认继续'),
              role: TDialogActionRole.primary,
              result: true,
            ),
          ],
        ),
      );
      if (ok != true) rethrow;
      await retry(true);
    }
  }

  /// 已完成护理挂证：只读查看
  Future<void> viewEvidence(BuildContext context, NurseTask task) async {
    await _viewCareEvidence(context, task);
  }

  Future<void> _completeCareEvidence(
    BuildContext context,
    NurseTask task, {
    required void Function() onDone,
  }) async {
    final cfg = task.careEvidenceConfig;
    final items = cfg?['items'];
    if (cfg == null || items is! List || items.isEmpty) {
      if (context.mounted) TToast.showText('证据表单缺失', context: context);
      return;
    }
    final key = task.careEvidenceKey;
    if (key == null || key.isEmpty) {
      if (context.mounted) TToast.showText('证据编号缺失', context: context);
      return;
    }
    // 有前置扫码：先扫完再进挂证填写；proofs 随 complete 一并提交
    List<Map<String, String>>? proofs;
    if (task.beforeComplete.isNotEmpty) {
      proofs = await Navigator.of(context, rootNavigator: true).push<List<Map<String, String>>>(
        MaterialPageRoute(
          builder: (_) => TaskScanPage(
            title: '护理任务',
            summary: _taskScanSummary(task),
            steps: task.beforeComplete,
          ),
        ),
      );
      if (proofs == null || !context.mounted) return;
    }
    final saved = await openSheetPage(
      context,
      sheetCode: 'QC_ADVERSE_EVIDENCE',
      sheetName: task.title,
      cureNo: task.cureNo,
      accessPermission: Perm.clinicalTasks,
      archiveOnly: true,
      sheetConfig: cfg,
      initialRecord: task.careEvidenceData,
      nurseTaskId: task.id,
      evidenceKey: key,
      submitKind: 'care-evidence',
      wardCode: _ward,
      proofs: proofs,
    );
    if (saved) onDone();
  }

  Future<void> _viewCareEvidence(BuildContext context, NurseTask task) async {
    if (!task.hasCareEvidenceFilled) {
      if (context.mounted) TToast.showText('暂无已提交的证据', context: context);
      return;
    }
    final cfg = task.careEvidenceConfigForView;
    final items = cfg?['items'];
    if (cfg == null || items is! List || items.isEmpty) {
      if (context.mounted) TToast.showText('证据表单缺失', context: context);
      return;
    }
    await openSheetPage(
      context,
      sheetCode: 'QC_ADVERSE_EVIDENCE',
      sheetName: task.title,
      cureNo: task.cureNo,
      accessPermission: Perm.clinicalTasks,
      mode: 'view',
      sheetConfig: cfg,
      initialRecord: task.careEvidenceDataForView,
    );
  }

  /// 列表已带步骤优先（措施 beforeComplete 快照）。
  /// 类型级扫码兜底已空：his_surgery 退役后无现行须扫码类型（与后端 TaskScanDefaults 一致）；
  /// 术前措施扫码走护理包措施快照，床旁扫码在床旁流程配置。
  List<TaskScanStep> _resolveScanSteps(NurseTask task) {
    if (task.beforeComplete.isNotEmpty) return task.beforeComplete;
    return const [];
  }

  String _taskScanSummary(NurseTask task) {
    final patients = _ref.read(patientsProvider).valueOrNull ?? const <BedPatient>[];
    final bed = bedsideBedLabel(patients, task.cureNo);
    final fromTask = [
      if ((task.bedNo ?? '').trim().isNotEmpty) '${task.bedNo!.trim()}床',
      if ((task.patientName ?? '').trim().isNotEmpty) task.patientName!.trim(),
    ].join(' ');
    final patient = bed.isNotEmpty ? bed : fromTask;
    final title = task.title.trim();
    final surgery = nurseTaskSurgeryNote(task.payload);
    return [
      if (patient.isNotEmpty) patient,
      if (title.isNotEmpty) title,
      if (surgery.isNotEmpty) surgery,
    ].join(' · ');
  }
}

String? _assigneeBlockReason(NurseTask task, String? empNo) {
  final assignee = (task.assigneeEmpNo ?? '').trim();
  if (assignee.isEmpty) return null;
  final me = (empNo ?? '').trim();
  if (me.isEmpty) return '该任务已指派，请重新登录后再操作';
  if (assignee.toUpperCase() == me.toUpperCase()) return null;
  final who = (task.assigneeName ?? '').trim();
  return '该任务已指派给${who.isEmpty ? assignee : who}，仅责任人可操作';
}

final taskCompleteViewModelProvider = Provider<TaskCompleteViewModel>((ref) {
  return TaskCompleteViewModel(ref);
});
