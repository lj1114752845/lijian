import 'package:file_picker/file_picker.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import 'package:mobile_nursing/core/device/webview_info.dart';
import 'package:mobile_nursing/core/widgets/nursing_overlays.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';
import 'package:webview_flutter/webview_flutter.dart';
import 'package:webview_flutter_android/webview_flutter_android.dart';

/// Android WebView 默认不响应 `<input type=file>`，须显式接原生文件选择。
Future<void> attachAndroidFileChooser(WebViewController controller, BuildContext context) async {
  if (kIsWeb || defaultTargetPlatform != TargetPlatform.android) return;
  final platform = controller.platform;
  if (platform is! AndroidWebViewController) return;
  await platform.setOnShowFileSelector((params) => pickFilesForWebView(context, params));
}

/// 相册/拍照/录像与普通文件选择，返回可被 WebView 消费的 file URI 列表。
@visibleForTesting
Future<List<String>> pickFilesForWebView(
  BuildContext context,
  FileSelectorParams params,
) async {
  final accepts = params.acceptTypes.map((e) => e.toLowerCase()).toList();
  final image = accepts.isNotEmpty && accepts.every((a) => a.contains('image'));
  final video = accepts.isNotEmpty && accepts.every((a) => a.contains('video'));
  if (image || video) {
    if (!context.mounted) return const [];
    final capture = await _askCaptureOrAlbum(context, video: video);
    if (capture == null || !context.mounted) return const [];
    if (capture) {
      final allowed = await requestCapturePermissions();
      if (!allowed) {
        if (context.mounted) {
          TToast.showText('请允许相机和麦克风权限后再拍照或录像', context: context);
        }
        return const [];
      }
    }
    final picker = ImagePicker();
    final source = capture ? ImageSource.camera : ImageSource.gallery;
    if (video) {
      final file = await picker.pickVideo(source: source);
      if (file == null) return const [];
      return [Uri.file(file.path).toString()];
    }
    if (!capture && params.mode == FileSelectorMode.openMultiple) {
      final files = await picker.pickMultiImage();
      return [for (final f in files) Uri.file(f.path).toString()];
    }
    final file = await picker.pickImage(source: source);
    if (file == null) return const [];
    return [Uri.file(file.path).toString()];
  }
  if (params.mode == FileSelectorMode.openMultiple) {
    final files = await FilePicker.pickFiles();
    return [for (final f in files) f.uri.toString()];
  }
  final file = await FilePicker.pickFile();
  if (file == null) return const [];
  return [file.uri.toString()];
}

/// true 拍照/录像，false 相册。取消返回 null。
Future<bool?> _askCaptureOrAlbum(BuildContext context, {required bool video}) {
  return pickFromActionSheet<bool>(
    context: context,
    subtitle: video ? '上传视频' : '上传图片',
    options: [
      (true, video ? '录像' : '拍照'),
      (false, '相册'),
    ],
  );
}
