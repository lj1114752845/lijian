import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/utils/format.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

const _statusOptions = <(String?, String)>[
  (null, '全部状态'),
  ('SUBMITTED', '待处理'),
  ('RETURNED', '已退回'),
  ('ANALYZING', '分析中'),
  ('IMPROVING', '整改中'),
  ('CLOSED', '已结案'),
  ('DRAFT', '草稿'),
];

const _kindOptions = <(String?, String)>[
  (null, '全部性质'),
  ('HAPPENED', '已发生'),
  ('HAZARD', '隐患'),
];

enum _OrgMode { all, dept, ward }

class _OrgPick {
  const _OrgPick.all()
      : mode = _OrgMode.all,
        code = null;
  const _OrgPick.dept(this.code) : mode = _OrgMode.dept;
  const _OrgPick.ward(this.code) : mode = _OrgMode.ward;

  final _OrgMode mode;
  final String? code;
}

final _statusFilterProvider = StateProvider<String?>((ref) => null);
final _typeFilterProvider = StateProvider<String?>((ref) => null);
final _kindFilterProvider = StateProvider<String?>((ref) => null);
final _orgModeProvider = StateProvider<_OrgMode>((ref) => _OrgMode.all);
final _deptFilterProvider = StateProvider<String?>((ref) => null);
final _wardFilterProvider = StateProvider<String?>((ref) => null);

final _adverseTypeOptionsProvider =
    FutureProvider.autoDispose<List<QcMetadataLookup>>((ref) {
  return ref.watch(qcRepositoryProvider).listMetadataLookups('ADVERSE_EVENT_TYPE');
});

final _adverseDeptsProvider = FutureProvider.autoDispose<List<QcDeptLookup>>((ref) {
  return ref.watch(qcRepositoryProvider).listDeptLookups();
});

final _adverseListProvider = FutureProvider.autoDispose<List<AdverseEvent>>((ref) async {
  ref.watch(qcAdverseRealtimeBumpProvider);
  final status = ref.watch(_statusFilterProvider);
  final type = ref.watch(_typeFilterProvider);
  final kind = ref.watch(_kindFilterProvider);
  final org = ref.watch(_orgModeProvider);
  final dept = ref.watch(_deptFilterProvider);
  final ward = ref.watch(_wardFilterProvider);
  if (org == _OrgMode.dept && (dept == null || dept.isEmpty)) return const [];
  if (org == _OrgMode.ward && (ward == null || ward.isEmpty)) return const [];
  return ref.watch(qcRepositoryProvider).listAdverseEvents(
        status: status,
        eventType: type,
        occurrenceKind: kind,
        deptCode: org == _OrgMode.dept ? dept : null,
        wardCode: org == _OrgMode.ward ? ward : null,
      );
});

class AdverseListPage extends ConsumerWidget {
  const AdverseListPage({super.key});

  Future<void> _pickOrg(
    BuildContext context,
    WidgetRef ref, {
    required List<QcDeptLookup> deptOpts,
    required List<QcDeptLookup> wardOpts,
  }) async {
    final picked = await pickFromActionSheet<_OrgPick>(
      context: context,
      subtitle: '范围',
      options: [
        (const _OrgPick.all(), '全部'),
        for (final d in deptOpts) (_OrgPick.dept(d.code), '${d.name}'),
        for (final w in wardOpts) (_OrgPick.ward(w.code), '${w.name}'),
      ],
    );
    if (picked == null) return;
    final v = picked.value;
    ref.read(_orgModeProvider.notifier).state = v.mode;
    switch (v.mode) {
      case _OrgMode.all:
        ref.read(_deptFilterProvider.notifier).state = null;
        ref.read(_wardFilterProvider.notifier).state = null;
      case _OrgMode.dept:
        ref.read(_deptFilterProvider.notifier).state = v.code;
        ref.read(_wardFilterProvider.notifier).state = null;
      case _OrgMode.ward:
        ref.read(_wardFilterProvider.notifier).state = v.code;
        ref.read(_deptFilterProvider.notifier).state = null;
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(_adverseListProvider);
    final types = ref.watch(_adverseTypeOptionsProvider).valueOrNull ?? const [];
    final depts = ref.watch(_adverseDeptsProvider).valueOrNull ?? const [];
    final deptOpts = depts.where((d) => d.type.toUpperCase() == 'DEPT').toList();
    final wardOpts = depts.where((d) => d.type.toUpperCase() == 'WARD').toList();
    final status = ref.watch(_statusFilterProvider);
    final type = ref.watch(_typeFilterProvider);
    final kind = ref.watch(_kindFilterProvider);
    final org = ref.watch(_orgModeProvider);
    final dept = ref.watch(_deptFilterProvider);
    final ward = ref.watch(_wardFilterProvider);
    final statusLabel =
        _statusOptions.firstWhere((e) => e.$1 == status, orElse: () => (null, '全部状态')).$2;
    final kindLabel =
        _kindOptions.firstWhere((e) => e.$1 == kind, orElse: () => (null, '全部性质')).$2;
    String typeLabel = '全部类型';
    if (type != null) {
      typeLabel = types
          .where((t) => t.code == type)
          .map((t) => t.name)
          .followedBy([type])
          .first;
    }
    final orgLabel = switch (org) {
      _OrgMode.all => '全部',
      _OrgMode.dept => deptOpts
          .where((d) => d.code == dept)
          .map((d) => d.name)
          .followedBy([dept ?? '请选科室'])
          .first,
      _OrgMode.ward => wardOpts
          .where((d) => d.code == ward)
          .map((d) => d.name)
          .followedBy([ward ?? '请选病区'])
          .first,
    };
    final td = context.tTheme;

    return Scaffold(
      appBar: QcAppBar(
        actions: [
          qcFilterChip(
            label: orgLabel,
            onTap: () => _pickOrg(context, ref, deptOpts: deptOpts, wardOpts: wardOpts),
          ),
          qcFilterChip(
            label: statusLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '状态',
                options: _statusOptions,
              );
              if (picked == null) return;
              ref.read(_statusFilterProvider.notifier).state = picked.value;
            },
          ),
          qcFilterChip(
            label: typeLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '类型',
                options: [
                  (null, '全部类型'),
                  for (final t in types) (t.code, t.name),
                ],
              );
              if (picked == null) return;
              ref.read(_typeFilterProvider.notifier).state = picked.value;
            },
          ),
          qcFilterChip(
            label: kindLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '性质',
                options: _kindOptions,
              );
              if (picked == null) return;
              ref.read(_kindFilterProvider.notifier).state = picked.value;
            },
          ),
        ],
      ),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (rows) {
          final emptyHint = (org == _OrgMode.dept && dept == null)
              ? '请选科室'
              : (org == _OrgMode.ward && ward == null)
                  ? '请选病区'
                  : '暂无事件';
          if (rows.isEmpty) {
            return NursingPullRefresh(
              onRefresh: () async => ref.invalidate(_adverseListProvider),
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: [
                  SizedBox(
                    height: 160,
                    child: Center(child: TEmpty(emptyText: emptyHint)),
                  ),
                ],
              ),
            );
          }
          return NursingPullRefresh(
            onRefresh: () async => ref.invalidate(_adverseListProvider),
            child: ListView.separated(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(8, 8, 8, 16),
              itemCount: rows.length,
              separatorBuilder: (_, _) => const SizedBox(height: 8),
              itemBuilder: (context, i) {
                final e = rows[i];
                final patient = [
                  if ((e.bedNo ?? '').isNotEmpty) '${e.bedNo}床',
                  if ((e.patientName ?? '').isNotEmpty) e.patientName!,
                ].join(' ');
                return GestureDetector(
                  onTap: () => context.push('/adverse/${e.id}'),
                  child: DecoratedBox(
                    decoration: BoxDecoration(
                      color: td.bgColorContainer,
                      borderRadius: BorderRadius.circular(td.radiusLarge),
                      border: Border.all(color: td.componentStroke, width: 0.5),
                    ),
                    child: Padding(
                      padding: const EdgeInsets.all(12),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Expanded(
                                child: TText(
                                  e.title.isEmpty ? e.eventNo : e.title,
                                  font: td.fontTitleSmall,
                                  style: const TextStyle(fontWeight: FontWeight.w600),
                                ),
                              ),
                              const SizedBox(width: 8),
                              qcTag(
                                e.statusLabel,
                                color: qcAdverseStatusColor(e.status),
                              ),
                            ],
                          ),
                          const SizedBox(height: 6),
                          Wrap(
                            spacing: 6,
                            runSpacing: 4,
                            children: [
                              if (e.occurrenceKindLabel.isNotEmpty)
                                qcTag(
                                  e.occurrenceKindLabel,
                                  color: qcOccurrenceKindColor(e.occurrenceKind),
                                ),
                              if (e.severityLabel.isNotEmpty) qcTag(e.severityLabel),
                              if (e.eventTypeLabel.isNotEmpty) qcTag(e.eventTypeLabel),
                            ],
                          ),
                          const SizedBox(height: 6),
                          TText(
                            [
                              e.eventNo,
                              if (patient.isNotEmpty) patient,
                              if ((e.wardName ?? '').isNotEmpty) e.wardName!,
                            ].where((s) => s.trim().isNotEmpty).join(' · '),
                            font: td.fontBodySmall,
                            style: TextStyle(color: td.textColorSecondary),
                          ),
                          const SizedBox(height: 4),
                          TText(
                            formatDateTime(e.occurredAt),
                            font: td.fontBodySmall,
                            style: TextStyle(color: td.textColorPlaceholder),
                          ),
                        ],
                      ),
                    ),
                  ),
                );
              },
            ),
          );
        },
      ),
    );
  }
}
