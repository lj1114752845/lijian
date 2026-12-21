import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';
import 'package:mobile_nursing/router/app_router.dart';
import 'package:open_filex/open_filex.dart';
import 'package:package_info_plus/package_info_plus.dart';
import 'package:path_provider/path_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

const appReleaseAppId = 'mobile_nursing';
const _skipCodeKey = 'app-update-skip-code-mobile_nursing';

class AppReleaseLatest {
  AppReleaseLatest({
    required this.versionName,
    required this.versionCode,
    required this.forceUpdate,
    required this.apkUrl,
    this.changelog,
  });

  final String versionName;
  final int versionCode;
  final bool forceUpdate;
  final String apkUrl;
  final String? changelog;

  factory AppReleaseLatest.fromJson(Map<String, dynamic> j) => AppReleaseLatest(
    versionName: (j['versionName'] ?? '').toString(),
    versionCode: (j['versionCode'] as num?)?.toInt() ?? 0,
    forceUpdate: j['forceUpdate'] == true,
    apkUrl: (j['apkUrl'] ?? '').toString(),
    changelog: j['changelog']?.toString(),
  );
}

/// 宿主挂在根 MaterialApp.builder（Navigator 之上），自身 context 不含 Navigator/Overlay；
/// 弹窗、关窗与提示统一用根 Navigator 的 context（与 critical_alert / notice_ack 同模式）。
BuildContext? get _navContext {
  final ctx = rootNavigatorKey.currentContext;
  return (ctx != null && ctx.mounted) ? ctx : null;
}

/// 启动后检查更新（仅 Android；检查失败记日志不挡主流程）。
Future<void> checkAppUpdate(WidgetRef ref) async {
  if (kIsWeb || defaultTargetPlatform != TargetPlatform.android) return;
  var localCode = 0;
  AppReleaseLatest? latest;
  try {
    final info = await PackageInfo.fromPlatform();
    localCode = int.tryParse(info.buildNumber) ?? 0;
    if (localCode <= 0) return;
    final client = ref.read(apiClientProvider);
    latest = await client.get<AppReleaseLatest?>(
      '/public/app-releases/latest',
      query: {'appId': appReleaseAppId, 'platform': 'ANDROID'},
      auth: false,
      parse: (data) {
        if (data == null) return null;
        if (data is! Map) return null;
        return AppReleaseLatest.fromJson(Map<String, dynamic>.from(data));
      },
    );
  } catch (e) {
    // 检查失败不挡主流程，但不再静默吞
    debugPrint('checkAppUpdate 检查失败: $e');
    return;
  }
  if (latest == null || latest.versionCode <= localCode) return;
  if (!latest.forceUpdate) {
    final skipped = AppPrefs.instance.getInt(_skipCodeKey) ?? 0;
    if (skipped == latest.versionCode) return;
  }
  try {
    await _promptUpdate(ref, latest);
  } catch (e, st) {
    debugPrint('checkAppUpdate 弹窗异常: $e\n$st');
    if (latest.forceUpdate) {
      // 强更拦截不因弹窗异常失效：延迟后重试整个检查流程
      await Future<void>.delayed(const Duration(seconds: 5));
      unawaited(checkAppUpdate(ref));
    }
  }
}

Future<void> _promptUpdate(WidgetRef ref, AppReleaseLatest latest) async {
  final ctx = _navContext;
  if (ctx == null) {
    throw StateError('根 Navigator 未就绪，无法弹更新窗');
  }
  final note = (latest.changelog ?? '').trim();
  final content = [
    '发现新版本 ${latest.versionName}（${latest.versionCode}）',
    if (note.isNotEmpty) note,
    if (latest.forceUpdate) '须更新后继续使用。',
  ].join('\n\n');

  final ok = await TDialog.show<bool>(
    ctx,
    barrierDismissible: !latest.forceUpdate,
    dialog: PopScope(
      canPop: !latest.forceUpdate,
      child: TDialog(
        title: const Text('版本更新'),
        content: Text(content),
        actions: [
          if (!latest.forceUpdate)
            const TDialogAction(child: Text('稍后'), result: false),
          const TDialogAction(
            child: Text('立即更新'),
            role: TDialogActionRole.primary,
            result: true,
          ),
        ],
      ),
    ),
  );
  if (ok != true) {
    if (!latest.forceUpdate) {
      await AppPrefs.instance.setInt(_skipCodeKey, latest.versionCode);
      return;
    }
    // 强更未确认（异常关窗）：抛出交由上层重试，保持拦截
    throw StateError('强更弹窗未确认即关闭');
  }
  await _downloadAndInstall(ref, latest);
}

Future<void> _downloadAndInstall(WidgetRef ref, AppReleaseLatest latest) async {
  final apiBase = ref.read(apiBaseProvider);
  final url = latest.apkUrl.startsWith('http')
      ? latest.apkUrl
      : '$apiBase${latest.apkUrl}';
  final dir = await getTemporaryDirectory();
  final file = File(
    '${dir.path}/update_${appReleaseAppId}_${latest.versionCode}.apk',
  );
  final ctx = _navContext;
  if (ctx == null || !ctx.mounted) {
    throw StateError('根 Navigator 未就绪，无法弹下载进度窗');
  }

  var progress = 0.0;
  StateSetter? setProgress;

  // 进度条无 TDesign 等价物，壳用 TDialog；勿 await（下载完成后再 pop）。
  // ignore: unawaited_futures
  TDialog.show<void>(
    ctx,
    barrierDismissible: false,
    dialog: TDialog(
      title: const Text('正在下载'),
      content: StatefulBuilder(
        builder: (ctx, setLocal) {
          setProgress = setLocal;
          return Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              LinearProgressIndicator(value: progress.clamp(0.0, 1.0)),
              const SizedBox(height: 8),
              Text('${(progress * 100).clamp(0, 100).toStringAsFixed(0)}%'),
            ],
          );
        },
      ),
      actions: const [],
    ),
  );

  try {
    final dio = Dio(
      BaseOptions(
        connectTimeout: const Duration(seconds: 20),
        receiveTimeout: const Duration(minutes: 10),
      ),
    );
    await dio.download(
      url,
      file.path,
      onReceiveProgress: (r, t) {
        if (t > 0) {
          progress = r / t;
          setProgress?.call(() {});
        }
      },
    );
  } catch (e) {
    rootNavigatorKey.currentState?.pop();
    final toastCtx = _navContext;
    if (toastCtx != null && toastCtx.mounted) {
      TToast.showText('下载失败：$e', context: toastCtx);
    }
    return;
  }

  rootNavigatorKey.currentState?.pop();

  await AppPrefs.instance.remove(_skipCodeKey);
  final result = await OpenFilex.open(file.path);
  final toastCtx = _navContext;
  if (result.type != ResultType.done && toastCtx != null && toastCtx.mounted) {
    TToast.showText(result.message, context: toastCtx);
  }
}
