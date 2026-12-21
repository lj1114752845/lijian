import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/models/auth_models.dart';
import 'package:mob_nur_qc/features/assess/sheet_page.dart';
import 'package:mob_nur_qc/features/auth/login_page.dart';
import 'package:mob_nur_qc/features/auth/server_config_page.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';
import 'package:mob_nur_qc/features/auth/splash_page.dart';
import 'package:mob_nur_qc/features/adverse/adverse_detail_page.dart';
import 'package:mob_nur_qc/features/adverse/adverse_list_page.dart';
import 'package:mob_nur_qc/features/check/check_home_page.dart';
import 'package:mob_nur_qc/features/check/check_plan_detail_page.dart';
import 'package:mob_nur_qc/features/kpi/kpi_page.dart';
import 'package:mob_nur_qc/features/me/change_password_page.dart';
import 'package:mob_nur_qc/features/me/me_page.dart';
import 'package:mob_nur_qc/features/me/profile_page.dart';
import 'package:mob_nur_qc/features/risk/risk_detail_page.dart';
import 'package:mob_nur_qc/features/risk/risk_list_page.dart';
import 'package:mob_nur_qc/features/shell/main_shell.dart';

final rootNavigatorKey = GlobalKey<NavigatorState>();

String _loginLocation({String? reason}) {
  final r = reason?.trim();
  if (r == null || r.isEmpty) return '/login';
  return Uri(path: '/login', queryParameters: {'reason': r}).toString();
}

final appRouterProvider = Provider<GoRouter>((ref) {
  final refresh = _RouterRefresh(ref);
  ref.onDispose(refresh.dispose);

  return GoRouter(
    navigatorKey: rootNavigatorKey,
    initialLocation: '/splash',
    refreshListenable: refresh,
    redirect: (context, state) {
      final ready = ref.read(sessionReadyProvider);
      final loc = state.matchedLocation;
      final onSplash = loc == '/splash';
      // 会话未恢复：只留在开屏，盖住冷启动白屏；就绪后立刻切走（无固定计时）
      if (!ready) return onSplash ? null : '/splash';
      if (onSplash) {
        final session = ref.read(sessionProvider);
        if (session == null) {
          return _loginLocation(reason: ref.read(logoutReasonProvider));
        }
        return _firstTab(session.user);
      }
      final session = ref.read(sessionProvider);
      final user = session?.user;
      final loggingIn = loc == '/login';
      final configuringServer = loc == '/server-config';
      final signedIn = session != null;
      if (!signedIn) {
        if (loggingIn || configuringServer) return null;
        return _loginLocation(reason: ref.read(logoutReasonProvider));
      }
      if (loggingIn || configuringServer) return _firstTab(user);
      if (loc.startsWith('/adverse') && user != null && !user.hasPermission(Perm.qcAdverseView)) {
        return _firstTab(user);
      }
      if (loc.startsWith('/check') && user != null && !user.hasPermission(Perm.qcCheckView)) {
        return _firstTab(user);
      }
      if (loc.startsWith('/risk') && user != null && !user.hasPermission(Perm.qcRiskView)) {
        return _firstTab(user);
      }
      if (loc.startsWith('/kpi') && user != null && !user.hasPermission(Perm.qcKpiView)) {
        return _firstTab(user);
      }
      return null;
    },
    routes: [
      GoRoute(
        path: '/splash',
        builder: (context, state) => const SplashPage(),
      ),
      GoRoute(
        path: '/login',
        builder: (context, state) => const LoginPage(),
      ),
      GoRoute(
        path: '/server-config',
        builder: (context, state) => const ServerConfigPage(),
      ),
      StatefulShellRoute.indexedStack(
        builder: (context, state, navigationShell) {
          return MainShell(navigationShell: navigationShell);
        },
        branches: [
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/adverse',
                builder: (context, state) => const AdverseListPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/check',
                builder: (context, state) => const CheckHomePage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/risk',
                builder: (context, state) => const RiskListPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/kpi',
                builder: (context, state) => const KpiPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/me',
                builder: (context, state) => const MePage(),
              ),
            ],
          ),
        ],
      ),
      GoRoute(
        path: '/adverse/:id',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) {
          final id = int.tryParse(state.pathParameters['id'] ?? '') ?? 0;
          return AdverseDetailPage(id: id);
        },
      ),
      GoRoute(
        path: '/check/plans/:id',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) {
          final id = int.tryParse(state.pathParameters['id'] ?? '') ?? 0;
          return CheckPlanDetailPage(id: id);
        },
      ),
      GoRoute(
        path: '/risk/:id',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) {
          final id = int.tryParse(state.pathParameters['id'] ?? '') ?? 0;
          return RiskDetailPage(id: id);
        },
      ),
      GoRoute(
        path: '/kpi/:id',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) {
          final id = int.tryParse(state.pathParameters['id'] ?? '') ?? 0;
          return KpiPeriodDetailPage(id: id);
        },
      ),
      GoRoute(
        path: '/me/profile',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) => const ProfilePage(),
      ),
      GoRoute(
        path: '/me/change-password',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) => const ChangePasswordPage(),
      ),
      GoRoute(
        path: '/sheet',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) {
          final extra = state.extra;
          if (extra is SheetPageArgs) {
            return SheetPage(
              sheetCode: extra.sheetCode,
              sheetName: extra.sheetName,
              cureNo: extra.cureNo,
              recordId: extra.recordId,
              mode: extra.mode,
              nurseTaskId: extra.nurseTaskId,
              extraParams: extra.extraParams,
              archiveOnly: extra.archiveOnly,
              sheetConfig: extra.sheetConfig,
              initialRecord: extra.initialRecord,
              adverseActionId: extra.adverseActionId,
              checkIssueId: extra.checkIssueId,
              checkPlanId: extra.checkPlanId,
              evidenceKey: extra.evidenceKey,
              submitKind: extra.submitKind,
              wardCode: extra.wardCode,
              patientId: extra.patientId,
              visitId: extra.visitId,
            );
          }
          return const Scaffold(body: Center(child: Text('文书参数缺失')));
        },
      ),
    ],
  );
});

String _firstTab(CurrentUser? user) {
  if (user == null) return '/login';
  if (user.hasPermission(Perm.qcAdverseView)) return '/adverse';
  if (user.hasPermission(Perm.qcCheckView)) return '/check';
  if (user.hasPermission(Perm.qcRiskView)) return '/risk';
  if (user.hasPermission(Perm.qcKpiView)) return '/kpi';
  return '/me';
}

class _RouterRefresh extends ChangeNotifier {
  _RouterRefresh(this._ref) {
    _sub1 = _ref.listen(sessionProvider, (_, __) => notifyListeners());
    _sub2 = _ref.listen(sessionReadyProvider, (_, __) => notifyListeners());
  }

  final Ref _ref;
  late final ProviderSubscription<AuthSession?> _sub1;
  late final ProviderSubscription<bool> _sub2;

  @override
  void dispose() {
    _sub1.close();
    _sub2.close();
    super.dispose();
  }
}
