import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mob_nur_qc/core/api/api_config.dart';
import 'package:mob_nur_qc/core/device/webview_info.dart';
import 'package:mob_nur_qc/core/theme/skin_provider.dart';
import 'package:mob_nur_qc/core/theme/skins.dart';
import 'package:mob_nur_qc/core/utils/avatar_url.dart';
import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:mob_nur_qc/core/widgets/qc_dialog.dart';
import 'package:package_info_plus/package_info_plus.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

final _systemInfoProvider = FutureProvider.autoDispose<DeviceSystemInfo?>((ref) {
  return readDeviceSystemInfo();
});

/// 构建渠道：debug 构建注入 dev（测试版），release 注入 release（正式版）。
/// 未注入时（如 flutter run 不带参数）按测试版展示，避免误标正式。
const _appChannel = String.fromEnvironment('APP_CHANNEL', defaultValue: 'dev');

final _appVersionProvider = FutureProvider.autoDispose<String>((ref) async {
  final info = await PackageInfo.fromPlatform();
  return _appChannel == 'dev' ? '${info.version}.dev' : info.version;
});

class MePage extends ConsumerWidget {
  const MePage({super.key});

  Future<void> _pickSkin(BuildContext context, WidgetRef ref) async {
    SkinId? picked;
    final done = Completer<SkinId?>();
    TActionSheet.showList<SkinId>(
      context,
      subtitle: '选择皮肤',
      cancelText: '取消',
      items: [
        for (final s in skins) TActionSheetItem(value: s.id, label: s.name),
      ],
      onSelected: (item) => picked = item.value,
      onClosed: () {
        if (!done.isCompleted) done.complete(picked);
      },
    );
    final id = await done.future;
    dismissSoftKeyboard();
    if (id != null) {
      await ref.read(skinProvider.notifier).setSkin(id);
    }
  }

  Future<void> _confirmSignOut(BuildContext context, WidgetRef ref) async {
    final ok = await qcShowDialog<bool>(
      context,
      barrierDismissible: true,
      dialog: const TDialog(
        title: Text('退出登录'),
        content: Text('确定退出当前账号？'),
        actions: [
          TDialogAction(child: Text('取消'), result: false),
          TDialogAction(
            child: Text('退出'),
            role: TDialogActionRole.destructive,
            result: true,
          ),
        ],
      ),
    );
    if (ok == true) {
      await ref.read(sessionProvider.notifier).signOut();
    }
  }

  Future<void> _showSystemInfo(BuildContext context, DeviceSystemInfo info) async {
    await qcShowDialog<void>(
      context,
      barrierDismissible: true,
      dialog: TDialog(
        title: const Text('系统信息'),
        content: SingleChildScrollView(
          child: SelectableText(
            [
              '设备：${info.deviceLabel}',
              '系统：${info.osLabel}',
              '内存：${info.memoryLabel}',
              '存储：${info.storageLabel}',
              '',
              'WebView 内核：${info.webViewLabel}',
              '包名：${info.packageName ?? '-'}',
              '内核版本：${info.packageVersion ?? '-'}',
              'Chrome 主版本：${info.chromeMajor ?? '-'}',
              '文书最低要求：Chrome ${DeviceSystemInfo.minChromeMajor}',
              '是否达标：${info.meetsSheetEmbedMin ? '是' : '否 / 未知'}',
              '',
              'User-Agent',
              info.userAgent ?? '-',
            ].join('\n'),
          ),
        ),
        actions: const [
          TDialogAction(
            child: Text('关闭'),
            role: TDialogActionRole.primary,
            result: null,
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final user = ref.watch(currentUserProvider);
    final skin = ref.watch(skinProvider);
    final systemInfo = ref.watch(_systemInfoProvider);
    final appVersion = ref.watch(_appVersionProvider);
    final apiBase = ref.watch(apiBaseProvider);
    final td = context.tTheme;
    final avatarUrl = resolveAvatarUrl(user?.avatar, apiBase);
    final initial = user?.name.isNotEmpty == true ? user!.name.characters.first : '?';

    return Scaffold(
      appBar: const QcAppBar(),
      body: ListView(
          padding: const EdgeInsets.fromLTRB(8, 8, 8, 24),
          children: [
          TCellGroup(
            variant: TCellGroupVariant.card,
            cells: [
              TCell(
                title: Text(user?.name ?? '-', style: const TextStyle(fontWeight: FontWeight.w600)),
                subtitle: Text(
                  '${user?.empNo ?? ''} · ${(user?.roles.isNotEmpty ?? false) ? user!.roles.join(',') : '无角色'}',
                ),
                image: CircleAvatar(
                  backgroundColor: Color(skin.actionBg),
                  backgroundImage: avatarUrl != null &&
                          (avatarUrl.startsWith('http://') || avatarUrl.startsWith('https://'))
                      ? NetworkImage(avatarUrl)
                      : null,
                  onBackgroundImageError: avatarUrl != null ? (_, _) {} : null,
                  child: avatarUrl != null &&
                          (avatarUrl.startsWith('http://') || avatarUrl.startsWith('https://'))
                      ? null
                      : Text(
                          initial,
                          style: TextStyle(color: Color(skin.primary), fontWeight: FontWeight.w700),
                        ),
                ),
                arrow: true,
                onTap: () => context.push('/me/profile'),
              ),
            ],
          ),
          const SizedBox(height: 12),
          TCellGroup(
            variant: TCellGroupVariant.card,
            cells: [
              if (user?.reserved != true)
                TCell(
                  title: const Text('修改密码'),
                  arrow: true,
                  onTap: () => context.push('/me/change-password'),
                ),
              TCell(
                title: const Text('皮肤'),
                subtitle: Text(skin.name),
                arrow: true,
                onTap: () => _pickSkin(context, ref),
              ),
              TCell(
                title: const Text('系统信息'),
                subtitle: Text(
                  systemInfo.when(
                    data: (info) => info?.summary ?? '读取失败',
                    loading: () => '读取中…',
                    error: (e, st) => '读取失败',
                  ),
                ),
                arrow: true,
                onTap: () {
                  final info = systemInfo.asData?.value;
                  if (info != null) _showSystemInfo(context, info);
                },
              ),
              TCell(
                title: const Text('版本号'),
                subtitle: Text(
                  appVersion.when(
                    data: (v) => _appChannel == 'dev' ? '$v（测试版）' : v,
                    loading: () => '读取中…',
                    error: (e, st) => '读取失败',
                  ),
                ),
              ),
              TCell(
                title: Text('退出登录', style: TextStyle(color: td.errorColor)),
                arrow: true,
                onTap: () => _confirmSignOut(context, ref),
              ),
            ],
          ),
          ],
        ),
    );
  }
}
