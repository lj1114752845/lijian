import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 紧凑任务行：两行信息 + 右侧执行，适合任务多时快速浏览。
class CompactTaskTile extends ConsumerWidget {
  const CompactTaskTile({
    super.key,
    required this.task,
    this.showPatient = false,
    this.showPlainStatus = false,
    this.showType = true,
    this.onComplete,
    this.onFill,
    this.onViewEvidence,
  });

  final NurseTask task;
  final bool showPatient;
  /// 「全部」时标出待办/已完成/已取消。
  final bool showPlainStatus;
  /// 副标题是否带任务类型。
  final bool showType;
  final Future<void> Function()? onComplete;
  /// SHEET 填写入口；与 onComplete 互斥时优先显示「填写」
  final Future<void> Function()? onFill;
  /// 已完成挂证：只读查看证据
  final Future<void> Function()? onViewEvidence;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final skin = ref.watch(skinProvider);
    final source = nurseTaskTypeLabel(
      task.taskType,
      title: task.title,
      sourceRefId: task.sourceRefId,
    );
    final clock = formatDateTime(task.planTime);
    final titleText = task.title.trim();
    final content = (task.content ?? '').trim();
    final contentClean =
        content.startsWith('打回：') || content.startsWith('打回:') ? '' : content;
    final surgeryNote = nurseTaskSurgeryNote(task.payload);
    final meta = <String>[
      if (showType && source != '—') source,
      if (clock.isNotEmpty && clock != '-') clock,
      if ((task.freq ?? '').isNotEmpty) task.freq!,
      if (surgeryNote.isNotEmpty) surgeryNote,
      if ((task.usageText ?? '').trim().isNotEmpty) task.usageText!.trim(),
      if (contentClean.isNotEmpty && contentClean != titleText) contentClean,
    ].join(' · ');

    final chip = taskStatusChip(
      status: task.status,
      dueTime: task.dueTime,
      completeTime: task.completeTime,
      showPlainStatus: showPlainStatus,
    );
    final statusTag = chip?.text;
    final tagColor = chip == null || !chip.warn
        ? taskStatusColor(task.status, skin)
        : Color(skin.age);
    final showFill = onFill != null && task.canComplete;
    final showComplete = !showFill && onComplete != null && task.canComplete;
    final showViewEvidence = !showFill &&
        !showComplete &&
        onViewEvidence != null &&
        task.isCareEvidence &&
        task.hasCareEvidenceFilled;

    return Material(
      color: Color(skin.surface),
      child: Container(
        padding: const EdgeInsets.fromLTRB(10, 8, 8, 8),
        decoration: BoxDecoration(
          border: Border(
            bottom: BorderSide(color: Color(skin.border), width: 0.5),
          ),
        ),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      if (showPatient) ...[
                        Text(
                          '${(task.bedNo ?? '').isEmpty ? '-' : task.bedNo}床',
                          style: TextStyle(
                            color: Color(skin.primary),
                            fontWeight: FontWeight.w700,
                            fontSize: 13,
                            height: 1.2,
                          ),
                        ),
                        const SizedBox(width: 6),
                        if ((task.patientName ?? '').isNotEmpty) ...[
                          ConstrainedBox(
                            constraints: const BoxConstraints(maxWidth: 56),
                            child: Text(
                              task.patientName!,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: Color(skin.text),
                                fontWeight: FontWeight.w600,
                                fontSize: 13,
                                height: 1.2,
                              ),
                            ),
                          ),
                          const SizedBox(width: 6),
                        ],
                      ],
                      Flexible(
                        child: Text(
                          titleText.isEmpty ? task.title : titleText,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            color: Color(skin.text),
                            fontWeight: FontWeight.w600,
                            fontSize: 14,
                            height: 1.2,
                          ),
                        ),
                      ),
                      if (task.qcRiskOriginBadge != null) ...[
                        const SizedBox(width: 6),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                          decoration: BoxDecoration(
                            color: Color(skin.age).withValues(alpha: 0.12),
                            borderRadius: BorderRadius.circular(4),
                          ),
                          child: Text(
                            task.qcRiskOriginBadge!,
                            style: TextStyle(
                              color: Color(skin.age),
                              fontSize: 12,
                              fontWeight: FontWeight.w600,
                              height: 1.2,
                            ),
                          ),
                        ),
                      ],
                      if (statusTag != null) ...[
                        const SizedBox(width: 6),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                          decoration: BoxDecoration(
                            color: tagColor.withValues(alpha: 0.12),
                            borderRadius: BorderRadius.circular(4),
                          ),
                          child: Text(
                            statusTag,
                            style: TextStyle(
                              color: tagColor,
                              fontSize: 12,
                              fontWeight: FontWeight.w600,
                              height: 1.2,
                            ),
                          ),
                        ),
                      ],
                    ],
                  ),
                  if (meta.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    Text(
                      meta,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        color: Color(skin.textMuted),
                        fontSize: 12,
                        height: 1.25,
                      ),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(width: 6),
            if (showFill)
              TButton(
                size: TButtonSize.extraSmall,
                variant: TButtonVariant.fill,
                colorPreset: TButtonColorPreset.primary,
                onPressed: () => onFill?.call(),
                child: const Text('填写'),
              )
            else if (showComplete)
              TButton(
                size: TButtonSize.extraSmall,
                variant: TButtonVariant.fill,
                colorPreset: TButtonColorPreset.primary,
                onPressed: () => onComplete?.call(),
                child: const Text('执行'),
              )
            else if (showViewEvidence)
              TButton(
                size: TButtonSize.extraSmall,
                variant: TButtonVariant.outline,
                colorPreset: TButtonColorPreset.primary,
                onPressed: () => onViewEvidence?.call(),
                child: const Text('查看证据'),
              )
            else if (!showFill && !showComplete && statusTag == null)
              Padding(
                padding: const EdgeInsets.only(right: 6),
                child: Text(
                  taskStatusLabel(task.status),
                  style: TextStyle(
                    color: taskStatusColor(task.status, skin),
                    fontSize: 12,
                    fontWeight: FontWeight.w500,
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
