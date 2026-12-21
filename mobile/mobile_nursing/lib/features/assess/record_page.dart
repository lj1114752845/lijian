import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/utils/format.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:mobile_nursing/core/widgets/nursing_pull_refresh.dart';
import 'package:mobile_nursing/features/assess/record_view_model.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/features/shell/nursing_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 护理记录：条件与 PC 对齐（文书 + 日期范围 + 查询；「最近三天」在日期菜单内，不另占按钮）；
/// 列表用摘要字段；点开再加载明细（不嵌宽表、避免 N+1 openAssessment）。
class RecordPage extends ConsumerStatefulWidget {
  const RecordPage({super.key, required this.cureNo, this.embedded = false});

  final String cureNo;
  final bool embedded;

  @override
  ConsumerState<RecordPage> createState() => _RecordPageState();
}

class _RecordPageState extends ConsumerState<RecordPage> {
  late final RecordViewModel _vm;

  @override
  void initState() {
    super.initState();
    _vm = ref.read(recordViewModelProvider(widget.cureNo).notifier);
    WidgetsBinding.instance.addPostFrameCallback((_) => _vm.loadSheets());
  }

  String _sheetLabel(RecordUiState state) {
    final code = state.sheetCode;
    if (code == null || code.isEmpty) return '选择文书';
    final hit = state.sheets.where((s) => s.code == code).firstOrNull;
    return hit?.name.isNotEmpty == true ? hit!.name : code;
  }

  String _rangeLabel(RecordUiState state) =>
      '${formatDate(state.from)} ~ ${formatDate(state.to)}';

  String _rangeShort(RecordUiState state) {
    String md(DateTime d) =>
        '${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';
    return '${md(state.from)}~${md(state.to)}';
  }

  String _sheetShort(RecordUiState state) {
    final name = _sheetLabel(state);
    if (name.length <= 8) return name;
    return '${name.substring(0, 7)}…';
  }

  Future<void> _pickSheet(RecordUiState state) async {
    if (state.sheets.isEmpty) {
      TToast.showText('暂无护理记录文书', context: context);
      return;
    }
    final code = await pickFromActionSheet<String>(
      context: context,
      subtitle: '选择记录文书',
      options: [
        for (final sheet in state.sheets)
          (sheet.code, sheet.name.isNotEmpty ? sheet.name : sheet.code),
      ],
    );
    if (code == null || !mounted) return;
    _vm.selectSheet(code);
  }

  Future<DateTime?> _pickDay({
    required String title,
    required DateTime initial,
  }) async {
    final endBound = DateTime.now().add(const Duration(days: 1));
    final picked = await pickDateTimePopup(
      context: context,
      title: title,
      initial: initial,
      mode: DateTimePickerMode(dateMode: DateMode.date),
      start: TDateTimePickerValue(year: 2020, month: 1, day: 1),
      end: TDateTimePickerValue(
        year: endBound.year,
        month: endBound.month,
        day: endBound.day,
      ),
    );
    if (picked == null) return null;
    return DateTime(picked.year, picked.month, picked.day);
  }

  Future<void> _pickFrom(RecordUiState state) async {
    final picked = await _pickDay(title: '开始日期', initial: state.from);
    if (picked == null || !mounted) return;
    _vm.setFrom(picked);
  }

  Future<void> _pickTo(RecordUiState state) async {
    final picked = await _pickDay(title: '结束日期', initial: state.to);
    if (picked == null || !mounted) return;
    _vm.setTo(picked);
  }

  Future<void> _pickRangeMenu(RecordUiState state) async {
    final action = await pickFromActionSheet<String>(
      context: context,
      subtitle: '日期范围',
      options: const [
        ('recent3', '最近三天'),
        ('from', '选择开始日期'),
        ('to', '选择结束日期'),
      ],
    );
    if (action == null || !mounted) return;
    switch (action) {
      case 'recent3':
        _vm.useRecentDays(3);
      case 'from':
        await _pickFrom(state);
      case 'to':
        await _pickTo(state);
    }
  }

  void _applyQuery() {
    final error = _vm.applyQuery();
    if (error != null) TToast.showText(error, context: context);
  }

  Future<void> _openNew(RecordUiState state) async {
    final code = state.sheetCode?.trim() ?? '';
    if (code.isEmpty) {
      TToast.showText('请先选择文书', context: context);
      return;
    }
    final saved = await openSheetPage(
      context,
      sheetCode: code,
      sheetName: _sheetLabel(state),
      cureNo: widget.cureNo,
      accessPermission: Perm.clinicalRecords,
      mode: 'new',
    );
    if (saved && mounted) await _vm.onSaved();
  }

  Future<void> _openRow(RecordUiState state, SheetAssessmentSummary row) async {
    final saved = await openSheetPage(
      context,
      sheetCode: row.sheetCode,
      sheetName: row.sheetName ?? _sheetLabel(state),
      cureNo: widget.cureNo,
      accessPermission: Perm.clinicalRecords,
      recordId: row.id,
      mode: row.isDraft ? 'draft' : 'view',
    );
    if (saved && mounted) await _vm.onSaved();
  }

  Widget _filterBar(RecordUiState state) {
    final td = context.tTheme;
    return DecoratedBox(
      decoration: BoxDecoration(
        color: td.bgColorContainer,
        border: Border(
          bottom: BorderSide(color: td.componentStroke, width: 0.5),
        ),
      ),
      child: SizedBox(
        height: 40,
        child: ListView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 6),
          children: [
            Center(
              child: AppBarDropdownButton(
                label: state.loadingSheets ? '文书…' : _sheetShort(state),
                onTap: state.loadingSheets ? () {} : () => _pickSheet(state),
              ),
            ),
            Center(
              child: AppBarDropdownButton(
                label: _rangeShort(state),
                onTap: () => _pickRangeMenu(state),
              ),
            ),
            Center(
              child: TButton(
                size: TButtonSize.extraSmall,
                variant: TButtonVariant.fill,
                colorPreset: TButtonColorPreset.primary,
                onPressed: _applyQuery,
                child: const Text('查询'),
              ),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(recordViewModelProvider(widget.cureNo));
    final body = Column(
      children: [
        _filterBar(state),
        Expanded(child: _buildList(state)),
        SafeArea(
          top: false,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
            child: SizedBox(
              width: double.infinity,
              child: TButton(
                size: TButtonSize.large,
                variant: TButtonVariant.fill,
                colorPreset: TButtonColorPreset.primary,
                onPressed: (state.sheetCode == null || state.sheetCode!.isEmpty)
                    ? null
                    : () => _openNew(state),
                child: const Text('新增'),
              ),
            ),
          ),
        ),
      ],
    );

    if (widget.embedded) return body;
    return Scaffold(
      appBar: const TNavBar(
        useSafeArea: true,
        title: Text('记录'),
        useDefaultBack: true,
        centerTitle: false,
      ),
      body: body,
    );
  }

  Widget _buildList(RecordUiState state) {
    final td = context.tTheme;
    if (state.loadingSheets) {
      return const Center(child: TLoading(size: 24));
    }
    if (state.sheetError != null) {
      return Center(child: TEmpty(emptyText: state.sheetError!));
    }
    if (state.sheets.isEmpty) {
      return const Center(child: TEmpty(emptyText: '暂无 RECORD 分类文书，请先在文书管理启用'));
    }
    if (state.applied == null) {
      return const Center(child: TEmpty(emptyText: '请点击查询加载数据，或新增录入'));
    }
    return state.rows.when(
      loading: () => const Center(child: TLoading(size: 24)),
      error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
      data: (rows) {
        if (rows.isEmpty) {
          return Center(
            child: TEmpty(emptyText: '${_rangeLabel(state)} 暂无记录，可新增录入'),
          );
        }
        return NursingPullRefresh(
          onRefresh: _vm.refresh,
          child: ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 12),
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(4, 0, 4, 8),
                child: Text(
                  '共 ${rows.length} 条 · ${_rangeLabel(state)}',
                  style: TextStyle(fontSize: 12, color: td.textColorSecondary),
                ),
              ),
              TCellGroup(
                variant: TCellGroupVariant.card,
                cells: [
                  for (final row in rows)
                    TCell(
                      // 业务时间只认 recordTime（与 PC 记录列表一致）
                      title: Text(formatDateTime(row.recordTime)),
                      subtitle: Text('${_rowSubtitle(row)}\n点开查看明细'),
                      arrow: true,
                      onTap: () => _openRow(state, row),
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

String _rowSubtitle(SheetAssessmentSummary r) {
  return [
    r.isDraft ? '草稿' : '已归档',
    if ((r.createName ?? '').trim().isNotEmpty) r.createName!.trim(),
  ].join(' · ');
}
