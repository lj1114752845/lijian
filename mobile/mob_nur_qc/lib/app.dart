import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/models/auth_models.dart';
import 'package:mob_nur_qc/core/realtime/realtime_bridge.dart';
import 'package:mob_nur_qc/core/theme/app_theme.dart';
import 'package:mob_nur_qc/core/theme/skin_provider.dart';
import 'package:mob_nur_qc/core/update/app_update_host.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';
import 'package:mob_nur_qc/router/app_router.dart';

class QcApp extends ConsumerWidget {
  const QcApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    ref.watch(qcRealtimeBridgeProvider);
    final skin = ref.watch(skinProvider);
    final router = ref.watch(appRouterProvider);
    ref.listen<AuthSession?>(sessionProvider, (prev, next) {
      if (prev == null || next != null) return;
      if (!ref.read(sessionReadyProvider)) return;
      final reason = ref.read(logoutReasonProvider);
      final r = reason?.trim();
      final target = (r == null || r.isEmpty)
          ? '/login'
          : Uri(path: '/login', queryParameters: {'reason': r}).toString();
      router.go(target);
    });
    return MaterialApp.router(
      title: '移动质控',
      debugShowCheckedModeBanner: false,
      theme: buildAppTheme(skin),
      routerConfig: router,
      locale: const Locale('zh', 'CN'),
      supportedLocales: const [
        Locale('zh', 'CN'),
        Locale('en', 'US'),
      ],
      localizationsDelegates: const [
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      builder: (context, child) {
        // edge-to-edge 下保证 padding 至少覆盖 viewPadding，供 SafeArea / 顶栏避让系统栏。
        final mq = MediaQuery.of(context);
        final vp = mq.viewPadding;
        final pad = mq.padding;
        return MediaQuery(
          data: mq.copyWith(
            padding: EdgeInsets.only(
              left: pad.left > vp.left ? pad.left : vp.left,
              top: pad.top > vp.top ? pad.top : vp.top,
              right: pad.right > vp.right ? pad.right : vp.right,
              bottom: pad.bottom > vp.bottom ? pad.bottom : vp.bottom,
            ),
          ),
          child: AppUpdateHost(child: child),
        );
      },
    );
  }
}
