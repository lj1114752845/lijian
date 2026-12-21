import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/features/shell/critical_alert.dart';
import 'package:mobile_nursing/features/shell/notice_ack.dart';
import 'package:mobile_nursing/features/shell/realtime_bridge.dart';
import 'package:mobile_nursing/features/shell/realtime_notice.dart';
import 'package:mobile_nursing/core/theme/app_theme.dart';
import 'package:mobile_nursing/core/theme/skin_provider.dart';
import 'package:mobile_nursing/features/shell/app_update_host.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/router/app_router.dart';

class NursingApp extends ConsumerWidget {
  const NursingApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    ref.watch(realtimeBridgeProvider);
    final skin = ref.watch(skinProvider);
    final router = ref.watch(appRouterProvider);
    // 会话被清掉时立刻 go 登录（不单靠 redirect），避免停在业务页。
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
      title: '移动护理',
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
        final merged = MediaQuery(
          data: mq.copyWith(
            padding: EdgeInsets.only(
              left: pad.left > vp.left ? pad.left : vp.left,
              top: pad.top > vp.top ? pad.top : vp.top,
              right: pad.right > vp.right ? pad.right : vp.right,
              bottom: pad.bottom > vp.bottom ? pad.bottom : vp.bottom,
            ),
          ),
          child: AppUpdateHost(
            child: Stack(
              fit: StackFit.expand,
              children: [
                ?child,
                const RealtimeNoticeBanner(),
                // 危急值强制弹窗：责护/无责护全员；确认前不关闭；跨端SSE同步消失
                const CriticalAlertHost(),
                const NoticeAckHost(),
              ],
            ),
          ),
        );
        return merged;
      },
    );
  }
}
