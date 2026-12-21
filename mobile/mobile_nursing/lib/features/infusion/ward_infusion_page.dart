import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/infusion/infusion_exec_view_model.dart';
import 'package:mobile_nursing/features/infusion/ward_infusion_view_model.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class WardInfusionPage extends ConsumerWidget {
  const WardInfusionPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final worksAsync = ref.watch(wardInfusionWorksProvider);
    final execVm = ref.read(infusionExecViewModelProvider);
    final patients = ref.watch(patientsProvider).valueOrNull ?? const [];

    ref.listen(workingWardProvider, (prev, next) {
      if (prev != next) ref.invalidate(wardInfusionWorksProvider);
    });

    return Scaffold(
      appBar: const NursingAppBar(title: '输液'),
      body: worksAsync.when(
        loading: () => const Center(child: TLoading(size: 24)),
        error: (e, _) => NursingPullRefresh(
          onRefresh: () async => ref.invalidate(wardInfusionWorksProvider),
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
              onRefresh: () async => ref.invalidate(wardInfusionWorksProvider),
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: const [
                  SizedBox(
                    height: 240,
                    child: Center(child: TEmpty(emptyText: '暂无待执行输液')),
                  ),
                ],
              ),
            );
          }
          final td = context.tTheme;
          return NursingPullRefresh(
            onRefresh: () async => ref.invalidate(wardInfusionWorksProvider),
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              itemCount: works.length,
              itemBuilder: (context, i) {
                final w = works[i];
                final title = '${w['title'] ?? ''}'.trim();
                final status = w['status'];
                final barcode = '${w['barcode'] ?? ''}'.trim();
                final cureNo = '${w['cureNo'] ?? ''}'.trim();
                final bed = bedsideBedLabel(patients, cureNo);
                final payload = w['payload'];
                final started =
                    payload is Map &&
                    '${payload['infusionPhase'] ?? ''}'.trim().toUpperCase() ==
                        'INFUSING';
                final actionLabel = started ? '结束' : '开始';
                final canAct = bedsideIsPending(status);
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
                                  bedsideWorkStatusLabel(status),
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
                        if (canAct)
                          TButton(
                            size: TButtonSize.small,
                            variant: TButtonVariant.outline,
                            colorPreset: TButtonColorPreset.primary,
                            onPressed: () => execVm.run(
                              context,
                              w,
                              onDone: () =>
                                  ref.invalidate(wardInfusionWorksProvider),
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
}
