import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/api/qc_models.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/widgets/nursing_pull_refresh.dart';
import 'package:mob_nur_qc/core/widgets/qc_list_card.dart';
import 'package:mob_nur_qc/core/widgets/qc_status_tag.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

const _statusOptions = <(String?, String)>[
  (null, '全部状态'),
  ('ACTIVE', '在监'),
  ('CLEARED', '转归'),
  ('CANCELLED', '取消'),
];

const _riskCodeOptions = <(String?, String)>[
  (null, '全部风险'),
  ('FALL', '跌倒'),
  ('BED_FALL', '坠床'),
  ('PRESSURE', '压力性损伤'),
  ('PIPE', '导管'),
  ('RESTRAINT', '身体约束'),
  ('VTE', '静脉血栓'),
  ('NUTRITION', '营养风险'),
  ('PAIN', '疼痛'),
  ('ASPIRATION', '误吸'),
  ('WANDER', '走失'),
  ('SUICIDE', '自杀/自伤'),
];

final _riskStatusProvider = StateProvider<String?>((ref) => null);
final _riskCodeProvider = StateProvider<String?>((ref) => null);

final _riskListProvider = FutureProvider.autoDispose<List<QcRiskCase>>((ref) {
  ref.watch(qcRiskRealtimeBumpProvider);
  final status = ref.watch(_riskStatusProvider);
  final code = ref.watch(_riskCodeProvider);
  return ref
      .watch(qcRepositoryProvider)
      .listRiskCases(status: status, riskCode: code);
});

class RiskListPage extends ConsumerWidget {
  const RiskListPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(_riskListProvider);
    final status = ref.watch(_riskStatusProvider);
    final code = ref.watch(_riskCodeProvider);
    final statusLabel = _statusOptions
        .firstWhere((e) => e.$1 == status, orElse: () => (null, '全部状态'))
        .$2;
    final codeLabel = _riskCodeOptions
        .firstWhere((e) => e.$1 == code, orElse: () => (null, '全部风险'))
        .$2;
    final td = context.tTheme;
    return Scaffold(
      appBar: QcAppBar(
        actions: [
          qcFilterChip(
            label: statusLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '状态',
                options: _statusOptions,
              );
              if (picked == null) return;
              ref.read(_riskStatusProvider.notifier).state = picked.value;
            },
          ),
          qcFilterChip(
            label: codeLabel,
            onTap: () async {
              final picked = await pickFromActionSheet<String?>(
                context: context,
                subtitle: '风险类型',
                options: _riskCodeOptions,
              );
              if (picked == null) return;
              ref.read(_riskCodeProvider.notifier).state = picked.value;
            },
          ),
        ],
      ),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (rows) => NursingPullRefresh(
          onRefresh: () async => ref.invalidate(_riskListProvider),
          child: rows.isEmpty
              ? ListView(
                  physics: const AlwaysScrollableScrollPhysics(),
                  children: const [
                    SizedBox(
                      height: 160,
                      child: Center(child: TEmpty(emptyText: '暂无高危个案')),
                    ),
                  ],
                )
              : ListView.separated(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(8, 8, 8, 16),
                  itemCount: rows.length,
                  separatorBuilder: (_, _) => const SizedBox(height: 8),
                  itemBuilder: (context, i) {
                    final c = rows[i];
                    return QcListCard(
                      onTap: () => context.push('/risk/${c.id}'),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Expanded(
                                child: TText(
                                  c.riskName ?? c.riskCode,
                                  font: td.fontTitleSmall,
                                  style: const TextStyle(
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ),
                              const SizedBox(width: 8),
                              Wrap(
                                spacing: 4,
                                runSpacing: 4,
                                alignment: WrapAlignment.end,
                                children: [
                                  qcTag(
                                    c.statusLabel,
                                    color: qcRiskStatusColor(c.status),
                                  ),
                                  if (c.riskLevelLabel.isNotEmpty)
                                    qcTag(
                                      c.riskLevelLabel,
                                      color: qcRiskLevelColor(c.riskLevel),
                                    ),
                                  if ((c.reopenCount ?? 0) > 0)
                                    qcTag(
                                      '再入监×${c.reopenCount}',
                                      color: TTagColorPreset.primary,
                                    ),
                                ],
                              ),
                            ],
                          ),
                          const SizedBox(height: 6),
                          TText(
                            [
                              c.caseNo,
                              if (c.sourceLabel.trim().isNotEmpty)
                                c.sourceLabel.trim(),
                              if ((c.bedNo ?? '').isNotEmpty) '${c.bedNo}床',
                              if ((c.patientName ?? '').isNotEmpty)
                                c.patientName!,
                              if ((c.wardCode ?? '').trim().isNotEmpty)
                                '病区 ${c.wardCode!.trim()}',
                              c.cureNo,
                              if (c.openMeasureCount > 0)
                                '待办${c.openMeasureCount}',
                            ].where((s) => s.trim().isNotEmpty).join(' · '),
                            font: td.fontBodySmall,
                            style: TextStyle(color: td.textColorSecondary),
                          ),
                        ],
                      ),
                    );
                  },
                ),
        ),
      ),
    );
  }
}
