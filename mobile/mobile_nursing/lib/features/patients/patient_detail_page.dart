import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/icons/health_icons.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/utils/nurse_level_style.dart';
import 'package:mobile_nursing/core/utils/risk_tag_color.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/clinical/clinical_modules.dart';
import 'package:mobile_nursing/features/patients/nurse_level_map_provider.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/patients/risk_tag_colors_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class PatientDetailPage extends ConsumerWidget {
  const PatientDetailPage({super.key, required this.cureNo});

  final String cureNo;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(patientByCureNoProvider(cureNo));
    final skin = ref.watch(skinProvider);
    final user = ref.watch(currentUserProvider);
    final riskColors = ref.watch(riskTagColorMapProvider).valueOrNull ?? RiskTagColorMap({});
    final nurseLevels = ref.watch(nurseLevelMapProvider).valueOrNull ?? NurseLevelMap({});
    final modules = clinicalModules
        .where((e) => user?.hasPermission(e.permission) ?? false)
        .toList();
    final encoded = Uri.encodeComponent(cureNo);
    final td = context.tTheme;

    return Scaffold(
      appBar: const TNavBar(
        useSafeArea: true,
        title: Text('病人详情'),
        useDefaultBack: true,
        centerTitle: false,
      ),
      body: async.when(
        loading: () => const Center(child: TLoading(size: 28)),
        error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
        data: (p) {
          if (p == null) {
            return const Center(child: TEmpty(emptyText: '未找到病人'));
          }
          final nameColor = p.isFemale ? Color(skin.nameFemale) : Color(skin.nameMale);
          return ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 16),
            children: [
              DecoratedBox(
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
                        children: [
                          TText(
                            '${p.bedNo.isEmpty ? '-' : p.bedNo}床',
                            font: td.fontTitleMedium,
                            style: TextStyle(color: Color(skin.primary), fontWeight: FontWeight.w700),
                          ),
                          const SizedBox(width: 12),
                          TText(
                            p.name,
                            font: td.fontTitleLarge,
                            style: TextStyle(color: nameColor, fontWeight: FontWeight.w700),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      TText(
                        '${p.isFemale ? '女' : '男'} · ${p.age}',
                        font: td.fontBodyMedium,
                        style: TextStyle(color: Color(skin.textSecondary)),
                      ),
                      const SizedBox(height: 8),
                      TText(
                        '诊疗号 ${p.cureNo}',
                        font: td.fontBodySmall,
                        style: TextStyle(color: Color(skin.textMuted)),
                      ),
                      if (p.admitDate.isNotEmpty)
                        TText(
                          '入院 ${p.admitDate}',
                          font: td.fontBodySmall,
                          style: TextStyle(color: Color(skin.textMuted)),
                        ),
                      const SizedBox(height: 8),
                      TText(
                        p.diagnosis.isEmpty ? '暂无诊断' : p.diagnosis,
                        style: TextStyle(color: Color(skin.text)),
                      ),
                      Builder(
                        builder: (_) {
                          final level = nurseLevels.resolve(
                            careLevelCode: p.careLevelCode,
                            careLevel: p.careLevel,
                          );
                          final risks = _splitRiskTags(p.riskTags ?? '');
                          if (level == null && risks.isEmpty) return const SizedBox.shrink();
                          return Padding(
                            padding: const EdgeInsets.only(top: 8),
                            child: Wrap(
                              spacing: 6,
                              runSpacing: 6,
                              children: [
                                if (level != null)
                                  Container(
                                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                                    decoration: BoxDecoration(
                                      color: level.bg,
                                      borderRadius: BorderRadius.circular(4),
                                    ),
                                    child: Text(
                                      level.name,
                                      style: TextStyle(
                                        fontSize: 12,
                                        fontWeight: FontWeight.w600,
                                        color: level.fg,
                                      ),
                                    ),
                                  ),
                                for (final tag in risks)
                                  Container(
                                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                                    decoration: BoxDecoration(
                                      color: riskColors.bgOf(tag),
                                      borderRadius: BorderRadius.circular(4),
                                    ),
                                    child: Text(
                                      tag,
                                      style: TextStyle(
                                        fontSize: 12,
                                        fontWeight: FontWeight.w600,
                                        color: riskColors.fgOf(tag),
                                      ),
                                    ),
                                  ),
                              ],
                            ),
                          );
                        },
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 16),
              if (modules.isNotEmpty)
                TCellGroup(
                  variant: TCellGroupVariant.card,
                  cells: [
                    for (final e in modules)
                      TCell(
                        title: Text(e.label),
                        image: CircleAvatar(
                          backgroundColor: e.color.withValues(alpha: 0.18),
                          child: HealthIcon(e.healthAsset, color: e.color, size: 20),
                        ),
                        arrow: true,
                        onTap: () {
                          // 一律走 /patients/:cureNo/...（含床旁）；勿 context.go 底栏病区 Tab
                          context.push('/patients/$encoded/${e.path}');
                        },
                      ),
                  ],
                )
              else
                TText(
                  '当前账号无临床模块权限',
                  font: td.fontBodySmall,
                  style: TextStyle(color: Color(skin.textMuted)),
                ),
            ],
          );
        },
      ),
    );
  }
}

List<String> _splitRiskTags(String raw) {
  return raw
      .split(RegExp(r'[,，;；\s]+'))
      .map((e) => e.trim())
      .where((e) => e.isNotEmpty)
      .toList();
}
