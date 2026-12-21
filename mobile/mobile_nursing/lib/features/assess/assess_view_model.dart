import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';

class CatalogGroup {
  CatalogGroup({required this.key, required this.name, required this.sheets});

  final String key;
  final String name;
  final List<SheetLookup> sheets;
}

/// 文书目录（按场景 ASSESS / RECORD）。
/// 可见性由服务端按 `record_visible` / `assess_hidden` 过滤，这里只做分组。
final sheetCatalogProvider = FutureProvider.autoDispose
    .family<List<CatalogGroup>, String>((ref, scope) async {
      final repo = ref.watch(nursingRepositoryProvider);
      final want = scope.trim().isEmpty ? 'ASSESS' : scope.trim().toUpperCase();
      final catsFuture = repo.listSheetCategories();
      final sheetsFuture = repo.listSheets(scope: want);
      final frequentFuture = want == 'ASSESS'
          ? repo.listFrequentSheets()
          : Future.value(const <SheetLookup>[]);
      final cats = await catsFuture;
      final sheets = await sheetsFuture;
      final frequent = await frequentFuture;
      final nameByCat = {for (final c in cats) c.code: c.name};
      final byCat = <String, List<SheetLookup>>{};
      final orphan = <SheetLookup>[];
      for (final s in sheets) {
        final cat = (s.category ?? '').trim();
        if (cat.isEmpty || !nameByCat.containsKey(cat)) {
          orphan.add(s);
        } else {
          byCat.putIfAbsent(cat, () => []).add(s);
        }
      }
      return [
        if (frequent.isNotEmpty)
          CatalogGroup(key: '__frequent__', name: '常用', sheets: frequent),
        for (final c in cats)
          if (byCat[c.code]?.isNotEmpty == true)
            CatalogGroup(key: c.code, name: c.name, sheets: byCat[c.code]!),
        if (orphan.isNotEmpty)
          CatalogGroup(
            key: '__other__',
            name: want == 'RECORD' ? '护理记录' : '其他',
            sheets: orphan,
          ),
      ];
    });

/// 历史：仅保留当前场景下的记录（服务端按可见性过滤）。
final sheetHistoryProvider = FutureProvider.autoDispose
    .family<List<SheetAssessmentSummary>, ({String cureNo, String scope})>((
      ref,
      args,
    ) async {
      final repo = ref.watch(nursingRepositoryProvider);
      final want = args.scope.trim().isEmpty
          ? 'ASSESS'
          : args.scope.trim().toUpperCase();
      return repo.listAssessments(cureNo: args.cureNo, scope: want);
    });
