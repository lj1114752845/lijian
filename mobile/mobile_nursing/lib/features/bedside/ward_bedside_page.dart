import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/bedside/bedside_list_mapper.dart';
import 'package:mobile_nursing/features/bedside/bedside_row.dart';
import 'package:mobile_nursing/features/bedside/bedside_work_detail_page.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_match_dialogs.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_match_view_model.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_providers.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_widgets.dart';
import 'package:mobile_nursing/features/careop/care_op_exec_view_model.dart';
import 'package:mobile_nursing/features/clinical/ward_selected_patient.dart';
import 'package:mobile_nursing/features/infusion/infusion_exec_view_model.dart';
import 'package:mobile_nursing/features/lab/lab_exec_view_model.dart';
import 'package:mobile_nursing/features/med/med_exec_view_model.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:mobile_nursing/features/skin/skin_exec_view_model.dart';
import 'package:mobile_nursing/features/tasks/task_scan_page.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

extension on BedsideStatusFilter {
  String get label => switch (this) {
        BedsideStatusFilter.all => '全部',
        BedsideStatusFilter.pending => '未执行',
        BedsideStatusFilter.done => '已执行',
        BedsideStatusFilter.cancelled => '已取消/作废',
      };
}

class WardBedsidePage extends ConsumerStatefulWidget {
  const WardBedsidePage({super.key, this.initialType, this.lockedCureNo});

  /// 可选：med|infusion|skin|specimen
  final String? initialType;

  /// 病人详情进入：锁定该诊疗号，不跳底栏病区 Tab；可返回详情。
  final String? lockedCureNo;

  @override
  ConsumerState<WardBedsidePage> createState() => _WardBedsidePageState();
}

class _WardBedsidePageState extends ConsumerState<WardBedsidePage> {
  String get _lockedCure => (widget.lockedCureNo ?? '').trim();

  bool get _patientScoped => _lockedCure.isNotEmpty;

  void _refreshRows() {
    if (_patientScoped) {
      ref.invalidate(patientBedsideRowsProvider(_lockedCure));
      return;
    }
    ref.invalidate(wardBedsideRowsProvider);
  }

  @override
  void initState() {
    super.initState();
    final cat = _parseType(widget.initialType);
    final locked = _lockedCure;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      if (cat != null) {
        ref.read(bedsideCategoryFilterProvider.notifier).state = cat;
      }
      if (locked.isNotEmpty) {
        ref.read(wardSelectedCureNoProvider.notifier).state = locked;
      }
    });
  }

  @override
  void didUpdateWidget(covariant WardBedsidePage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.initialType != widget.initialType) {
      ref.read(bedsideCategoryFilterProvider.notifier).state = _parseType(widget.initialType);
    }
  }

  static BedsideCategory? _parseType(String? raw) {
    switch ((raw ?? '').trim().toLowerCase()) {
      case 'med':
        return BedsideCategory.med;
      case 'infusion':
        return BedsideCategory.infusion;
      case 'skin':
        return BedsideCategory.skin;
      case 'specimen':
        return BedsideCategory.specimen;
      case 'care_op':
        return BedsideCategory.careOp;
      case 'care_op_scan':
        return BedsideCategory.careOpScan;
      default:
        return null;
    }
  }

  /// 只读流程详情（对齐输血详情入口）；执行仍走「执行」按钮。
  /// 注意：row.id 是 UI 复合键（如 med:xxx），后端作业 id 在 raw['id']。
  Future<void> _openDetail(BedsideRow row) async {
    final workId = '${row.raw['id'] ?? ''}'.trim();
    if (workId.isEmpty) {
      TToast.showText('该作业缺少 id，无法查看详情', context: context);
      return;
    }
    await Navigator.of(context, rootNavigator: true).push<void>(
      MaterialPageRoute(builder: (_) => BedsideWorkDetailPage(workId: workId)),
    );
  }

  Future<void> _run(BedsideRow row) async {
    void onDone() => _refreshRows();
    switch (row.category) {
      case BedsideCategory.med:
        await ref.read(medExecViewModelProvider).run(context, row.raw, onDone: onDone);
      case BedsideCategory.infusion:
        await ref.read(infusionExecViewModelProvider).run(context, row.raw, onDone: onDone);
      case BedsideCategory.skin:
        await ref.read(skinExecViewModelProvider).run(context, row.raw, onDone: onDone);
      case BedsideCategory.specimen:
        await ref.read(labExecViewModelProvider).run(context, row.raw, onDone: onDone);
      case BedsideCategory.careOp:
      case BedsideCategory.careOpScan:
        await ref.read(careOpExecViewModelProvider).run(context, row.raw, onDone: onDone);
    }
  }

  Future<void> _matchScan(String cureNo) async {
    final patients = ref.read(patientsProvider).valueOrNull ?? const <BedPatient>[];
    final bed = bedsideBedLabel(patients, cureNo).ifEmpty(cureNo);
    final proofs = await Navigator.of(context, rootNavigator: true).push<List<Map<String, String>>>(
      MaterialPageRoute(
        builder: (_) => TaskScanPage(
          title: '床旁执行',
          summary: bed.isEmpty ? '扫物品条码匹配作业' : '$bed · 扫物品条码匹配作业',
          progressHint: '请扫描药品 / 标本条码',
          steps: const [
            TaskScanStep(
              op: 'scan',
              label: '物品条码',
              expect: 'match.barcode',
              scope: 'task',
              acceptAny: true,
            ),
          ],
        ),
      ),
    );
    if (proofs == null || !mounted) return;
    final matchVm = ref.read(wardBedsideMatchViewModelProvider);
    final barcode = matchVm.barcodeFromProofs(proofs);
    if (barcode.isEmpty) {
      TToast.showText('未扫到条码', context: context);
      return;
    }
    try {
      final row = await matchVm.resolveMatchedRow(
        cureNo: cureNo,
        barcode: barcode,
        patients: patients,
        pickCandidateId: (hit) => pickBedsideMatchCandidate(context, hit),
      );
      if (row == null) {
        if (mounted) TToast.showText('未选择作业', context: context);
        return;
      }
      if (!mounted) return;
      final ok = await confirmBedsideMatchedWork(context, row: row, patients: patients);
      if (ok != true || !mounted) return;
      await _run(row);
    } catch (e) {
      if (!mounted || (e is ApiException && e.suppressToast)) return;
      final msg = e is ApiException
          ? e.message
          : (e is StateError ? e.message : '$e');
      TToast.showText(msg, context: context);
    }
  }

  Future<void> _pickStatus() async {
    final current = ref.read(bedsideStatusFilterProvider);
    final picked = await showAppBarDropdown<BedsideStatusFilter>(
      context: context,
      belowToolbarExtra: nursingFilterBarHeight,
      builder: (close) => ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.symmetric(vertical: 6),
        children: [
          for (final opt in BedsideStatusFilter.values)
            BedsideFilterTile(
              title: opt.label,
              selected: opt == current,
              onTap: () => close(opt),
            ),
        ],
      ),
    );
    if (picked == null) return;
    ref.read(bedsideStatusFilterProvider.notifier).state = picked;
  }

  Future<void> _pickCategory() async {
    final current = ref.read(bedsideCategoryFilterProvider);
    final options = <(BedsideCategory?, String)>[
      (null, '全部类别'),
      (BedsideCategory.med, '用药'),
      (BedsideCategory.infusion, '输液'),
      (BedsideCategory.skin, '皮试'),
      (BedsideCategory.specimen, '标本采集'),
      (BedsideCategory.careOp, '护理治疗'),
      (BedsideCategory.careOpScan, '护理治疗·器具'),
    ];
    final picked = await showAppBarDropdown<String>(
      context: context,
      belowToolbarExtra: nursingFilterBarHeight,
      builder: (close) => ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.symmetric(vertical: 6),
        children: [
          for (final opt in options)
            BedsideFilterTile(
              title: opt.$2,
              selected: opt.$1 == current,
              onTap: () => close(opt.$1?.name ?? ''),
            ),
        ],
      ),
    );
    if (picked == null) return;
    ref.read(bedsideCategoryFilterProvider.notifier).state = _parseType(picked);
  }

  Future<void> _pickPatient(List<BedPatient> patients, String? effective) async {
    final sorted = [...patients]..sort((a, b) => bedsideBedLabel(patients, a.cureNo).compareTo(bedsideBedLabel(patients, b.cureNo)));
    final picked = await showAppBarDropdown<String>(
      context: context,
      belowToolbarExtra: nursingFilterBarHeight,
      builder: (close) => ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.symmetric(vertical: 6),
        children: [
          BedsideFilterTile(
            title: '全部病人',
            selected: effective == null,
            onTap: () => close(''),
          ),
          for (final p in sorted)
            BedsideFilterTile(
              title: bedsideBedLabel(patients, p.cureNo.trim()).ifEmpty(p.cureNo),
              selected: p.cureNo.trim() == effective,
              onTap: () => close(p.cureNo.trim()),
            ),
        ],
      ),
    );
    if (picked == null) return;
    ref.read(wardSelectedCureNoProvider.notifier).state = picked.isEmpty ? null : picked;
  }

  @override
  Widget build(BuildContext context) {
    final rowsAsync = _patientScoped
        ? ref.watch(patientBedsideRowsProvider(_lockedCure))
        : ref.watch(wardBedsideRowsProvider);
    final patients = ref.watch(patientsProvider).valueOrNull ?? const [];
    final statusFilter = ref.watch(bedsideStatusFilterProvider);
    final categoryFilter = ref.watch(bedsideCategoryFilterProvider);
    final myPatientsOnly = ref.watch(bedsideMyPatientsProvider);
    final empNo = ref.watch(currentUserProvider)?.empNo.trim() ?? '';
    final myCureNos = {
      for (final p in patients)
        if (_isMyCharge(p, empNo)) p.cureNo.trim(),
    };
    final scopePatients =
        myPatientsOnly ? patients.where((p) => myCureNos.contains(p.cureNo.trim())).toList() : patients;
    final cureNo = ref.watch(wardSelectedCureNoProvider);
    final effectiveCure = _patientScoped
        ? _lockedCure
        : (cureNo != null && scopePatients.any((p) => p.cureNo.trim() == cureNo) ? cureNo : null);
    final patientLabel = effectiveCure == null
        ? '全部病人'
        : bedsideBedLabel(patients, effectiveCure).ifEmpty(effectiveCure);

    ref.listen(workingWardProvider, (prev, next) {
      if (prev != next) {
        if (_patientScoped) {
          _refreshRows();
          return;
        }
        ref.read(wardSelectedCureNoProvider.notifier).state = null;
        _refreshRows();
      }
    });

    return Scaffold(
      appBar: NursingAppBar(
        title: _patientScoped ? '床旁执行 · $patientLabel' : '床旁执行',
        actions: [
          if (statusFilter == BedsideStatusFilter.pending ||
              statusFilter == BedsideStatusFilter.all)
            TButton(
              size: TButtonSize.small,
              variant: TButtonVariant.text,
              colorPreset: TButtonColorPreset.primary,
              onPressed: () {
                if (effectiveCure == null) {
                  TToast.showText('请先选择病人', context: context);
                  return;
                }
                _matchScan(effectiveCure);
              },
              child: const Text('扫码匹配'),
            ),
        ],
        filters: [
          if (!_patientScoped)
            AppBarDropdownButton(
              label: myPatientsOnly ? '我的管辖' : '全病区',
              onTap: () {
                final next = !ref.read(bedsideMyPatientsProvider);
                ref.read(bedsideMyPatientsProvider.notifier).state = next;
                if (next && cureNo != null && !myCureNos.contains(cureNo)) {
                  ref.read(wardSelectedCureNoProvider.notifier).state = null;
                }
              },
            ),
          AppBarDropdownButton(
            label: statusFilter.label,
            onTap: _pickStatus,
          ),
          AppBarDropdownButton(
            label: categoryFilter?.label ?? '全部类别',
            onTap: _pickCategory,
          ),
          if (!_patientScoped)
            AppBarDropdownButton(
              label: patientLabel,
              onTap: () => _pickPatient(scopePatients, effectiveCure),
            ),
        ],
      ),
      body: rowsAsync.when(
        loading: () => const Center(child: TLoading(size: 24)),
        error: (e, _) => NursingPullRefresh(
          onRefresh: () async => _refreshRows(),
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
        data: (all) {
          var rows = all;
          if (categoryFilter != null) {
            rows = rows.where((r) => r.category == categoryFilter).toList();
          }
          if (effectiveCure != null) {
            rows = rows.where((r) => r.cureNo == effectiveCure).toList();
          }
          if (rows.isEmpty) {
            return NursingPullRefresh(
              onRefresh: () async => _refreshRows(),
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: [
                  SizedBox(
                    height: 240,
                    child: Center(
                      child: TEmpty(
                        emptyText: switch (statusFilter) {
                          BedsideStatusFilter.pending => '暂无未执行床旁作业',
                          BedsideStatusFilter.done => '暂无已执行床旁作业',
                          BedsideStatusFilter.cancelled => '暂无已取消/作废床旁作业',
                          BedsideStatusFilter.all => '暂无床旁作业',
                        },
                      ),
                    ),
                  ),
                ],
              ),
            );
          }
          return NursingPullRefresh(
            onRefresh: () async => _refreshRows(),
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              itemCount: rows.length,
              itemBuilder: (context, i) {
                final row = rows[i];
                return BedsideWorkTile(
                  row: row,
                  bed: bedsideBedLabel(patients, row.cureNo),
                  onDetail: () => _openDetail(row),
                  onRun: () => _run(row),
                );
              },
            ),
          );
        },
      ),
    );
  }
}

extension on String {
  String ifEmpty(String fallback) => trim().isEmpty ? fallback : this;
}

bool _isMyCharge(BedPatient patient, String empNo) {
  // 「我的管辖」：责护=本人；无责护兜底可见（与服务端过滤口径一致）
  if (patient.nurses.isEmpty) return true;
  if (empNo.isEmpty) return false;
  return patient.nurses.any((n) => n.empNo.trim() == empNo);
}


