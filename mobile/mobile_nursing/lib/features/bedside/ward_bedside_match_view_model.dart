import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/bedside/bedside_row.dart';

/// 扫码匹配作业：条码提取 → match →（多命中选 id）→ getDetail → 拼 [BedsideRow]。
/// 选人弹窗 / 确认弹窗 / 打开扫码页 / 调执行 VM 仍由 Page 负责。
class WardBedsideMatchViewModel {
  WardBedsideMatchViewModel(this._ref);

  final Ref _ref;

  NursingRepository get _repo => _ref.read(nursingRepositoryProvider);

  /// 从扫码页 proofs 取第一条非空条码。
  String barcodeFromProofs(List<Map<String, String>>? proofs) {
    if (proofs == null || proofs.isEmpty) return '';
    return proofs
        .map((p) => (p['value'] ?? '').trim())
        .firstWhere((v) => v.isNotEmpty, orElse: () => '');
  }

  /// 返回可执行列表行；多命中时经 [pickCandidateId] 选 id；取消返回 null。
  /// 作业类型不支持或不可执行时抛 [StateError]（文案可直接 toast）。
  Future<BedsideRow?> resolveMatchedRow({
    required String cureNo,
    required String barcode,
    required List<BedPatient> patients,
    required Future<String> Function(Map<String, dynamic> hit) pickCandidateId,
  }) async {
    final hit = await _repo.matchBedsideWork(cureNo: cureNo, barcode: barcode);
    var id = '${hit['id'] ?? ''}'.trim();
    if (id.isEmpty) {
      id = (await pickCandidateId(hit)).trim();
      if (id.isEmpty) return null;
    }
    final detail = await _repo.getBedsideWork(id);
    final categoryCode = '${detail['category'] ?? ''}'.trim();
    if (categoryCode.isEmpty) {
      throw StateError('不支持的作业类型');
    }
    if (!bedsideIsPending(detail['status'])) {
      throw StateError('当前作业不可执行');
    }
    final category = bedsideCategoryOfCode(categoryCode);
    if (category == null) {
      throw StateError('不支持的作业类型');
    }
    final merged = <String, dynamic>{
      ...detail,
      if (barcode.isNotEmpty) '_matchedBarcode': barcode,
    };
    return buildMatchedBedsideRow(
      detail: merged,
      category: category,
      fallbackCureNo: cureNo,
      patients: patients,
      scannedBarcode: barcode,
    );
  }
}

final wardBedsideMatchViewModelProvider = Provider<WardBedsideMatchViewModel>((
  ref,
) {
  return WardBedsideMatchViewModel(ref);
});
