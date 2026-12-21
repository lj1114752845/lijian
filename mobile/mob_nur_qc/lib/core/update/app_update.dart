import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mob_nur_qc/core/api/api_client.dart';
import 'package:mob_nur_qc/core/api/api_config.dart';
import 'package:mob_nur_qc/core/storage/prefs.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:open_filex/open_filex.dart';
import 'package:package_info_plus/package_info_plus.dart';
import 'package:path_provider/path_provider.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

const appReleaseAppId = 'mob_nur_qc';
const _skipCodeKey = 'app-update-skip-code-mob_nur_qc';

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

/// 启动后检查更新（仅 Android；失败静默）。
Future<void> checkAppUpdate(BuildContext context, WidgetRef ref) async {
  if (kIsWeb || !Platform.isAndroid) return;
  if (!context.mounted) return;
  try {
    final info = await PackageInfo.fromPlatform();
    final localCode = int.tryParse(info.buildNumber) ?? 0;
    if (localCode <= 0) return;
    final client = ref.read(apiClientProvider);
    final latest = await client.get<AppReleaseLatest?>(
      '/public/app-releases/latest',
      query: {'appId': appReleaseAppId, 'platform': 'ANDROID'},
      auth: false,
      parse: (data) {
        if (data == null) return null;
        if (data is! Map) return null;
        return AppReleaseLatest.fromJson(Map<String, dynamic>.from(data));
      },
    );
    if (latest == null || latest.versionCode <= localCode) return;
    if (!latest.forceUpdate) {
      final skipped = AppPrefs.instance.getInt(_skipCodeKey) ?? 0;
      if (skipped == latest.versionCode) return;
    }
    if (!context.mounted) return;
    await _promptUpdate(context, ref, latest);
  } catch (_) {
    // 检查失败不挡主流程
  }
}

Future<void> _promptUpdate(
  BuildContext context,
  WidgetRef ref,
  AppReleaseLatest latest,
) async {
  final note = (latest.changelog ?? '').trim();
  final content = [
    '发现新版本 ${latest.versionName}（${latest.versionCode}）',
    if (note.isNotEmpty) note,
    if (latest.forceUpdate) '须更新后继续使用。',
  ].join('\n\n');

  final ok = await qcShowDialog<bool>(
    context,
    barrierDismissible: !latest.forceUpdate,
    dialog: TDialog(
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
  );
  if (ok != true) {
    if (!latest.forceUpdate) {
      await AppPrefs.instance.setInt(_skipCodeKey, latest.versionCode);
    }
    return;
  }
  if (!context.mounted) return;
  await _downloadAndInstall(context, ref, latest);
}

Future<void> _downloadAndInstall(
  BuildContext context,
  WidgetRef ref,
  AppReleaseLatest latest,
) async {
  final apiBase = ref.read(apiBaseProvider);
  final url = latest.apkUrl.startsWith('http')
      ? latest.apkUrl
      : '$apiBase${latest.apkUrl}';
  final dir = await getTemporaryDirectory();
  final file = File('${dir.path}/update_${appReleaseAppId}_${latest.versionCode}.apk');
  if (!context.mounted) return;

  var progress = 0.0;
  StateSetter? setProgress;

  // 进度条无 TDesign 等价物，壳用 TDialog；勿 await（下载完成后再 pop）。
  // ignore: unawaited_futures
  TDialog.show<void>(
    context,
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
    if (context.mounted) {
      Navigator.of(context, rootNavigator: true).pop();
      TToast.showText('下载失败：$e', context: context);
    }
    return;
  }

  if (!context.mounted) return;
  Navigator.of(context, rootNavigator: true).pop();

  await AppPrefs.instance.remove(_skipCodeKey);
  final result = await OpenFilex.open(file.path);
  if (result.type != ResultType.done && context.mounted) {
    TToast.showText(result.message, context: context);
  }
}
