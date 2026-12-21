import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/icons/health_icons.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/shell/shell_tab_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 底栏单项最小宽度；项多时可左右滑，避免挤成一团看不清。
const _navItemMinWidth = 64.0;

/// 主页双击返回退出的间隔。
const _exitBackWindow = Duration(seconds: 2);

class MainShell extends ConsumerStatefulWidget {
  const MainShell({super.key, required this.navigationShell});

  final StatefulNavigationShell navigationShell;

  @override
  ConsumerState<MainShell> createState() => _MainShellState();
}

class _MainShellState extends ConsumerState<MainShell> {
  final _scroll = ScrollController();
  DateTime? _lastBackAt;

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _onBackInvoked() async {
    // 详情等 root 页盖在 Shell 上时，先正常返回
    if (context.canPop()) {
      context.pop();
      return;
    }
    final now = DateTime.now();
    final last = _lastBackAt;
    if (last != null && now.difference(last) <= _exitBackWindow) {
      _lastBackAt = null;
      await ref.read(sessionProvider.notifier).signOut();
      await SystemNavigator.pop();
      return;
    }
    _lastBackAt = now;
    if (!mounted) return;
    TToast.showText('再按一次退出', context: context);
  }

  void _ensureVisible(int selected, int tabCount) {
    if (!_scroll.hasClients || tabCount <= 0 || selected < 0) return;
    final viewport = _scroll.position.viewportDimension;
    final maxExtent = _scroll.position.maxScrollExtent;
    if (maxExtent <= 0) return;
    final itemW = _navItemMinWidth;
    final target = (selected * itemW + itemW / 2) - viewport / 2;
    _scroll.animateTo(
      target.clamp(0.0, maxExtent),
      duration: const Duration(milliseconds: 200),
      curve: Curves.easeOut,
    );
  }

  @override
  Widget build(BuildContext context) {
    final user = ref.watch(currentUserProvider);
    final skin = ref.watch(skinProvider);
    final td = context.tTheme;
    final tabs = <_TabItem>[
      if (user?.hasPermission(Perm.bedsView) ?? false)
        const _TabItem(
          label: '病人',
          healthAsset: HealthIcons.hospitalized,
          branchIndex: 0,
        ),
      if (user?.hasPermission(Perm.clinicalTasks) ?? false)
        const _TabItem(
          label: '任务',
          healthAsset: HealthIcons.task,
          branchIndex: 1,
        ),
      if (user?.hasPermission(Perm.clinicalBedside) ?? false)
        const _TabItem(
          label: '床旁执行',
          healthAsset: HealthIcons.pda,
          branchIndex: 2,
        ),
      if (user?.hasPermission(Perm.clinicalBedside) ?? false)
        const _TabItem(
          label: '输血',
          healthAsset: HealthIcons.note,
          branchIndex: 3,
        ),
      if (user?.hasPermission(Perm.qcTasks) ?? false)
        const _TabItem(
          label: '质控任务',
          healthAsset: HealthIcons.healthShield,
          branchIndex: 4,
        ),
      const _TabItem(
        label: '我的',
        healthAsset: HealthIcons.nurse,
        branchIndex: 5,
      ),
    ];

    final branchIndex = widget.navigationShell.currentIndex;
    var selected = tabs.indexWhere((t) => t.branchIndex == branchIndex);
    if (selected < 0) selected = 0;

    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      final notifier = ref.read(activeShellBranchProvider.notifier);
      if (notifier.state != branchIndex) notifier.state = branchIndex;
    });

    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _ensureVisible(selected, tabs.length);
    });

    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        _onBackInvoked();
      },
      child: Scaffold(
        body: widget.navigationShell,
        bottomNavigationBar: Material(
          color: Color(skin.header),
          child: DecoratedBox(
            decoration: BoxDecoration(
              border: Border(top: BorderSide(color: td.componentStroke, width: 0.5)),
            ),
            child: SafeArea(
              top: false,
              maintainBottomViewPadding: true,
              child: SizedBox(
                height: 48,
                child: LayoutBuilder(
                  builder: (context, constraints) {
                    final needScroll = tabs.length * _navItemMinWidth > constraints.maxWidth + 0.5;
                    Widget cell(int i) => _NavCell(
                          item: tabs[i],
                          selected: i == selected,
                          onTap: () {
                            final branch = tabs[i].branchIndex;
                            widget.navigationShell.goBranch(
                              branch,
                              initialLocation: branch == widget.navigationShell.currentIndex,
                            );
                          },
                        );
                    if (!needScroll) {
                      return Row(
                        children: [
                          for (var i = 0; i < tabs.length; i++) Expanded(child: cell(i)),
                        ],
                      );
                    }
                    return ListView.builder(
                      controller: _scroll,
                      scrollDirection: Axis.horizontal,
                      itemCount: tabs.length,
                      itemExtent: _navItemMinWidth,
                      itemBuilder: (context, i) => SizedBox(
                        width: _navItemMinWidth,
                        child: cell(i),
                      ),
                    );
                  },
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _NavCell extends StatelessWidget {
  const _NavCell({required this.item, required this.selected, required this.onTap});

  final _TabItem item;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final fg = selected ? Colors.white : td.textColorSecondary;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: onTap,
      child: ColoredBox(
        color: selected ? td.brandColor : Colors.transparent,
        child: SizedBox.expand(
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 2),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                if (item.healthAsset != null)
                  HealthIcon(item.healthAsset!, size: 20, color: fg)
                else
                  Icon(selected ? item.selectedIcon! : item.icon!, size: 20, color: fg),
                const SizedBox(height: 1),
                Text(
                  item.label,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontSize: 12,
                    height: 1.1,
                    fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                    color: fg,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _TabItem {
  const _TabItem({
    required this.label,
    required this.branchIndex,
    this.icon,
    this.selectedIcon,
    this.healthAsset,
  }) : assert(
          healthAsset != null || (icon != null && selectedIcon != null),
          'TabItem needs Material icons or a Health Icons asset',
        );

  final String label;
  final IconData? icon;
  final IconData? selectedIcon;
  /// Health Icons 本地 SVG；有值时优先于 Material icon。
  final String? healthAsset;
  final int branchIndex;
}
