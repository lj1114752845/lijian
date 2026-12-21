import 'dart:async';
import 'dart:convert';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';
import 'package:mob_nur_qc/core/api/api_config.dart';
import 'package:mob_nur_qc/core/device/webview_info.dart';
import 'package:mob_nur_qc/core/utils/keyboard_dismiss.dart';
import 'package:mob_nur_qc/features/assess/sheet_embed_server.dart';
import 'package:mob_nur_qc/features/auth/session_provider.dart';
import 'package:mob_nur_qc/features/shell/qc_app_bar.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';
import 'package:webview_flutter/webview_flutter.dart';
import 'package:webview_flutter_android/webview_flutter_android.dart';

/// 任意入口打开同一张文书页。返回 true 表示已写入。
Future<bool> openSheetPage(
  BuildContext context, {
  required String sheetCode,
  String sheetName = '',
  String cureNo = '',
  String? recordId,
  String mode = 'new',
  String? nurseTaskId,
  Map<String, dynamic>? extraParams,
  bool archiveOnly = false,
  Map<String, dynamic>? sheetConfig,
  Map<String, dynamic>? initialRecord,
  int? adverseActionId,
  int? checkIssueId,
  int? checkPlanId,
  String? evidenceKey,
  String? submitKind,
  String? wardCode,
  String? patientId,
  String? visitId,
}) async {
  final saved = await context.push<bool>(
    '/sheet',
    extra: SheetPageArgs(
      sheetCode: sheetCode,
      sheetName: sheetName,
      cureNo: cureNo,
      recordId: recordId,
      mode: mode,
      nurseTaskId: nurseTaskId,
      extraParams: extraParams,
      archiveOnly: archiveOnly,
      sheetConfig: sheetConfig,
      initialRecord: initialRecord,
      adverseActionId: adverseActionId,
      checkIssueId: checkIssueId,
      checkPlanId: checkPlanId,
      evidenceKey: evidenceKey,
      submitKind: submitKind,
      wardCode: wardCode,
      patientId: patientId,
      visitId: visitId,
    ),
  );
  return saved == true;
}

class SheetPageArgs {
  const SheetPageArgs({
    required this.sheetCode,
    this.sheetName = '',
    this.cureNo = '',
    this.recordId,
    this.mode = 'new',
    this.nurseTaskId,
    this.extraParams,
    this.archiveOnly = false,
    this.sheetConfig,
    this.initialRecord,
    this.adverseActionId,
    this.checkIssueId,
    this.checkPlanId,
    this.evidenceKey,
    this.submitKind,
    this.wardCode,
    this.patientId,
    this.visitId,
  });

  final String sheetCode;
  final String sheetName;
  final String cureNo;
  final String? recordId;
  final String mode;
  final String? nurseTaskId;
  final Map<String, dynamic>? extraParams;
  final bool archiveOnly;
  final Map<String, dynamic>? sheetConfig;
  final Map<String, dynamic>? initialRecord;
  final int? adverseActionId;
  final int? checkIssueId;
  /// 质控端交检查证据时带上，区分护理端自查/整改任务接口。
  final int? checkPlanId;
  final String? evidenceKey;
  final String? submitKind;
  final String? wardCode;
  final String? patientId;
  final String? visitId;
}

/// 质控文书页：始终按 wardOnly 注入参数，不依赖床卡病人。
class SheetPage extends ConsumerStatefulWidget {
  const SheetPage({
    super.key,
    required this.sheetCode,
    required this.sheetName,
    this.cureNo = '',
    this.recordId,
    this.mode = 'new',
    this.nurseTaskId,
    this.extraParams,
    this.archiveOnly = false,
    this.sheetConfig,
    this.initialRecord,
    this.adverseActionId,
    this.checkIssueId,
    this.checkPlanId,
    this.evidenceKey,
    this.submitKind,
    this.wardCode,
    this.patientId,
    this.visitId,
  });

  final String sheetCode;
  final String sheetName;
  final String cureNo;
  final String? recordId;
  final String mode;
  final String? nurseTaskId;
  final Map<String, dynamic>? extraParams;
  final bool archiveOnly;
  final Map<String, dynamic>? sheetConfig;
  final Map<String, dynamic>? initialRecord;
  final int? adverseActionId;
  final int? checkIssueId;
  final int? checkPlanId;
  final String? evidenceKey;
  final String? submitKind;
  final String? wardCode;
  final String? patientId;
  final String? visitId;

  bool get readOnly => mode == 'view';
  bool get evidenceComplete => sheetConfig != null;

  bool get wardOnlyComplete =>
      checkIssueId != null ||
      (adverseActionId != null && sheetConfig != null) ||
      (submitKind ?? '').trim().startsWith('check-') ||
      (submitKind ?? '').trim() == 'qc-risk-evidence';

  bool get fromTask => (nurseTaskId ?? '').trim().isNotEmpty;
  bool get hideDraft => fromTask || archiveOnly || wardOnlyComplete;

  @override
  ConsumerState<SheetPage> createState() => _SheetPageState();
}

class _SheetPageState extends ConsumerState<SheetPage> {
  WebViewController? _web;
  Map<String, dynamic>? _payload;
  var _bootstrapped = false;
  var _opening = false;
  var _saving = false;
  var _leaving = false;
  String? _title;
  String? _error;
  bool _showScore = false;
  num? _score;

  @override
  Widget build(BuildContext context) {
    final title = (_title?.isNotEmpty == true)
        ? _title!
        : (widget.sheetName.isNotEmpty ? widget.sheetName : widget.sheetCode);

    ref.listen(sessionProvider, (prev, next) {
      final token = next?.accessToken ?? '';
      if (token.isEmpty || _payload == null) return;
      SheetEmbedServer.instance.setAccessToken(token);
    });

    if (_web == null && _error == null) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _open();
      });
    }

    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop || _leaving) return;
        _leaving = true;
        context.pop(false);
      },
      child: Scaffold(
        appBar: QcAppBar(
          title: title,
          useDefaultBack: true,
          actions: [
            if (_showScore && _score != null)
              TText(
                '总分 ${_formatScore(_score!)}',
                font: context.tTheme.fontBodySmall,
                style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: context.tTheme.errorColor,
                ),
              ),
            if (!widget.readOnly && _web != null) ...[
              if (!widget.hideDraft)
                qcTextAction(
                  label: '草稿',
                  onTap: _saving ? null : () => _call('saveDraft'),
                ),
              qcTextAction(
                label: widget.evidenceComplete ? '完成' : (widget.hideDraft ? '归档' : '保存'),
                onTap: _saving ? null : () => _call('submit'),
              ),
            ],
          ],
        ),
        body: _body(),
      ),
    );
  }

  Widget _body() {
    if (_error != null) {
      return _Message(text: _error!);
    }
    if (_web != null) {
      return WebViewWidget(
        controller: _web!,
        gestureRecognizers: {
          Factory<EagerGestureRecognizer>(() => EagerGestureRecognizer()),
        },
      );
    }
    return const Center(child: TLoading(size: 28));
  }

  String _resolvedSubmitKind() {
    final explicit = (widget.submitKind ?? '').trim();
    if (explicit.isNotEmpty) return explicit;
    if (widget.checkIssueId != null) {
      return widget.sheetConfig != null ? 'check-evidence' : 'check-sheet';
    }
    // 须有不良措施 id，禁止仅凭 sheetConfig 误判为 adverse-evidence（高危证据同构）
    if (widget.adverseActionId != null && widget.evidenceComplete) {
      return 'adverse-evidence';
    }
    return '';
  }

  Future<void> _open() async {
    if (_web != null || _error != null || _opening) return;
    _opening = true;
    final session = ref.read(sessionProvider);
    final token = session?.accessToken ?? '';
    if (token.isEmpty) {
      setState(() => _error = '未登录');
      _opening = false;
      return;
    }
    final apiBase = ref.read(apiBaseProvider);
    final api = Uri.tryParse(apiBase);
    if (api == null || api.host.isEmpty) {
      setState(() => _error = '服务器地址无效，请长按登录按钮进入服务器设置');
      _opening = false;
      return;
    }
    SheetEmbedServer.instance.setAccessToken(token);
    final user = session!.user;
    final kind = _resolvedSubmitKind();
    final actionId = widget.checkIssueId ?? widget.adverseActionId;
    final pid = (widget.patientId ?? '').trim();
    final vid = (widget.visitId ?? '').trim();
    _payload = {
      // 令牌仅由 SheetEmbedServer 代理注入，不进入 WebView JS
      'accessToken': '',
      'sheetCode': widget.sheetCode,
      'recordId': widget.recordId,
      'mode': widget.readOnly ? 'disabled' : 'edit',
      'patientId': pid,
      'visitId': vid.isEmpty ? null : vid,
      'operator': {'code': user.empNo, 'name': user.name},
      'externalParams': <String, dynamic>{
        if ((widget.cureNo).trim().isNotEmpty) 'CureNo': widget.cureNo.trim(),
        ...?widget.extraParams,
      },
      if ((widget.nurseTaskId ?? '').trim().isNotEmpty) 'nurseTaskId': widget.nurseTaskId,
      if (widget.sheetConfig != null) 'sheetConfig': widget.sheetConfig,
      if (widget.initialRecord != null) 'initialRecord': widget.initialRecord,
      if (kind.isNotEmpty) 'submitKind': kind,
      if (actionId != null) 'actionId': actionId,
      if (widget.checkPlanId != null) 'planId': widget.checkPlanId,
      if ((widget.evidenceKey ?? '').trim().isNotEmpty) 'evidenceKey': widget.evidenceKey,
      if ((widget.wardCode ?? '').trim().isNotEmpty) 'wardCode': widget.wardCode,
      // 证据模板共用配置名；导航栏以入口 sheetName 为准
      if (widget.sheetName.trim().isNotEmpty) 'pageTitle': widget.sheetName.trim(),
    };
    await _mountWeb(apiBase);
  }

  Future<void> _mountWeb(String apiBase) async {
    try {
      late final String origin;
      try {
        origin = await SheetEmbedServer.instance.origin(apiBase);
      } catch (e) {
        if (mounted) setState(() => _error = '文书页启动失败：$e');
        return;
      }
      if (!mounted) return;

      final controller = WebViewController()
        ..setJavaScriptMode(JavaScriptMode.unrestricted)
        ..setBackgroundColor(const Color(0xFFFFFFFF))
        ..addJavaScriptChannel('SheetBridge', onMessageReceived: _onBridge)
        ..setNavigationDelegate(
          NavigationDelegate(
            onWebResourceError: (err) {
              if (err.isForMainFrame == false) return;
              if (!mounted) return;
              setState(() => _error = '文书页打不开。\n${err.description}');
            },
          ),
        );
      // Android WebView 默认不响应 <input type=file>，须显式接文件选择。
      await _attachAndroidFileChooser(controller);
      await controller.loadRequest(Uri.parse('$origin/'));
      if (!mounted) return;
      setState(() => _web = controller);
    } finally {
      _opening = false;
    }
  }

  Future<void> _attachAndroidFileChooser(WebViewController controller) async {
    if (kIsWeb || defaultTargetPlatform != TargetPlatform.android) return;
    final platform = controller.platform;
    if (platform is! AndroidWebViewController) return;
    await platform.setOnShowFileSelector(_androidPickFiles);
  }

  Future<List<String>> _androidPickFiles(FileSelectorParams params) async {
    final accepts = params.acceptTypes.map((e) => e.toLowerCase()).toList();
    final image = accepts.isNotEmpty && accepts.every((a) => a.contains('image'));
    final video = accepts.isNotEmpty && accepts.every((a) => a.contains('video'));
    if (image || video) {
      if (!mounted) return const [];
      final capture = await _askCaptureOrAlbum(video: video);
      if (capture == null || !mounted) return const [];
      if (capture) {
        final allowed = await requestCapturePermissions();
        if (!allowed) {
          if (mounted) {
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
  Future<bool?> _askCaptureOrAlbum({required bool video}) async {
    bool? picked;
    final done = Completer<void>();
    TActionSheet.showList<bool>(
      context,
      subtitle: video ? '上传视频' : '上传图片',
      cancelText: '取消',
      items: [
        TActionSheetItem(value: true, label: video ? '录像' : '拍照'),
        const TActionSheetItem(value: false, label: '相册'),
      ],
      onSelected: (item) => picked = item.value,
      onClosed: () {
        if (!done.isCompleted) done.complete();
      },
    );
    await done.future;
    dismissSoftKeyboard();
    return picked;
  }

  void _onBridge(JavaScriptMessage message) {
    Map<String, dynamic> event;
    try {
      event = (jsonDecode(message.message) as Map).cast<String, dynamic>();
    } catch (_) {
      return;
    }
    switch (event['type']) {
      case 'ready':
        _bootstrap();
      case 'loaded':
        // 入口已传 sheetName（检查交证/整改交证等）时，不被共用模板名覆盖
        if (widget.sheetName.trim().isNotEmpty) return;
        final name = event['name']?.toString() ?? '';
        if (name.isNotEmpty && mounted) setState(() => _title = name);
      case 'score':
        if (!mounted) return;
        final raw = event['score'];
        final parsed = raw is num ? raw : num.tryParse('${raw ?? ''}');
        setState(() {
          _score = parsed;
          _showScore = parsed != null && (event['hasScores'] == true || parsed != 0);
        });
      case 'saved':
        if (!mounted) return;
        setState(() => _saving = false);
        final submit = event['action'] == 'submit';
        final okMsg = submit
            ? (widget.evidenceComplete
                ? '已完成'
                : (widget.fromTask ? '已归档并完成任务' : '已归档'))
            : '已暂存草稿';
        TToast.showSuccess(okMsg, context: context);
        _leave();
      case 'error':
        if (!mounted) return;
        setState(() => _saving = false);
        final text = event['message']?.toString() ?? '文书出错';
        if (_looksLikeAuthError(text)) {
          _recoverAuthThenRetry(text);
        } else {
          TToast.showText(text, context: context);
        }
    }
  }

  bool _looksLikeAuthError(String text) {
    final t = text.toLowerCase();
    return t.contains('401') ||
        text.contains('未登录') ||
        text.contains('登录已过期') ||
        text.contains('令牌') ||
        text.contains('token');
  }

  Future<void> _recoverAuthThenRetry(String _) async {
    final ok = await ref.read(sessionProvider.notifier).refreshTokens();
    if (!mounted) return;
    if (!ok) {
      await ref.read(sessionProvider.notifier).forceLogout('登录已过期，请重新登录');
      return;
    }
    final token = ref.read(sessionProvider)?.accessToken ?? '';
    if (token.isEmpty || _payload == null) {
      await ref.read(sessionProvider.notifier).forceLogout('登录已过期，请重新登录');
      return;
    }
    SheetEmbedServer.instance.setAccessToken(token);
    if (!mounted) return;
    TToast.showText('登录已刷新，请再试一次保存', context: context);
  }

  Future<void> _bootstrap() async {
    if (_bootstrapped || _payload == null || _web == null) return;
    _bootstrapped = true;
    final json = jsonEncode(_payload);
    try {
      await _web!.runJavaScript('window.sheetEmbed.bootstrap($json)');
    } catch (e) {
      _bootstrapped = false;
      if (mounted) {
        TToast.showText('打开文书失败：$e', context: context);
      }
    }
  }

  Future<void> _call(String method) async {
    final web = _web;
    if (web == null || _saving) return;
    final token = ref.read(sessionProvider)?.accessToken ?? '';
    if (token.isNotEmpty) {
      SheetEmbedServer.instance.setAccessToken(token);
    }
    setState(() => _saving = true);
    try {
      await web.runJavaScript('window.sheetEmbed.$method()');
    } catch (e) {
      if (mounted) {
        setState(() => _saving = false);
        TToast.showText('$e', context: context);
      }
    }
  }

  void _leave() {
    if (_leaving || !mounted) return;
    _leaving = true;
    context.pop(true);
  }
}

String _formatScore(num n) {
  if (n == n.roundToDouble()) return n.toInt().toString();
  return n.toString();
}

class _Message extends StatelessWidget {
  const _Message({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(24),
        child: Text(text, textAlign: TextAlign.center),
      ),
    );
  }
}
