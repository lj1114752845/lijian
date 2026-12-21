import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/core/utils/nurse_level_style.dart';

/// 启用中的 NURSE_LEVEL（名称 + 色）；失败时空表，解析走内置默认色。
final nurseLevelMapProvider = FutureProvider.autoDispose<NurseLevelMap>((ref) async {
  try {
    final rows = await ref.watch(nursingRepositoryProvider).listMetadata('NURSE_LEVEL');
    return NurseLevelMap.fromMetadata(
      rows.map((r) => (code: r.code, name: r.name, reserved1: r.reserved1)),
    );
  } catch (_) {
    return NurseLevelMap({});
  }
});
