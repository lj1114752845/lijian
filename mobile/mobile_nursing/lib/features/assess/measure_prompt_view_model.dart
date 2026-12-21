import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';

class MeasurePromptArgs {
  const MeasurePromptArgs({
    required this.prompt,
    required this.patientId,
    required this.cureNo,
    this.visitId,
    required this.sourceRecordId,
    this.sourceSheetCode,
  });

  final CareMeasurePrompt prompt;
  final String patientId;
  final String cureNo;
  final String? visitId;
  final String sourceRecordId;
  final String? sourceSheetCode;
}

class MeasurePromptUiState {
  const MeasurePromptUiState({
    this.selected = const {},
    this.freqByCode = const {},
    this.generateCountByCode = const {},
    this.applying = false,
    this.error,
  });

  final Set<String> selected;
  final Map<String, String> freqByCode;
  final Map<String, int?> generateCountByCode;
  final bool applying;
  final String? error;

  MeasurePromptUiState copyWith({
    Set<String>? selected,
    Map<String, String>? freqByCode,
    Map<String, int?>? generateCountByCode,
    bool? applying,
    String? error,
    bool clearError = false,
  }) => MeasurePromptUiState(
    selected: selected == null ? this.selected : Set.unmodifiable(selected),
    freqByCode: freqByCode == null
        ? this.freqByCode
        : Map.unmodifiable(freqByCode),
    generateCountByCode: generateCountByCode == null
        ? this.generateCountByCode
        : Map.unmodifiable(generateCountByCode),
    applying: applying ?? this.applying,
    error: clearError ? null : (error ?? this.error),
  );
}

final measurePromptViewModelProvider = StateNotifierProvider.autoDispose
    .family<MeasurePromptViewModel, MeasurePromptUiState, MeasurePromptArgs>(
      MeasurePromptViewModel.new,
    );

class MeasurePromptViewModel extends StateNotifier<MeasurePromptUiState> {
  MeasurePromptViewModel(this.ref, this.args)
    : super(const MeasurePromptUiState()) {
    ref.onDispose(() => _disposed = true);
    final freq = <String, String>{};
    final counts = <String, int?>{};
    for (final item in args.prompt.items) {
      if (!item.isPatrol) continue;
      final value = item.freq ?? '';
      final normalized = value.trim().isEmpty ? 'ST' : value.trim();
      freq[item.itemCode] = normalized;
      if (normalized.toUpperCase() != 'ST') {
        counts[item.itemCode] = item.execLimit ?? -1;
      }
    }
    state = MeasurePromptUiState(freqByCode: freq, generateCountByCode: counts);
  }

  final Ref ref;
  final MeasurePromptArgs args;
  bool _disposed = false;

  void _set(MeasurePromptUiState next) {
    if (!_disposed) state = next;
  }

  void toggle(String itemCode) {
    if (state.applying) return;
    final selected = {...state.selected};
    if (!selected.remove(itemCode)) selected.add(itemCode);
    _set(state.copyWith(selected: selected, clearError: true));
  }

  void setFrequency(String itemCode, String freq) {
    if (state.applying) return;
    final item = args.prompt.items.firstWhere((it) => it.itemCode == itemCode);
    final frequencies = {...state.freqByCode, itemCode: freq};
    final counts = {...state.generateCountByCode};
    if (freq.trim().toUpperCase() != 'ST') {
      counts.putIfAbsent(itemCode, () => item.execLimit ?? -1);
    }
    _set(
      state.copyWith(
        freqByCode: frequencies,
        generateCountByCode: counts,
        clearError: true,
      ),
    );
  }

  void setGenerateCount(String itemCode, int? count) {
    if (state.applying) return;
    _set(
      state.copyWith(
        generateCountByCode: {...state.generateCountByCode, itemCode: count},
        clearError: true,
      ),
    );
  }

  CareMeasureItem itemByCode(String itemCode) =>
      args.prompt.items.firstWhere((it) => it.itemCode == itemCode);

  bool isInterval(String itemCode, String freq) =>
      itemByCode(itemCode).isPatrol && freq.trim().toUpperCase() != 'ST';

  List<Map<String, dynamic>> get submissionItems {
    final result = <Map<String, dynamic>>[];
    for (final item in args.prompt.items) {
      if (!state.selected.contains(item.itemCode)) continue;
      final freq = item.isPatrol ? state.freqByCode[item.itemCode] : null;
      result.add({
        'itemCode': item.itemCode,
        'freq': freq,
        if (item.isPatrol && freq?.trim().toUpperCase() != 'ST')
          'generateCount': state.generateCountByCode[item.itemCode],
      });
    }
    return result;
  }

  String? get invalidCountCode {
    for (final item in args.prompt.items) {
      if (!state.selected.contains(item.itemCode)) continue;
      final freq = state.freqByCode[item.itemCode] ?? 'ST';
      if (!isInterval(item.itemCode, freq)) continue;
      final count = state.generateCountByCode[item.itemCode];
      if (count != -1 && (count == null || count < 1)) return item.itemCode;
    }
    return null;
  }

  String replacementNotice(String itemCode) {
    final item = itemByCode(itemCode);
    if (item.active && item.executed) {
      return '该措施已有执行记录，也有当前未执行实例。确认后将保留完成记录，取消当前实例及待办，并按本次配置重新生成。';
    }
    if (item.active) {
      return '该措施当前有未执行实例。确认后将取消原实例及待办，并按本次配置重新生成。';
    }
    if (item.executed) {
      return '该措施已有执行记录。确认后将保留历史记录，并新开一个措施实例。';
    }
    return '该措施已有已停止的历史实例。确认后将按本次配置新开一个措施实例。';
  }

  String get confirmationText {
    final items = submissionItems;
    if (items.isEmpty) {
      return '未新开措施，确定后将保留已生效措施与默认项（如风险标）。是否继续？';
    }
    final names = {
      for (final item in args.prompt.items) item.itemCode: item.itemName,
    };
    final summary = items
        .map((item) {
          final code = '${item['itemCode']}';
          final name = names[code] ?? code;
          final freq = '${item['freq'] ?? ''}'.trim();
          if (freq.isEmpty) return name;
          if (freq.toUpperCase() == 'ST') return '$name（ST）';
          final count = item['generateCount'] as int?;
          final limit = count == null || count == -1 ? '不限次数' : '生成 $count 次';
          return '$name（$freq，$limit）';
        })
        .join('、');
    return '本次新开 ${items.length} 项措施：$summary。是否确认？';
  }

  bool validateForSubmit() {
    if (invalidCountCode == null) return true;
    const message = '请选择不限次数，或输入大于等于 1 的整数';
    _set(state.copyWith(error: message));
    return false;
  }

  Future<List<String>?> submit() async {
    if (state.applying) {
      _set(state.copyWith(error: '正在提交，请稍候'));
      return null;
    }
    if (!validateForSubmit()) return null;
    _set(state.copyWith(applying: true, clearError: true));
    try {
      return await ref
          .read(nursingRepositoryProvider)
          .applyCareMeasures(
            patientId: args.patientId,
            cureNo: args.cureNo,
            visitId: args.visitId,
            tplCode: args.prompt.tplCode,
            items: submissionItems,
            sourceRuleCode: args.prompt.ruleCode,
            sourceRecordId: args.sourceRecordId,
            sourceSheetCode: args.sourceSheetCode,
            reason: args.prompt.reason,
          );
    } catch (e) {
      _set(
        state.copyWith(error: e is ApiException ? e.message : '应用措施失败，请稍后重试'),
      );
      return null;
    } finally {
      _set(state.copyWith(applying: false));
    }
  }
}
