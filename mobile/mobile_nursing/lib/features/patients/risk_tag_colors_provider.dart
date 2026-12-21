import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/utils/risk_tag_color.dart';

/// 启用中的 RISK_TAG 底色（reserved1）；失败时空表，解析走默认红。
final riskTagColorMapProvider = FutureProvider.autoDispose<RiskTagColorMap>((ref) async {
  try {
    final rows = await ref.watch(nursingRepositoryProvider).listMetadata('RISK_TAG');
    return RiskTagColorMap.fromMetadata(
      rows.map((r) => (code: r.code, name: r.name, reserved1: r.reserved1)),
    );
  } catch (_) {
    return RiskTagColorMap({});
  }
});
