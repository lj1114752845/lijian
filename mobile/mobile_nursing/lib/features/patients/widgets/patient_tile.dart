import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/utils/nurse_level_style.dart';
import 'package:mobile_nursing/core/utils/risk_tag_color.dart';
import 'package:mobile_nursing/features/patients/nurse_level_map_provider.dart';
import 'package:mobile_nursing/features/patients/risk_tag_colors_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

class PatientTile extends ConsumerWidget {
  const PatientTile({
    super.key,
    required this.patient,
    this.onTap,
    this.onBedTap,
    this.trailing,
  });

  final BedPatient patient;
  final VoidCallback? onTap;
  final VoidCallback? onBedTap;
  final Widget? trailing;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final td = context.tTheme;
    final nameColor = patient.isFemale
        ? Color(skin.nameFemale)
        : Color(skin.nameMale);
    final colorMap =
        ref.watch(riskTagColorMapProvider).valueOrNull ?? RiskTagColorMap({});
    final nurseLevels =
        ref.watch(nurseLevelMapProvider).valueOrNull ?? NurseLevelMap({});
    final tags = _compactTags(
      patient,
      colorMap,
      nurseLevels,
      fallbackBg: Color(skin.actionBg),
      fallbackFg: Color(skin.primary),
    );

    return Material(
      color: td.bgColorContainer,
      child: InkWell(
        onTap: onTap,
        child: Container(
          padding: const EdgeInsets.fromLTRB(12, 8, 8, 8),
          decoration: BoxDecoration(
            border: Border(
              bottom: BorderSide(color: td.componentStroke, width: 0.5),
            ),
          ),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              SizedBox(
                width: 40,
                child: InkWell(
                  onTap: onBedTap,
                  borderRadius: BorderRadius.circular(4),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 4),
                    child: Text(
                      patient.bedNo.isEmpty ? '-' : patient.bedNo,
                      textAlign: TextAlign.center,
                      style: TextStyle(
                        fontSize: 16,
                        fontWeight: FontWeight.w700,
                        color: Color(skin.primary),
                        height: 1.1,
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Flexible(
                          child: Text(
                            patient.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w600,
                              color: nameColor,
                              height: 1.15,
                            ),
                          ),
                        ),
                        const SizedBox(width: 6),
                        Text(
                          '${patient.isFemale ? '女' : '男'} ${patient.age}',
                          style: TextStyle(
                            fontSize: 12,
                            color: td.textColorPlaceholder,
                            height: 1.15,
                          ),
                        ),
                      ],
                    ),
                    if (patient.diagnosis.isNotEmpty) ...[
                      const SizedBox(height: 2),
                      Text(
                        patient.diagnosis,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 12,
                          color: td.textColorSecondary,
                          height: 1.2,
                        ),
                      ),
                    ],
                    if (tags.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Wrap(
                        spacing: 4,
                        runSpacing: 4,
                        children: [
                          for (final t in tags)
                            Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 5,
                                vertical: 1,
                              ),
                              decoration: BoxDecoration(
                                color: t.bg,
                                borderRadius: BorderRadius.circular(3),
                              ),
                              child: Text(
                                t.text,
                                style: TextStyle(
                                  fontSize: 12,
                                  height: 1.2,
                                  fontWeight: FontWeight.w600,
                                  color: t.fg,
                                ),
                              ),
                            ),
                        ],
                      ),
                    ],
                  ],
                ),
              ),
              if (trailing != null)
                trailing!
              else
                Icon(
                  TIcons.chevron_right,
                  size: 18,
                  color: td.textColorPlaceholder,
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _TagSpec {
  const _TagSpec(this.text, this.bg, this.fg);
  final String text;
  final Color bg;
  final Color fg;
}

List<_TagSpec> _compactTags(
  BedPatient p,
  RiskTagColorMap colors,
  NurseLevelMap nurseLevels, {
  required Color fallbackBg,
  required Color fallbackFg,
}) {
  final out = <_TagSpec>[];
  final level = nurseLevels.resolve(
    careLevelCode: p.careLevelCode,
    careLevel: p.careLevel,
  );
  if (level != null) {
    out.add(_TagSpec(level.name, level.bg, level.fg));
  } else if (p.careLevel.trim().isNotEmpty) {
    out.add(_TagSpec(p.careLevel.trim(), fallbackBg, fallbackFg));
  }
  final raw = (p.riskTags ?? '').trim();
  if (raw.isEmpty) return out;
  for (final part in raw.split(RegExp(r'[,，;；\s]+'))) {
    final t = part.trim();
    if (t.isEmpty) continue;
    final bg = colors.bgOf(t);
    out.add(_TagSpec(t, bg, contrastOn(bg)));
    if (out.length >= 6) break;
  }
  return out;
}
