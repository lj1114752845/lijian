import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/assess/assess_view_model.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 评估 / 护理记录目录页（[scope]：ASSESS / RECORD）。
class AssessPage extends ConsumerStatefulWidget {
  const AssessPage({
    super.key,
    required this.cureNo,
    this.embedded = false,
    this.scope = 'ASSESS',
    this.title = '评估',
  });

  final String cureNo;

  /// 病区主页嵌入：无外层 AppBar，由宿主顶栏选病人。
  final bool embedded;

  /// 文书场景：ASSESS / RECORD。
  final String scope;
  final String title;

  @override
  ConsumerState<AssessPage> createState() => _AssessPageState();
}

class _AssessPageState extends ConsumerState<AssessPage>
    with SingleTickerProviderStateMixin {
  late final TabController _tab;
  final _keywordCtrl = TextEditingController();
  String _keyword = '';

  String get _scope {
    final s = widget.scope.trim().toUpperCase();
    return s.isEmpty ? 'ASSESS' : s;
  }

  bool get _isRecord => _scope == 'RECORD';

  @override
  void initState() {
    super.initState();
    _tab = TabController(length: 2, vsync: this);
  }

  @override
  void dispose() {
    _tab.dispose();
    _keywordCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    final tabs = TTabsBar(
      controller: _tab,
      tabs: [
        TTab(text: _isRecord ? '新建记录' : '新建文书'),
        const TTab(text: '历史记录'),
      ],
    );
    final body = TTabsBarView(
      controller: _tab,
      physics: const PageScrollPhysics(),
      children: [
        _CatalogTab(
          cureNo: widget.cureNo,
          scope: _scope,
          keyword: _keyword,
          keywordCtrl: _keywordCtrl,
          onKeyword: (v) => setState(() => _keyword = v),
        ),
        _HistoryTab(
          cureNo: widget.cureNo,
          scope: _scope,
          emptyText: _isRecord ? '暂无护理记录' : '暂无评估历史',
        ),
      ],
    );
    if (widget.embedded) {
      return Column(
        children: [
          ColoredBox(color: td.bgColorContainer, child: tabs),
          Expanded(child: body),
        ],
      );
    }
    return Scaffold(
      appBar: TNavBar(
        useSafeArea: true,
        title: Text(widget.title),
        useDefaultBack: true,
        centerTitle: false,
        height: 48 + 48,
        belowTitleWidget: tabs,
      ),
      body: body,
    );
  }
}

class _CatalogTab extends ConsumerStatefulWidget {
  const _CatalogTab({
    required this.cureNo,
    required this.scope,
    required this.keyword,
    required this.keywordCtrl,
    required this.onKeyword,
  });

  final String cureNo;
  final String scope;
  final String keyword;
  final TextEditingController keywordCtrl;
  final ValueChanged<String> onKeyword;

  @override
  ConsumerState<_CatalogTab> createState() => _CatalogTabState();
}

class _CatalogTabState extends ConsumerState<_CatalogTab> {
  List<String> _expanded = const [];

  @override
  Widget build(BuildContext context) {
    final async = ref.watch(sheetCatalogProvider(widget.scope));
    final skin = ref.watch(skinProvider);
    final td = context.tTheme;
    final historyKey = (cureNo: widget.cureNo, scope: widget.scope);

    return Column(
      children: [
        DecoratedBox(
          decoration: BoxDecoration(
            color: td.bgColorContainer,
            border: Border(
              bottom: BorderSide(color: td.componentStroke, width: 0.5),
            ),
          ),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 8),
            child: TSearchBar(
              controller: widget.keywordCtrl,
              hintText: '搜索文书名称或编码',
              variant: TSearchBarVariant.round,
              clearable: true,
              onChanged: widget.onKeyword,
              onSubmitted: widget.onKeyword,
            ),
          ),
        ),
        Expanded(
          child: async.when(
            loading: () => const Center(child: TLoading(size: 24)),
            error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
            data: (groups) {
              final kw = widget.keyword.trim().toLowerCase();
              final filtered = kw.isEmpty
                  ? groups
                  : groups
                        .map(
                          (g) => CatalogGroup(
                            key: g.key,
                            name: g.name,
                            sheets: g.sheets
                                .where(
                                  (s) =>
                                      s.name.toLowerCase().contains(kw) ||
                                      s.code.toLowerCase().contains(kw) ||
                                      g.name.toLowerCase().contains(kw),
                                )
                                .toList(),
                          ),
                        )
                        .where((g) => g.sheets.isNotEmpty)
                        .toList();
              if (filtered.isEmpty) {
                return const Center(child: TEmpty(emptyText: '暂无匹配文书'));
              }
              final wantExpanded = kw.isNotEmpty
                  ? filtered.map((g) => g.key).toList()
                  : _expanded;
              return ListView(
                padding: const EdgeInsets.fromLTRB(8, 8, 8, 16),
                children: [
                  TCollapse<String>(
                    variant: TCollapseVariant.card,
                    value: wantExpanded,
                    onChanged: (v) =>
                        setState(() => _expanded = List<String>.from(v)),
                    children: [
                      for (final g in filtered)
                        TCollapsePanel<String>(
                          value: g.key,
                          headerBuilder: (ctx, _) => TText(
                            g.name,
                            font: td.fontTitleSmall,
                            style: TextStyle(
                              fontWeight: FontWeight.w600,
                              color: Color(skin.text),
                            ),
                          ),
                          body: TCellGroup(
                            cells: [
                              for (final s in g.sheets)
                                TCell(
                                  title: Text(s.name),
                                  subtitle: Text(s.code),
                                  arrow: true,
                                  onTap: () async {
                                    final saved = await openSheetPage(
                                      context,
                                      sheetCode: s.code,
                                      sheetName: s.name,
                                      cureNo: widget.cureNo,
                                      accessPermission: Perm.clinicalAssess,
                                    );
                                    if (saved) {
                                      ref.invalidate(
                                        sheetHistoryProvider(historyKey),
                                      );
                                      ref.invalidate(
                                        sheetCatalogProvider(widget.scope),
                                      );
                                    }
                                  },
                                ),
                            ],
                          ),
                        ),
                    ],
                  ),
                ],
              );
            },
          ),
        ),
      ],
    );
  }
}

class _HistoryTab extends ConsumerWidget {
  const _HistoryTab({
    required this.cureNo,
    required this.scope,
    required this.emptyText,
  });

  final String cureNo;
  final String scope;
  final String emptyText;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final historyKey = (cureNo: cureNo, scope: scope);
    final async = ref.watch(sheetHistoryProvider(historyKey));

    return async.when(
      loading: () => const Center(child: TLoading(size: 24)),
      error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
      data: (rows) {
        if (rows.isEmpty) {
          return Center(child: TEmpty(emptyText: emptyText));
        }
        return NursingPullRefresh(
          onRefresh: () async {
            ref.invalidate(sheetHistoryProvider(historyKey));
            await ref.read(sheetHistoryProvider(historyKey).future);
          },
          child: ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 12),
            children: [
              TCellGroup(
                variant: TCellGroupVariant.card,
                cells: [
                  for (final r in rows)
                    TCell(
                      title: Text(
                        r.sheetName?.isNotEmpty == true
                            ? r.sheetName!
                            : r.sheetCode,
                      ),
                      subtitle: Text(
                        '${r.isDraft ? '草稿' : '已归档'} · ${formatDateTime(r.recordTime)}',
                      ),
                      arrow: true,
                      onTap: () async {
                        final saved = await openSheetPage(
                          context,
                          sheetCode: r.sheetCode,
                          sheetName: r.sheetName ?? r.sheetCode,
                          cureNo: cureNo,
                          accessPermission: Perm.clinicalAssess,
                          recordId: r.id,
                          mode: r.isDraft ? 'draft' : 'view',
                        );
                        if (saved) {
                          ref.invalidate(sheetHistoryProvider(historyKey));
                          ref.invalidate(sheetCatalogProvider(scope));
                        }
                      },
                    ),
                ],
              ),
            ],
          ),
        );
      },
    );
  }
}
