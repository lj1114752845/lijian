import 'package:mobile_nursing/features/clinical/vitals_form_widgets.dart';
import 'package:mobile_nursing/features/clinical/vitals_time.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 体征录入 Tab：时点 / 状态 / 测温与数值字段。
class VitalsSlotTab extends StatelessWidget {
  const VitalsSlotTab({
    super.key,
    required this.timeMode,
    required this.timeModeLabel,
    required this.timeNote,
    required this.slotStatusLabel,
    required this.tempRouteLabel,
    required this.chartOn,
    required this.tempController,
    required this.pulseController,
    required this.respController,
    required this.hrController,
    required this.sbpController,
    required this.dbpController,
    required this.painController,
    required this.onVoice,
    required this.onPickTimeMode,
    required this.onPickTime,
    required this.onPickStatus,
    required this.onPickTempRoute,
  });

  final VitalsTimeMode timeMode;
  final String timeModeLabel;
  final String timeNote;
  final String slotStatusLabel;
  final String tempRouteLabel;
  final bool Function(String code) chartOn;
  final TextEditingController tempController;
  final TextEditingController pulseController;
  final TextEditingController respController;
  final TextEditingController hrController;
  final TextEditingController sbpController;
  final TextEditingController dbpController;
  final TextEditingController painController;
  final VoidCallback onVoice;
  final VoidCallback onPickTimeMode;
  final VoidCallback onPickTime;
  final VoidCallback onPickStatus;
  final VoidCallback onPickTempRoute;

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.fromLTRB(8, 8, 8, 0),
      children: [
        vitalsPickRow(context, [
          vitalsPickChip(
            context: context,
            label: '时点模式',
            value: timeModeLabel,
            onTap: onPickTimeMode,
          ),
          vitalsPickChip(
            context: context,
            label: timeMode == VitalsTimeMode.free ? '时间' : '时点',
            value: timeNote,
            onTap: onPickTime,
          ),
          vitalsPickChip(
            context: context,
            label: '状态',
            value: slotStatusLabel,
            onTap: onPickStatus,
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 6),
            child: TButton(
              size: TButtonSize.small,
              variant: TButtonVariant.text,
              colorPreset: TButtonColorPreset.primary,
              shape: TButtonShape.square,
              icon: const Icon(Icons.mic, size: 18),
              onPressed: onVoice,
            ),
          ),
        ]),
        const SizedBox(height: 8),
        if (chartOn('temp')) ...[
          vitalsPickRow(context, [
            vitalsPickChip(
              context: context,
              label: '测温部位',
              value: tempRouteLabel,
              onTap: onPickTempRoute,
            ),
            Expanded(
              child: TInput(
                controller: tempController,
                prefix: const Text('体温'),
                hintText: '℃',
                borderless: true,
                inputType: const TextInputType.numberWithOptions(decimal: true),
                clearButtonMode: TInputClearButtonMode.focused,
              ),
            ),
          ]),
          const SizedBox(height: 12),
        ],
        if (chartOn('pulse')) vitalsNumField(pulseController, '脉搏'),
        if (chartOn('resp')) vitalsNumField(respController, '呼吸'),
        if (chartOn('hr')) vitalsNumField(hrController, '心率'),
        if (chartOn('bp')) ...[
          vitalsNumField(sbpController, '收缩压'),
          vitalsNumField(dbpController, '舒张压'),
        ],
        if (chartOn('pain')) vitalsNumField(painController, '疼痛评分'),
        const SizedBox(height: 24),
      ],
    );
  }
}
