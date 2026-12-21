import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:mobile_nursing/features/skin/skin_exec_view_model.dart';
import 'package:mobile_nursing/features/skin/skin_phase.dart';
import 'package:mobile_nursing/features/skin/ward_skin_view_model.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class WardSkinPage extends ConsumerWidget {
  const WardSkinPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final worksAsync = ref.watch(wardSkinWorksProvider);
    final execVm = ref.read(skinExecViewModelProvider);
    final patients = ref.watch(patientsProvider).valueOrNull ?? const [];

    ref.listen(workingWardProvider, (prev, next) {
      if (prev != next) ref.invalidate(wardSkinWorksProvider);
    });

    return Scaffold(
      appBar: const NursingAppBar(title: '皮试'),
      body: worksAsync.when(
        loading: () => const Center(child: TLoading(size: 24)),
        error: (e, _) => NursingPullRefresh(
          onRefresh: () async => ref.invalidate(wardSkinWorksProvider),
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
        data: (works) {
          if (works.isEmpty) {
            return NursingPullRefresh(
              onRefresh: () async => ref.invalidate(wardSkinWorksProvider),
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: const [
                  SizedBox(
                    height: 240,
                    child: Center(child: TEmpty(emptyText: '暂无待执行皮试')),
                  ),
                ],
              ),
            );
          }
          final td = context.tTheme;
          return NursingPullRefresh(
            onRefresh: () async => ref.invalidate(wardSkinWorksProvider),
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              itemCount: works.length,
              itemBuilder: (context, i) {
                final w = works[i];
                final title = '${w['title'] ?? ''}'.trim();
                final barcode = '${w['barcode'] ?? ''}'.trim();
                final cureNo = '${w['cureNo'] ?? ''}'.trim();
                final bed = _bedLabel(patients, cureNo);
                // 按钮文案用流程配置动作名；无则「执行」
                final actionName = '${w['nextActionName'] ?? ''}'.trim();
                final actionLabel = actionName.isEmpty ? '执行' : actionName;
                return DecoratedBox(
                  decoration: BoxDecoration(color: td.bgColorContainer),
                  child: Container(
                    padding: const EdgeInsets.fromLTRB(12, 10, 8, 10),
                    decoration: BoxDecoration(
                      border: Border(
                        bottom: BorderSide(
                          color: td.componentStroke,
                          width: 0.5,
                        ),
                      ),
                    ),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.center,
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              TText(
                                title.isEmpty ? '—' : title,
                                font: td.fontTitleSmall,
                                style: TextStyle(
                                  fontWeight: FontWeight.w600,
                                  color: td.textColorPrimary,
                                ),
                              ),
                              const SizedBox(height: 2),
                              TText(
                                [
                                  currentActionLabelOf(w),
                                  if (barcode.isNotEmpty) barcode,
                                  if (bed.isNotEmpty) bed,
                                  if (cureNo.isNotEmpty) cureNo,
                                ].join(' · '),
                                font: td.fontBodySmall,
                                style: TextStyle(color: td.textColorSecondary),
                              ),
                            ],
                          ),
                        ),
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.outline,
                          colorPreset: TButtonColorPreset.primary,
                          onPressed: () => execVm.run(
                            context,
                            w,
                            onDone: () => ref.invalidate(wardSkinWorksProvider),
                          ),
                          child: Text(actionLabel),
                        ),
                      ],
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

  static String _bedLabel(List<BedPatient> patients, String cureNo) {
    if (cureNo.isEmpty) return '';
    for (final p in patients) {
      if (p.cureNo.trim() == cureNo) {
        final bed = p.bedNo.trim();
        final name = p.name.trim();
        if (bed.isEmpty && name.isEmpty) return '';
        if (bed.isEmpty) return name;
        if (name.isEmpty) return '$bed床';
        return '$bed床 $name';
      }
    }
    return '';
  }
}
