import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/update/app_update.dart';

/// 挂在根 MaterialApp.builder：会话恢复并离开开屏后检查更新。
class AppUpdateHost extends ConsumerStatefulWidget {
  const AppUpdateHost({super.key, required this.child});

  final Widget? child;

  @override
  ConsumerState<AppUpdateHost> createState() => _AppUpdateHostState();
}

class _AppUpdateHostState extends ConsumerState<AppUpdateHost> {
  var _started = false;

  @override
  void initState() {
    super.initState();
    ref.listenManual(sessionReadyProvider, (_, ready) {
      if (ready) _scheduleCheck();
    });
    _scheduleCheck();
  }

  void _scheduleCheck() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_started || !mounted || !ref.read(sessionReadyProvider)) return;
      _started = true;
      unawaited(checkAppUpdate(ref));
    });
  }

  @override
  Widget build(BuildContext context) => widget.child ?? const SizedBox.shrink();
}
