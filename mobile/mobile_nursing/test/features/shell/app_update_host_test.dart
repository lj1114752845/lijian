import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';
import 'package:mobile_nursing/features/shell/app_update_host.dart';
import 'package:mobile_nursing/router/app_router.dart';
import 'package:package_info_plus/package_info_plus.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUpAll(() async {
    SharedPreferences.setMockInitialValues({});
    await AppPrefs.init();
  });

  setUp(() async {
    await AppPrefs.instance.clear();
    debugDefaultTargetPlatformOverride = TargetPlatform.android;
    PackageInfo.setMockInitialValues(
      appName: '移动护理',
      packageName: 'com.lj.mobile_nursing',
      version: '1.0.0',
      buildNumber: '1',
      buildSignature: '',
    );
  });

  testWidgets('会话就绪且离开开屏后才弹非强更窗，稍后写入跳过版本', (tester) async {
    final harness = _Harness(forceUpdate: false, versionCode: 9998);
    addTearDown(harness.dispose);

    await harness.pump(tester);
    await tester.pumpAndSettle();
    expect(find.text('开屏'), findsOneWidget);
    expect(harness.adapter.requests, 0);
    expect(find.text('版本更新'), findsNothing);

    await harness.markReady(tester);
    expect(find.text('登录'), findsOneWidget);
    expect(harness.adapter.requests, 1);
    expect(find.text('版本更新'), findsOneWidget);
    expect(find.text('稍后'), findsOneWidget);
    expect(find.text('立即更新'), findsOneWidget);

    await tester.tap(find.text('稍后'));
    await tester.pumpAndSettle();
    expect(find.text('版本更新'), findsNothing);
    expect(
      AppPrefs.instance.getInt('app-update-skip-code-mobile_nursing'),
      9998,
    );
    debugDefaultTargetPlatformOverride = null;
  });

  testWidgets('已稍后的同版本不重复弹窗', (tester) async {
    await AppPrefs.instance.setInt('app-update-skip-code-mobile_nursing', 9998);
    final harness = _Harness(forceUpdate: false, versionCode: 9998);
    addTearDown(harness.dispose);

    await harness.pump(tester);
    await harness.markReady(tester);

    expect(harness.adapter.requests, 1);
    expect(find.text('版本更新'), findsNothing);
    expect(
      AppPrefs.instance.getInt('app-update-skip-code-mobile_nursing'),
      9998,
    );
    debugDefaultTargetPlatformOverride = null;
  });

  testWidgets('强更窗无稍后，遮罩与系统返回都不能关闭', (tester) async {
    await AppPrefs.instance.setInt('app-update-skip-code-mobile_nursing', 9998);
    final harness = _Harness(forceUpdate: true);
    addTearDown(harness.dispose);

    await harness.pump(tester);
    await harness.markReady(tester);

    expect(find.text('版本更新'), findsOneWidget);
    expect(find.textContaining('须更新后继续使用。'), findsOneWidget);
    expect(find.text('稍后'), findsNothing);
    expect(find.text('立即更新'), findsOneWidget);

    await tester.tapAt(const Offset(5, 5));
    await tester.pumpAndSettle();
    expect(find.text('版本更新'), findsOneWidget);

    await tester.binding.handlePopRoute();
    await tester.pumpAndSettle();
    expect(find.text('版本更新'), findsOneWidget);
    debugDefaultTargetPlatformOverride = null;
  });
}

class _Harness {
  _Harness({required this.forceUpdate, this.versionCode = 9999})
    : adapter = _ReleaseAdapter(forceUpdate, versionCode) {
    dio.httpClientAdapter = adapter;
    container = ProviderContainer(
      overrides: [
        dioProvider.overrideWithValue(dio),
        sessionReadyProvider.overrideWith((ref) => false),
      ],
    );
    router = GoRouter(
      navigatorKey: rootNavigatorKey,
      initialLocation: '/splash',
      refreshListenable: refresh,
      redirect: (context, state) => ready ? '/login' : null,
      routes: [
        GoRoute(
          path: '/splash',
          builder: (context, state) => const Scaffold(body: Text('开屏')),
        ),
        GoRoute(
          path: '/login',
          builder: (context, state) => const Scaffold(body: Text('登录')),
        ),
      ],
    );
  }

  final bool forceUpdate;
  final int versionCode;
  final _ReleaseAdapter adapter;
  final Dio dio = Dio(BaseOptions(baseUrl: 'http://example.test/api'));
  final _ReadyRefresh refresh = _ReadyRefresh();
  late final ProviderContainer container;
  late final GoRouter router;
  bool ready = false;

  Future<void> pump(WidgetTester tester) async {
    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: MaterialApp.router(
          routerConfig: router,
          builder: (context, child) => AppUpdateHost(child: child),
        ),
      ),
    );
  }

  Future<void> markReady(WidgetTester tester) async {
    ready = true;
    container.read(sessionReadyProvider.notifier).state = true;
    refresh.notifyListeners();
    await tester.pumpAndSettle();
  }

  void dispose() {
    router.dispose();
    dio.close(force: true);
    container.dispose();
  }
}

class _ReadyRefresh extends ChangeNotifier {
  void notify() => notifyListeners();
}

class _ReleaseAdapter implements HttpClientAdapter {
  _ReleaseAdapter(this.forceUpdate, this.versionCode);

  final bool forceUpdate;
  final int versionCode;
  int requests = 0;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    requests++;
    expect(options.path, '/public/app-releases/latest');
    expect(options.queryParameters['appId'], 'mobile_nursing');
    expect(options.queryParameters['platform'], 'ANDROID');
    return ResponseBody.fromString(
      jsonEncode({
        'code': 1,
        'data': {
          'versionName': '9.9.9-test',
          'versionCode': versionCode,
          'forceUpdate': forceUpdate,
          'apkUrl': '/uploads/test.apk',
          'changelog': '更新测试',
        },
      }),
      200,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
