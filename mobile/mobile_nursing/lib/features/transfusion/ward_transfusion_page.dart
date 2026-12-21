import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/theme/skins.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_check_continuous_scan_page.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_detail_page.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_exec_view_model.dart';
import 'package:mobile_nursing/features/transfusion/transfusion_labels.dart';
import 'package:mobile_nursing/features/transfusion/ward_transfusion_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class WardTransfusionPage extends ConsumerWidget {
  const WardTransfusionPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final groupsAsync = ref.watch(wardTransfusionGroupsProvider);
    final viewModel = ref.watch(wardTransfusionViewModelProvider);
    final execVm = ref.read(transfusionExecViewModelProvider);
    final patients =
        ref.watch(patientsProvider).valueOrNull ?? const <BedPatient>[];
    final statusFilter = ref.watch(wardTransfusionStatusFilterProvider);
    final patientFilter = ref.watch(wardTransfusionPatientFilterProvider);
    final myPatientsOnly = ref.watch(wardTransfusionMyPatientsProvider);
    final scopePatients = ref.watch(wardTransfusionScopePatientsProvider);

    Future<void> pickPatient() async {
      final picked = await pickFromActionSheet<String>(
        context: context,
        subtitle: '选择病人',
        options: [
          ('', '全部病人'),
          for (final p in scopePatients)
            (p.cureNo.trim(), _patientOptionLabel(scopePatients, p)),
        ],
      );
      if (picked != null) viewModel.selectPatient(picked);
    }

    Future<void> pickStatus() async {
      final picked = await pickFromActionSheet<String>(
        context: context,
        subtitle: '选择执行状态',
        options: wardTransfusionStatusOptions,
      );
      if (picked != null) viewModel.selectStatus(picked);
    }

    final statusLabel = switch (statusFilter) {
      'done' => '已结束',
      'cancelled' => '已取消/作废',
      'all' => '全部',
      _ => '待执行',
    };
    final selectedPatientName = _patientLabel(
      patients,
      const <String, dynamic>{},
      patientFilter,
    );
    final patientLabel = patientFilter.isEmpty
        ? '全部病人'
        : (selectedPatientName.isEmpty ? patientFilter : selectedPatientName);
    final showBatch = groupsAsync.maybeWhen(
      data: (groups) =>
          groups.any((g) => g.bags.any((b) => b['receiveEnabled'] == true)),
      orElse: () => false,
    );

    return Scaffold(
      appBar: NursingAppBar(
        title: '输血',
        actions: [
          if (showBatch)
            TButton(
              size: TButtonSize.small,
              variant: TButtonVariant.text,
              colorPreset: TButtonColorPreset.primary,
              onPressed: () => _startBatchCheck(context, ref),
              child: const Text('批量核对'),
            ),
        ],
        filters: [
          AppBarDropdownButton(
            label: myPatientsOnly ? '我的管辖' : '全病区',
            onTap: viewModel.toggleMyPatients,
          ),
          AppBarDropdownButton(label: patientLabel, onTap: pickPatient),
          AppBarDropdownButton(label: statusLabel, onTap: pickStatus),
        ],
      ),
      body: groupsAsync.when(
        loading: () => const Center(child: TLoading(size: 24)),
        error: (e, _) => NursingPullRefresh(
          onRefresh: viewModel.refresh,
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            children: [
              SizedBox(
                height: MediaQuery.sizeOf(context).height * 0.5,
                child: Center(child: TEmpty(emptyText: '$e')),
              ),
            ],
          ),
        ),
        data: (groups) {
          if (groups.isEmpty) {
            return NursingPullRefresh(
              onRefresh: viewModel.refresh,
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: [
                  SizedBox(
                    height: 240,
                    child: Center(
                      child: TEmpty(
                        emptyText: patientFilter.isNotEmpty
                            ? '该病人暂无输血记录'
                            : (statusFilter == 'cancelled'
                                  ? '暂无已取消/作废输血'
                                  : (statusFilter == 'pending'
                                        ? '暂无待执行输血'
                                        : '暂无输血记录')),
                      ),
                    ),
                  ),
                ],
              ),
            );
          }
          final td = context.tTheme;
          return NursingPullRefresh(
            onRefresh: viewModel.refresh,
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.only(bottom: 16),
              itemCount: groups.length,
              itemBuilder: (context, index) {
                final group = groups[index];
                return _buildGroup(context, group, patients, execVm, ref, td, skin);
              },
            ),
          );
        },
      ),
    );
  }

  /// 批量核对：直接进入用血核对连续扫码（退血流程已下线）。
  Future<void> _startBatchCheck(BuildContext context, WidgetRef ref) async {
    try {
      await ref
          .read(wardTransfusionViewModelProvider)
          .runBatchCheck(
            openScanner: (checks) async {
              if (!context.mounted) throw StateError('页面已关闭');
              await Navigator.of(context, rootNavigator: true).push<void>(
                MaterialPageRoute(
                  builder: (_) => TransfusionCheckContinuousScanPage(
                    initialChecks: checks,
                    typeFilter: 'ISSUE',
                  ),
                ),
              );
            },
          );
    } catch (e) {
      if (context.mounted) TToast.showText('$e', context: context);
    }
  }

  Widget _buildGroup(
    BuildContext context,
    TransfusionBagGroup group,
    List<BedPatient> patients,
    TransfusionExecViewModel execVm,
    WidgetRef ref,
    TThemeData td,
    AppSkin skin,
  ) {
    final first = group.first;
    final cureNo = '${first['cureNo'] ?? ''}'.trim();
    final patient = _patientLabel(patients, first, cureNo);
    final requestNo = '${first['requestNo'] ?? ''}'.trim();
    final productSummary = '${first['productSummary'] ?? ''}'.trim();
    final totalVolume = '${first['totalVolume'] ?? ''}'.trim();
    final caseStatus = '${first['transfusionStatus'] ?? ''}'.trim();
    final pending = group.pendingCount;
    final meta = [
      if (requestNo.isNotEmpty) '申请 $requestNo',
      if (productSummary.isNotEmpty) productSummary,
      if (totalVolume.isNotEmpty) '总量 $totalVolume',
    ].join(' · ');

    return Container(
      margin: const EdgeInsets.fromLTRB(8, 8, 8, 0),
      decoration: BoxDecoration(
        color: td.bgColorContainer,
        border: Border.all(color: td.componentStroke, width: 0.5),
        borderRadius: BorderRadius.circular(8),
      ),
      clipBehavior: Clip.antiAlias,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(12, 10, 12, 8),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Flexible(
                            child: TText(
                              patient.isEmpty ? '—' : patient,
                              font: td.fontTitleSmall,
                              style: TextStyle(
                                fontWeight: FontWeight.w600,
                                color: td.textColorPrimary,
                              ),
                            ),
                          ),
                          const SizedBox(width: 8),
                          TTag(
                            '${group.bags.length}袋',
                            colorPreset: TTagColorPreset.primary,
                            variant: TTagVariant.light,
                            size: TTagSize.small,
                            shape: TTagShape.round,
                          ),
                          const SizedBox(width: 6),
                          TText(
                            transfusionCaseStatusLabel(caseStatus),
                            font: td.fontBodySmall,
                            style: TextStyle(color: td.textColorSecondary),
                          ),
                        ],
                      ),
                      if (meta.isNotEmpty) ...[
                        const SizedBox(height: 2),
                        TText(
                          meta,
                          font: td.fontBodySmall,
                          style: TextStyle(color: td.textColorSecondary),
                        ),
                      ],
                      const SizedBox(height: 2),
                      TText(
                        _caseTimes(first),
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.textColorSecondary),
                      ),
                    ],
                  ),
                ),
                if (pending > 0)
                  TText(
                    '$pending袋待执行',
                    font: td.fontBodySmall,
                    style: TextStyle(color: td.brandColor),
                  ),
              ],
            ),
          ),
          for (var i = 0; i < group.bags.length; i++)
            _buildBagRow(
              context,
              group.bags[i],
              execVm,
              ref,
              td,
              skin,
              first: i == 0,
            ),
        ],
      ),
    );
  }

  Widget _buildBagRow(
    BuildContext context,
    Map<String, dynamic> bag,
    TransfusionExecViewModel execVm,
    WidgetRef ref,
    TThemeData td,
    AppSkin skin, {
    required bool first,
  }) {
    final bagNo = '${bag['bagNo'] ?? ''}'.trim();
    final product = '${bag['productName'] ?? ''}'.trim();
    final abo = '${bag['abo'] ?? ''}'.trim();
    final rh = '${bag['rh'] ?? ''}'.trim();
    final volume = '${bag['volumeText'] ?? ''}'.trim();
    final action = '${bag['nextAction'] ?? ''}'.trim();
    final bloodType = [abo, rh].where((e) => e.isNotEmpty).join(' ');
    final canExec = transfusionIsExecAction(action);
    final minutes = (bag['nextIntervalMinutes'] as num?)?.toInt();
    final reactionEntry = transfusionEntry(bag, 'REACTION');
    final canReportReaction = reactionEntry != null;
    final planTime = '${bag['planTime'] ?? ''}'.trim();
    final detail = [
      product,
      bloodType,
      volume,
    ].where((e) => e.isNotEmpty).join(' · ');
    final statusColor = transfusionBagStatusColor(
      bag,
      skin,
      fallback: td.textColorSecondary,
    );

    return Container(
      padding: const EdgeInsets.fromLTRB(12, 10, 8, 6),
      decoration: BoxDecoration(
        border: first
            ? null
            : Border(top: BorderSide(color: td.componentStroke, width: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                width: 3,
                height: 40,
                margin: const EdgeInsets.only(top: 2, right: 10),
                decoration: BoxDecoration(
                  color: statusColor,
                  borderRadius: BorderRadius.circular(2),
                ),
              ),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Flexible(
                          child: TText(
                            bagNo.isEmpty ? '—' : bagNo,
                            font: td.fontTitleSmall,
                            style: TextStyle(
                              fontWeight: FontWeight.w600,
                              color: td.textColorPrimary,
                            ),
                          ),
                        ),
                        const SizedBox(width: 6),
                        _statusPill(transfusionBagStatusLabel(bag)),
                      ],
                    ),
                    if (detail.isNotEmpty) ...[
                      const SizedBox(height: 3),
                      TText(
                        detail,
                        font: td.fontBodySmall,
                        style: TextStyle(color: td.textColorSecondary),
                      ),
                    ],
                    const SizedBox(height: 3),
                    TText(
                      _bagTimes(bag),
                      font: td.fontBodySmall,
                      style: TextStyle(color: td.textColorSecondary),
                    ),
                  ],
                ),
              ),
            ],
          ),
          if (planTime.isNotEmpty)
            Padding(
              padding: const EdgeInsets.only(left: 13, top: 4),
              child: TText(
                '计划输血 ${formatDateTime(planTime)}',
                font: td.fontBodySmall,
                style: TextStyle(color: statusColor),
              ),
            ),
          Row(
            children: [
              _linkButton(
                '详情',
                td.textColorSecondary,
                () => _openDetail(context, bag),
              ),
              Expanded(
                child: Wrap(
                  alignment: WrapAlignment.end,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  spacing: 6,
                  runSpacing: 4,
                  children: [
                    if (canReportReaction)
                      _linkButton(
                        '输血反应',
                        td.errorColor,
                        () => execVm.reportReaction(
                          context,
                          bag,
                          onDone: () =>
                              ref.invalidate(wardTransfusionBagsProvider),
                        ),
                      ),
                    if (canExec)
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.outline,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: () => execVm.run(
                          context,
                          bag,
                          onDone: () =>
                              ref.invalidate(wardTransfusionBagsProvider),
                        ),
                        child: Text(
                          transfusionActionLabel(
                            action,
                            intervalMinutes: minutes,
                            fallback: '${bag['nextActionName'] ?? ''}',
                          ),
                        ),
                      ),
                  ],
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _statusPill(String text) => TTag(
    text,
    colorPreset: _statusPreset(text),
    variant: TTagVariant.light,
    size: TTagSize.small,
    shape: TTagShape.round,
  );

  TTagColorPreset _statusPreset(String text) {
    if (text.contains('取消') || text.contains('作废')) {
      return TTagColorPreset.danger;
    }
    if (text.contains('结束') || text.contains('完成') || text.contains('回收')) {
      return TTagColorPreset.success;
    }
    if (text.contains('输注') || text.contains('开始')) {
      return TTagColorPreset.primary;
    }
    return TTagColorPreset.warning;
  }

  Widget _linkButton(String text, Color color, VoidCallback onPressed) =>
      TButton(
        size: TButtonSize.small,
        variant: TButtonVariant.text,
        colorPreset: TButtonColorPreset.primary,
        style: ButtonStyle(foregroundColor: WidgetStatePropertyAll(color)),
        onPressed: onPressed,
        child: Text(text),
      );

  /// 只读查看该血袋的流程执行、核对记录与已归档文书。
  Future<void> _openDetail(
    BuildContext context,
    Map<String, dynamic> bag,
  ) async {
    final transfusionId = '${bag['transfusionId'] ?? ''}'.trim();
    final bagId = '${bag['id'] ?? ''}'.trim();
    if (transfusionId.isEmpty || bagId.isEmpty) {
      TToast.showText('血袋信息缺失', context: context);
      return;
    }
    await Navigator.of(context, rootNavigator: true).push<void>(
      MaterialPageRoute(
        builder: (_) =>
            TransfusionDetailPage(transfusionId: transfusionId, bagId: bagId),
      ),
    );
  }

  static String _caseTimes(Map<String, dynamic> bag) {
    final parts = [
      if ('${bag['transfusionStartedAt'] ?? ''}'.trim().isNotEmpty)
        '开始 ${formatDateTime('${bag['transfusionStartedAt']}')}',
      if ('${bag['transfusionEndedAt'] ?? ''}'.trim().isNotEmpty)
        '结束 ${formatDateTime('${bag['transfusionEndedAt']}')}',
    ];
    return parts.isEmpty ? '尚未开始' : parts.join(' · ');
  }

  static String _bagTimes(Map<String, dynamic> bag) {
    final parts = [
      if ('${bag['receivedAt'] ?? ''}'.trim().isNotEmpty)
        '核收 ${formatDateTime('${bag['receivedAt']}')}',
      if ('${bag['startedAt'] ?? ''}'.trim().isNotEmpty)
        '开始 ${formatDateTime('${bag['startedAt']}')}',
      if ('${bag['endedAt'] ?? ''}'.trim().isNotEmpty)
        '结束 ${formatDateTime('${bag['endedAt']}')}',
      if ('${bag['returnedAt'] ?? ''}'.trim().isNotEmpty)
        '回收 ${formatDateTime('${bag['returnedAt']}')}',
    ];
    return parts.isEmpty ? '暂无执行时间' : parts.join(' · ');
  }

  static String _patientOptionLabel(List<BedPatient> patients, BedPatient p) {
    final label = _patientLabel(patients, {
      'bedNo': p.bedNo,
      'patientName': p.name,
    }, p.cureNo.trim());
    return label.isEmpty ? p.cureNo.trim() : label;
  }

  static String _patientLabel(
    List<BedPatient> patients,
    Map<String, dynamic> bag,
    String cureNo,
  ) {
    final bedNo = '${bag['bedNo'] ?? ''}'.trim();
    final name = '${bag['patientName'] ?? ''}'.trim();
    if (bedNo.isNotEmpty || name.isNotEmpty) {
      return [
        if (bedNo.isNotEmpty) '$bedNo床',
        if (name.isNotEmpty) name,
      ].join(' ');
    }
    if (cureNo.isEmpty) return '';
    for (final p in patients) {
      if (p.cureNo.trim() == cureNo) {
        final bed = p.bedNo.trim();
        final pName = p.name.trim();
        if (bed.isEmpty && pName.isEmpty) return '';
        if (bed.isEmpty) return pName;
        if (pName.isEmpty) return '$bed床';
        return '$bed床 $pName';
      }
    }
    return '';
  }
}
