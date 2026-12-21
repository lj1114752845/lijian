import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/clinical/ward_selected_patient.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

const nursingToolbarHeight = 48.0;
const nursingFilterBarHeight = 40.0;

class NursingAppBar extends ConsumerWidget implements PreferredSizeWidget {
  const NursingAppBar({
    super.key,
    required this.title,
    this.showWard = false,
    this.showPatient = false,
    this.actions = const [],
    this.filters = const [],
  });

  final String title;
  final bool showWard;
  /// 与病区同一行右侧：病人切换（评估/体温单/医嘱等）
  final bool showPatient;
  /// 顶栏右侧少量操作，勿放一长串筛选。
  final List<Widget> actions;
  /// 第二行横向可滚动筛选，避免 AppBar actions 溢出。
  final List<Widget> filters;

  @override
  Size get preferredSize => Size.fromHeight(
        nursingToolbarHeight + (filters.isEmpty ? 0 : nursingFilterBarHeight),
      );

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final td = context.tTheme;
    final bar = AppBar(
      primary: true,
      toolbarHeight: nursingToolbarHeight,
      centerTitle: false,
      titleSpacing: 16,
      title: TText(
        title,
        font: td.fontTitleMedium,
        style: TextStyle(fontWeight: FontWeight.w600, color: td.textColorPrimary),
      ),
      actions: [
        ...actions,
        if (showPatient) const WardPatientAppBarPicker(),
        if (showWard) const Padding(padding: EdgeInsets.only(right: 8), child: WardAppBarPicker()),
      ],
    );
    if (filters.isEmpty) return bar;
    // Scaffold 已把 statusBar 加进 appBar 高度；此处 AppBar.primary 自行吃顶部 inset。
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        bar,
        Material(
          color: Theme.of(context).appBarTheme.backgroundColor ?? td.bgColorContainer,
          child: SizedBox(
            height: nursingFilterBarHeight,
            // reverse + 反转 children：整组筛选项靠右，项序仍为传入顺序（左→右）
            child: ListView(
              scrollDirection: Axis.horizontal,
              reverse: true,
              padding: const EdgeInsets.fromLTRB(8, 0, 8, 6),
              children: [
                for (final f in filters.reversed)
                  Padding(
                    padding: const EdgeInsets.only(left: 2),
                    child: Center(child: f),
                  ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

/// 顶栏病人切换：跟 [WardAppBarPicker] 同一行。
class WardPatientAppBarPicker extends ConsumerWidget {
  const WardPatientAppBarPicker({super.key});

  List<({String cureNo, String label})> _options(List<BedPatient> patients) {
    final list = patients
        .where((p) => p.cureNo.trim().isNotEmpty)
        .map((p) {
          final bed = p.bedNo.trim();
          final name = p.name.trim();
          final label = [
            if (bed.isNotEmpty) '$bed床',
            if (name.isNotEmpty) name else p.cureNo,
          ].join(' ');
          return (cureNo: p.cureNo, label: label);
        })
        .toList()
      ..sort((a, b) => a.label.compareTo(b.label));
    return list;
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final patientsAsync = ref.watch(patientsProvider);
    final ward = ref.watch(workingWardProvider);
    final cureNo = ref.watch(wardSelectedCureNoProvider);
    final td = context.tTheme;

    ref.listen(workingWardProvider, (prev, next) {
      if (prev != next) {
        ref.read(wardSelectedCureNoProvider.notifier).state = null;
      }
    });

    final options = patientsAsync.maybeWhen(
      data: _options,
      orElse: () => const <({String cureNo, String label})>[],
    );
    // 11a-H2：仅当病人列表「真正加载完成」且不含当前病人时才清空选择；
    // SSE 刷新进入 loading/error 间隙 options 为空，不得据此误清当前病人。
    final patientsLoaded = patientsAsync is AsyncData<List<BedPatient>>;
    final inList = options.any((e) => e.cureNo == cureNo);
    final effective = cureNo != null && (!patientsLoaded || inList) ? cureNo : null;
    if (cureNo != null && patientsLoaded && !inList) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        ref.read(wardSelectedCureNoProvider.notifier).state = null;
      });
    }
    final label = effective == null
        ? '选择病人'
        : options.where((e) => e.cureNo == effective).map((e) => e.label).firstOrNull ??
            '选择病人';

    return AppBarDropdownButton(
      label: label,
      onTap: () async {
        if (ward.isEmpty) {
          TToast.showText('请先选择病区', context: context);
          return;
        }
        final picked = await showAppBarDropdown<String>(
          context: context,
          builder: (close) => ListView(
            shrinkWrap: true,
            padding: const EdgeInsets.symmetric(vertical: 6),
            children: [
              if (options.isEmpty)
                const Padding(
                  padding: EdgeInsets.all(16),
                  child: Text('当前病区暂无在床病人'),
                )
              else
                for (final p in options)
                  ListTile(
                    dense: true,
                    title: Text(p.label),
                    trailing: p.cureNo == effective
                        ? Icon(TIcons.check, size: 18, color: td.brandColor)
                        : null,
                    onTap: () => close(p.cureNo),
                  ),
            ],
          ),
        );
        if (picked == null) return;
        ref.read(wardSelectedCureNoProvider.notifier).state = picked;
      },
    );
  }
}

class WardAppBarPicker extends ConsumerWidget {
  const WardAppBarPicker({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final wardsAsync = ref.watch(wardsProvider);
    final wardCode = ref.watch(workingWardProvider);
    final td = context.tTheme;

    return wardsAsync.when(
      loading: () => const SizedBox(width: 24, height: 24, child: TLoading(size: 16)),
      error: (e, _) => IconButton(
        tooltip: '$e',
        onPressed: () => ref.invalidate(wardsProvider),
        icon: Icon(TIcons.refresh, color: td.errorColor, size: 20),
      ),
      data: (wards) {
        if (wards.isEmpty) {
          return Padding(
            padding: const EdgeInsets.only(right: 8),
            child: TText(
              '暂无病区',
              font: td.fontBodySmall,
              style: TextStyle(color: td.textColorPlaceholder),
            ),
          );
        }
        if (wardCode.isEmpty || !wards.any((w) => w.code == wardCode)) {
          WidgetsBinding.instance.addPostFrameCallback((_) {
            ref.read(workingWardProvider.notifier).setWard(wards.first.code);
          });
        }
        final current = wards.where((w) => w.code == wardCode).firstOrNull ?? wards.first;
        return AppBarDropdownButton(
          label: current.name,
          onTap: () => _openWardTree(context, ref, wards, current.code),
        );
      },
    );
  }

  Future<void> _openWardTree(
    BuildContext context,
    WidgetRef ref,
    List<WardTab> wards,
    String selectedCode,
  ) async {
    final groups = groupWardsByDept(wards);
    final picked = await showAppBarDropdown<String>(
      context: context,
      builder: (close) {
        final td = context.tTheme;
        return ListView(
          shrinkWrap: true,
          padding: const EdgeInsets.symmetric(vertical: 6),
          children: [
            for (final g in groups) ...[
              if (groups.length > 1)
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 10, 16, 4),
                  child: TText(
                    g.title,
                    font: td.fontBodySmall,
                    style: TextStyle(fontWeight: FontWeight.w600, color: td.textColorPlaceholder),
                  ),
                ),
              for (final w in g.wards)
                _DropdownTile(
                  title: w.name,
                  selected: w.code == selectedCode,
                  indent: groups.length > 1,
                  onTap: () => close(w.code),
                ),
            ],
          ],
        );
      },
    );
    if (picked != null && picked.isNotEmpty) {
      await ref.read(workingWardProvider.notifier).setWard(picked);
    }
  }
}

class AppBarDropdownButton extends StatelessWidget {
  const AppBarDropdownButton({super.key, required this.label, required this.onTap});

  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return InkWell(
      onTap: onTap,
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 132),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 6),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Flexible(
                child: TText(
                  label,
                  font: td.fontBodySmall,
                  style: TextStyle(fontWeight: FontWeight.w600, color: td.brandColor),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              Icon(TIcons.chevron_down, size: 14, color: td.brandColor),
            ],
          ),
        ),
      ),
    );
  }
}

class _DropdownTile extends StatelessWidget {
  const _DropdownTile({
    required this.title,
    required this.selected,
    required this.onTap,
    this.indent = false,
  });

  final String title;
  final bool selected;
  final VoidCallback onTap;
  final bool indent;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return InkWell(
      onTap: onTap,
      child: Container(
        color: selected ? td.brandColorLight : null,
        padding: EdgeInsets.fromLTRB(indent ? 28 : 16, 12, 16, 12),
        child: Row(
          children: [
            Expanded(
              child: TText(
                title,
                font: td.fontBodyLarge,
                style: TextStyle(
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                  color: selected ? td.brandColor : td.textColorPrimary,
                ),
              ),
            ),
            if (selected) Icon(TIcons.check, size: 18, color: td.brandColor),
          ],
        ),
      ),
    );
  }
}

class WardGroup {
  WardGroup(this.title, this.wards);
  final String title;
  final List<WardTab> wards;
}

List<WardGroup> groupWardsByDept(List<WardTab> wards) {
  final map = <String, List<WardTab>>{};
  for (final w in wards) {
    final key = (w.parentName ?? '').trim();
    map.putIfAbsent(key.isEmpty ? '病区' : key, () => []).add(w);
  }
  return [for (final e in map.entries) WardGroup(e.key, e.value)];
}

Future<T?> showAppBarDropdown<T>({
  required BuildContext context,
  required Widget Function(void Function(T? value) close) builder,
  /// 顶栏下方还有筛选行时传入 [nursingFilterBarHeight]，避免菜单盖住筛选项。
  double belowToolbarExtra = 0,
}) {
  final top = MediaQuery.paddingOf(context).top + nursingToolbarHeight + belowToolbarExtra;
  return showGeneralDialog<T>(
    context: context,
    barrierDismissible: true,
    barrierLabel: 'dismiss',
    barrierColor: Colors.black26,
    transitionDuration: const Duration(milliseconds: 160),
    pageBuilder: (ctx, _, _) {
      void close(T? value) => Navigator.of(ctx).pop(value);
      return Stack(
        children: [
          Positioned(
            top: top + 4,
            left: 12,
            right: 12,
            child: Material(
              color: ctx.tTheme.bgColorContainer,
              elevation: 8,
              borderRadius: BorderRadius.circular(12),
              clipBehavior: Clip.antiAlias,
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxHeight: 380),
                child: builder(close),
              ),
            ),
          ),
        ],
      );
    },
  );
}
