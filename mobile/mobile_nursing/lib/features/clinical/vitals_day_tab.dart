import 'package:mobile_nursing/features/clinical/vitals_entry_form.dart';
import 'package:mobile_nursing/features/clinical/vitals_form_widgets.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 日项目 Tab：拉取出入量 + 当日出入量/排泄/体重等字段。
class VitalsDayTab extends StatelessWidget {
  const VitalsDayTab({
    super.key,
    required this.form,
    required this.saving,
    required this.onPullIo,
    required this.onVoice,
  });

  final VitalsEntryForm form;
  final bool saving;
  final VoidCallback onPullIo;
  final VoidCallback onVoice;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final fields =
        <({TextEditingController controller, String label, bool number})>[
          (controller: form.intake, label: '入量 ml', number: true),
          (controller: form.output, label: '出量 ml', number: true),
          (controller: form.urine, label: '尿量 ml', number: true),
          (controller: form.stool, label: '大便', number: false),
          (controller: form.drain, label: '引流量 ml', number: true),
          (controller: form.weight, label: '体重 kg', number: true),
          (controller: form.height, label: '身高 cm', number: true),
        ];
    return ListView(
      padding: const EdgeInsets.fromLTRB(8, 8, 8, 12),
      children: [
        DecoratedBox(
          decoration: BoxDecoration(
            color: td.bgColorContainer,
            borderRadius: BorderRadius.circular(td.radiusLarge),
            border: Border.all(color: td.componentStroke, width: 0.5),
          ),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.end,
              children: [
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.text,
                  colorPreset: TButtonColorPreset.primary,
                  shape: TButtonShape.square,
                  icon: const Icon(Icons.mic, size: 18),
                  onPressed: saving ? null : onVoice,
                ),
                const SizedBox(width: 8),
                TButton(
                  size: TButtonSize.small,
                  variant: TButtonVariant.outline,
                  colorPreset: TButtonColorPreset.primary,
                  onPressed: saving ? null : onPullIo,
                  child: const Text('拉取出入量'),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        DecoratedBox(
          decoration: BoxDecoration(
            color: td.bgColorContainer,
            borderRadius: BorderRadius.circular(td.radiusLarge),
            border: Border.all(color: td.componentStroke, width: 0.5),
          ),
          child: Padding(
            padding: const EdgeInsets.all(12),
            child: LayoutBuilder(
              builder: (context, constraints) {
                final half = (constraints.maxWidth - 8) / 2;
                return Wrap(
                  spacing: 8,
                  runSpacing: 12,
                  children: [
                    for (final field in fields)
                      SizedBox(
                        width: half,
                        child: vitalsLabeledField(
                          context,
                          controller: field.controller,
                          label: field.label,
                          number: field.number,
                        ),
                      ),
                    SizedBox(
                      width: constraints.maxWidth,
                      child: vitalsLabeledField(
                        context,
                        controller: form.allergy,
                        label: '过敏药物',
                        number: false,
                      ),
                    ),
                  ],
                );
              },
            ),
          ),
        ),
        const SizedBox(height: 24),
      ],
    );
  }
}
