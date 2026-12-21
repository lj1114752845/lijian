import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_config.dart';
import 'package:mob_nur_qc/core/api/qc_repository.dart';
import 'package:mob_nur_qc/core/realtime/qc_realtime_refresh.dart';
import 'package:mob_nur_qc/core/realtime/realtime_event.dart';
import 'package:mob_nur_qc/core/realtime/realtime_stream.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';

/// 登录后按数据范围病区维持 SSE；质控相关事件 bump 列表刷新。
/// 多病区合并为**一条** SSE（与 PC nurqctl 一致），避免多连接占满。
/// 在 [QcApp] 中 `ref.watch(qcRealtimeBridgeProvider)`。
final qcRealtimeBridgeProvider = Provider<void>((ref) {
  final session = ref.watch(sessionProvider);
  final apiBase = ref.watch(apiBaseProvider);
  final token = session?.accessToken.trim() ?? '';
  if (token.isEmpty) return;

  final scopeWards = session!.user.dataScope.wards
      .map((e) => e.trim())
      .where((e) => e.isNotEmpty)
      .toList();

  var disposed = false;
  RealtimeStreamClient? client;

  Future<void> start() async {
    var wards = List<String>.from(scopeWards);
    if (wards.isEmpty &&
        (session.user.dataScope.all || session.user.reserved)) {
      try {
        final depts = await ref.read(qcRepositoryProvider).listDeptLookups();
        wards = [
          for (final d in depts)
            if (d.type.toUpperCase() == 'WARD' && d.code.trim().isNotEmpty)
              d.code.trim(),
        ];
      } catch (_) {
        wards = const [];
      }
    }
    if (disposed || wards.isEmpty) return;

    final seen = <String>{};
    final unique = <String>[];
    for (final w in wards) {
      final key = w.toUpperCase();
      if (!seen.add(key)) continue;
      unique.add(w);
      if (unique.length >= RealtimeStreamClient.maxWardsPerStream) break;
    }
    if (unique.isEmpty) return;

    client = RealtimeStreamClient(
      apiBase: apiBase,
      wardCodes: unique,
      accessToken: token,
      onEvent: (e) {
        if (disposed) return;
        _handle(ref, e);
      },
      onUnauthorized: () {
        if (disposed) return;
        // token 过期：刷新会话；sessionProvider 变化后本 Provider 重建并带新 token 重连
        // ignore: discarded_futures
        ref.read(sessionProvider.notifier).refreshTokens();
      },
    );
    client!.start();
  }

  unawaited(start());

  ref.onDispose(() {
    disposed = true;
    client?.stop();
    client = null;
  });
});

void _handle(Ref ref, RealtimeEvent e) {
  // 仅质控业务事件触发对应域重拉；TASK/病人/评估等属护理通道，避免冲掉执行中草稿。
  switch (e.type) {
    case RealtimeEvent.adverseChanged:
    case RealtimeEvent.checkChanged:
    case RealtimeEvent.riskChanged:
    case RealtimeEvent.kpiChanged:
      bumpQcRealtime(ref, e.type);
  }
}
