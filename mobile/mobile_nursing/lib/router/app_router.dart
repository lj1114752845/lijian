import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/features/assess/assess_page.dart';
import 'package:mobile_nursing/features/assess/record_page.dart';
import 'package:mobile_nursing/features/assess/sheet_page.dart';
import 'package:mobile_nursing/features/auth/login_page.dart';
import 'package:mobile_nursing/features/auth/server_config_page.dart';
import 'package:mobile_nursing/features/auth/splash_page.dart';
import 'package:mobile_nursing/features/me/change_password_page.dart';
import 'package:mobile_nursing/features/me/me_page.dart';
import 'package:mobile_nursing/features/me/profile_page.dart';
import 'package:mobile_nursing/features/patients/patient_detail_page.dart';
import 'package:mobile_nursing/features/patients/patient_list_page.dart';
import 'package:mobile_nursing/features/shell/main_shell.dart';
import 'package:mobile_nursing/features/clinical/vitals_page.dart';
import 'package:mobile_nursing/features/bedside/ward_bedside_page.dart';
import 'package:mobile_nursing/features/transfusion/ward_transfusion_page.dart';

import 'package:mobile_nursing/features/qc/qc_tasks_page.dart';
import 'package:mobile_nursing/features/tasks/patient_tasks_page.dart';
import 'package:mobile_nursing/features/tasks/ward_tasks_page.dart';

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
      if (loc.startsWith('/patients') && user != null && !user.hasPermission(Perm.bedsView)) {
        return _firstTab(user);
      }
      if (_isQcTasks(loc) && user != null && !_canQcTasks(user)) {
        return _firstTab(user);
      }
      if (user != null && _isSheetRoute(loc)) {
        if (!_mayOpenSheet(user, state.extra)) return _firstTab(user);
      } else if (user != null) {
        final need = _clinicalPermissionFor(loc);
        if (need != null && !user.hasPermission(need)) {
          return _firstTab(user);
        }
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
      // 底栏 Tab 仅挂列表页；详情/评估/文书等用 root navigator 整页盖住 Shell
      StatefulShellRoute.indexedStack(
        builder: (context, state, navigationShell) {
          return MainShell(navigationShell: navigationShell);
        },
        branches: [
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/patients',
                builder: (context, state) => const PatientListPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/tasks',
                builder: (context, state) => const WardTasksPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/bedside',
                builder: (context, state) => WardBedsidePage(
                  initialType: state.uri.queryParameters['type'],
                ),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/transfusion',
                builder: (context, state) => const WardTransfusionPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/qc-tasks',
                builder: (context, state) => const QcTasksPage(),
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
        path: '/patients/:cureNo',
        parentNavigatorKey: rootNavigatorKey,
        builder: (context, state) => PatientDetailPage(
          cureNo: Uri.decodeComponent(state.pathParameters['cureNo']!),
        ),
        routes: [
          GoRoute(
            path: 'tasks',
            parentNavigatorKey: rootNavigatorKey,
            builder: (context, state) => PatientTasksPage(
              cureNo: Uri.decodeComponent(state.pathParameters['cureNo']!),
            ),
          ),
          GoRoute(
            path: 'assess',
            parentNavigatorKey: rootNavigatorKey,
            builder: (context, state) => AssessPage(
              cureNo: Uri.decodeComponent(state.pathParameters['cureNo']!),
            ),
          ),
          GoRoute(
            path: 'records',
            parentNavigatorKey: rootNavigatorKey,
            builder: (context, state) => RecordPage(
              cureNo: Uri.decodeComponent(state.pathParameters['cureNo']!),
            ),
          ),
          GoRoute(
            path: 'vitals',
            parentNavigatorKey: rootNavigatorKey,
            builder: (context, state) => VitalsPage(
              cureNo: Uri.decodeComponent(state.pathParameters['cureNo']!),
            ),
          ),
          GoRoute(
            path: 'bedside',
            parentNavigatorKey: rootNavigatorKey,
            builder: (context, state) => WardBedsidePage(
              lockedCureNo: Uri.decodeComponent(state.pathParameters['cureNo']!),
            ),
          ),
        ],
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
              bloodBagId: extra.bloodBagId,
              bloodAction: extra.bloodAction,
              bloodProofs: extra.bloodProofs,
              extraParams: extra.extraParams,
              archiveOnly: extra.archiveOnly,
              sheetConfig: extra.sheetConfig,
              initialRecord: extra.initialRecord,
              adverseActionId: extra.adverseActionId,
              checkIssueId: extra.checkIssueId,
              evidenceKey: extra.evidenceKey,
              submitKind: extra.submitKind,
              wardCode: extra.wardCode,
              proofs: extra.proofs,
            );
          }
          final q = state.uri.queryParameters;
          return SheetPage(
            sheetCode: q['sheetCode'] ?? '',
            sheetName: q['sheetName'] ?? '',
            cureNo: q['cureNo'] ?? '',
            recordId: q['recordId'],
            mode: q['mode'] ?? 'new',
            nurseTaskId: q['nurseTaskId'],
          );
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
    ],
  );
});

bool _isQcTasks(String loc) => loc == '/qc-tasks' || loc.startsWith('/qc-tasks/');

bool _canQcTasks(CurrentUser user) => user.hasPermission(Perm.qcTasks);

bool _isSheetRoute(String loc) {
  final path = loc.split('?').first;
  return path == '/sheet' || path.startsWith('/sheet/');
}

/// 文书页按入口权限鉴权；无 [SheetPageArgs]（深链）时任一可开文书模块即可。
bool _mayOpenSheet(CurrentUser user, Object? extra) {
  if (extra is SheetPageArgs) {
    return user.hasPermission(extra.accessPermission);
  }
  const any = <String>[
    Perm.clinicalAssess,
    Perm.clinicalRecords,
    Perm.clinicalTasks,
    Perm.clinicalBedside,
    Perm.qcCheck,
    Perm.qcAdverse,
  ];
  return any.any(user.hasPermission);
}

/// 临床路由所需权限；非临床页返回 null（勿用 contains，避免 /qc-tasks 误伤）。
String? _clinicalPermissionFor(String loc) {
  final path = loc.split('?').first;
  const tabRoots = <String, String>{
    '/tasks': Perm.clinicalTasks,
    '/bedside': Perm.clinicalBedside,
    '/transfusion': Perm.clinicalBedside,
  };
  for (final e in tabRoots.entries) {
    if (path == e.key || path.startsWith('${e.key}/')) return e.value;
  }
  final underPatient = RegExp(r'^/patients/[^/]+/(assess|records|tasks|bedside|vitals)(/|$)');
  final m = underPatient.firstMatch(path);
  if (m == null) return null;
  return switch (m.group(1)) {
    'assess' => Perm.clinicalAssess,
    'records' => Perm.clinicalRecords,
    'tasks' => Perm.clinicalTasks,
    'bedside' => Perm.clinicalBedside,
    'vitals' => Perm.clinicalVitals,
    _ => null,
  };
}

String _firstTab(CurrentUser? user) {
  if (user == null) return '/login';
  if (user.hasPermission(Perm.bedsView)) return '/patients';
  if (user.hasPermission(Perm.clinicalTasks)) return '/tasks';
  if (user.hasPermission(Perm.clinicalBedside)) return '/bedside';
  if (_canQcTasks(user)) return '/qc-tasks';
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
