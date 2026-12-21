import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';

class RecordQuery {
  const RecordQuery({
    required this.sheetCode,
    required this.from,
    required this.to,
  });

  final String sheetCode;
  final String from;
  final String to;
}

class RecordUiState {
  const RecordUiState({
    this.sheets = const [],
    this.sheetCode,
    required this.from,
    required this.to,
    this.applied,
    this.loadingSheets = true,
    this.sheetError,
    this.querySeq = 0,
    this.rows = const AsyncLoading(),
  });

  factory RecordUiState.initial() {
    final now = DateTime.now();
    final to = DateTime(now.year, now.month, now.day, 23, 59, 59, 999);
    final from = DateTime(
      now.year,
      now.month,
      now.day,
    ).subtract(const Duration(days: 2));
    return RecordUiState(from: from, to: to);
  }

  final List<SheetLookup> sheets;
  final String? sheetCode;
  final DateTime from;
  final DateTime to;
  final RecordQuery? applied;
  final bool loadingSheets;
  final String? sheetError;
  final int querySeq;
  final AsyncValue<List<SheetAssessmentSummary>> rows;

  RecordUiState copyWith({
    List<SheetLookup>? sheets,
    String? sheetCode,
    bool clearSheetCode = false,
    DateTime? from,
    DateTime? to,
    RecordQuery? applied,
    bool? loadingSheets,
    String? sheetError,
    bool clearSheetError = false,
    int? querySeq,
    AsyncValue<List<SheetAssessmentSummary>>? rows,
  }) {
    return RecordUiState(
      sheets: sheets ?? this.sheets,
      sheetCode: clearSheetCode ? null : (sheetCode ?? this.sheetCode),
      from: from ?? this.from,
      to: to ?? this.to,
      applied: applied ?? this.applied,
      loadingSheets: loadingSheets ?? this.loadingSheets,
      sheetError: clearSheetError ? null : (sheetError ?? this.sheetError),
      querySeq: querySeq ?? this.querySeq,
      rows: rows ?? this.rows,
    );
  }
}

final recordRealtimeEpochProvider = StateProvider<int>((ref) => 0);

final recordViewModelProvider = StateNotifierProvider.autoDispose
    .family<RecordViewModel, RecordUiState, String>(RecordViewModel.new);

/// 护理记录：文书筛选、日期查询与列表刷新均在该层编排。
class RecordViewModel extends StateNotifier<RecordUiState> {
  RecordViewModel(this._ref, this.cureNo) : super(RecordUiState.initial()) {
    _ref.listen(recordRealtimeEpochProvider, (_, _) {
      if (mounted) unawaited(refresh());
    });
  }

  final Ref _ref;
  final String cureNo;

  NursingRepository get _repo => _ref.read(nursingRepositoryProvider);

  Future<void> loadSheets() async {
    state = state.copyWith(loadingSheets: true, clearSheetError: true);
    try {
      final all = await _repo.listSheets(scope: 'RECORD');
      final sheets = all.toList()..sort((a, b) => a.name.compareTo(b.name));
      if (!mounted) return;
      final prefer =
          sheets.where((s) => s.code == 'NURSE_RECORD').firstOrNull ??
          sheets.firstOrNull;
      state = state.copyWith(
        sheets: sheets,
        sheetCode: prefer?.code,
        loadingSheets: false,
      );
      if (prefer != null) applyQuery();
    } catch (e) {
      if (!mounted) return;
      state = state.copyWith(
        sheets: const [],
        clearSheetCode: true,
        loadingSheets: false,
        sheetError: '$e',
      );
    }
  }

  void selectSheet(String code) {
    state = state.copyWith(sheetCode: code);
    applyQuery();
  }

  void useRecentDays(int days) {
    final now = DateTime.now();
    final to = DateTime(now.year, now.month, now.day, 23, 59, 59, 999);
    final from = DateTime(
      now.year,
      now.month,
      now.day,
    ).subtract(Duration(days: days - 1));
    state = state.copyWith(from: from, to: to);
    applyQuery();
  }

  void setFrom(DateTime picked) {
    final from = DateTime(picked.year, picked.month, picked.day);
    state = state.copyWith(
      from: from,
      to: state.to.isBefore(from)
          ? DateTime(from.year, from.month, from.day, 23, 59, 59, 999)
          : state.to,
    );
  }

  void setTo(DateTime picked) {
    final to = DateTime(picked.year, picked.month, picked.day, 23, 59, 59, 999);
    state = state.copyWith(
      to: to,
      from: to.isBefore(state.from)
          ? DateTime(picked.year, picked.month, picked.day)
          : state.from,
    );
  }

  /// 返回错误文案供 View 提示；成功时发起一次当前查询。
  String? applyQuery() {
    final code = state.sheetCode?.trim() ?? '';
    if (code.isEmpty) return '请先选择文书';
    final from = DateTime(state.from.year, state.from.month, state.from.day);
    final to = DateTime(
      state.to.year,
      state.to.month,
      state.to.day,
      23,
      59,
      59,
      999,
    );
    final query = RecordQuery(
      sheetCode: code,
      from: from.toUtc().toIso8601String(),
      to: to.toUtc().toIso8601String(),
    );
    final seq = state.querySeq + 1;
    state = state.copyWith(
      applied: query,
      querySeq: seq,
      rows: const AsyncLoading<List<SheetAssessmentSummary>>().copyWithPrevious(
        state.rows,
      ),
    );
    unawaited(_loadRows(query, seq));
    return null;
  }

  Future<void> refresh() async {
    final query = state.applied;
    if (query == null) return;
    final seq = state.querySeq + 1;
    state = state.copyWith(
      querySeq: seq,
      rows: const AsyncLoading<List<SheetAssessmentSummary>>().copyWithPrevious(
        state.rows,
      ),
    );
    await _loadRows(query, seq);
  }

  Future<void> onSaved() async {
    applyQuery();
  }

  Future<void> _loadRows(RecordQuery query, int seq) async {
    try {
      final summaries = await _repo.listAssessments(
        cureNo: cureNo,
        sheetCode: query.sheetCode,
        from: query.from,
        to: query.to,
        // 护理记录历史：仅记录可见文书，不受评估隐藏影响
        scope: 'RECORD',
      );
      summaries.sort((a, b) {
        final ta =
            DateTime.tryParse(a.recordTime ?? '')?.millisecondsSinceEpoch ?? 0;
        final tb =
            DateTime.tryParse(b.recordTime ?? '')?.millisecondsSinceEpoch ?? 0;
        if (ta != tb) return ta.compareTo(tb);
        return a.id.compareTo(b.id);
      });
      if (!mounted || seq != state.querySeq) return;
      state = state.copyWith(rows: AsyncData(summaries));
    } catch (e, stack) {
      if (!mounted || seq != state.querySeq) return;
      state = state.copyWith(
        rows: AsyncError<List<SheetAssessmentSummary>>(
          e,
          stack,
        ).copyWithPrevious(state.rows),
      );
    }
  }
}
