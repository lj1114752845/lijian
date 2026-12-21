import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/realtime/realtime_event.dart';

/// 按业务域分 bump，避免 adverse 事件刷 check/kpi 等无关列表。
final qcAdverseRealtimeBumpProvider = StateProvider<int>((ref) => 0);
final qcCheckRealtimeBumpProvider = StateProvider<int>((ref) => 0);
final qcRiskRealtimeBumpProvider = StateProvider<int>((ref) => 0);
final qcKpiRealtimeBumpProvider = StateProvider<int>((ref) => 0);

void bumpQcRealtime(Ref ref, String eventType) {
  switch (eventType) {
    case RealtimeEvent.adverseChanged:
      ref.read(qcAdverseRealtimeBumpProvider.notifier).state++;
    case RealtimeEvent.checkChanged:
      ref.read(qcCheckRealtimeBumpProvider.notifier).state++;
    case RealtimeEvent.riskChanged:
      ref.read(qcRiskRealtimeBumpProvider.notifier).state++;
    case RealtimeEvent.kpiChanged:
      ref.read(qcKpiRealtimeBumpProvider.notifier).state++;
  }
}
