import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_nursing/core/api/voice_asr.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/assess/measure_prompt_sheet.dart';
import 'package:mobile_nursing/features/assess/sheet_file_picker.dart';
import 'package:mobile_nursing/features/assess/sheet_page_args.dart';
import 'package:mobile_nursing/features/assess/sheet_view_model.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';
import 'package:nursing_voice/nursing_voice.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';
import 'package:webview_flutter/webview_flutter.dart';

export 'package:mobile_nursing/features/assess/sheet_page_args.dart';

/// 独立文书页：WebView 加载包内的 sheet-embed，病人参数与令牌由本页注入。
class SheetPage extends ConsumerStatefulWidget {
  const SheetPage({
    super.key,
    required this.sheetCode,
    required this.sheetName,
    required this.cureNo,
    this.recordId,
    this.mode = 'new',
    this.nurseTaskId,
    this.bloodBagId,
    this.bloodAction,
    this.bloodProofs,
    this.extraParams,
    this.archiveOnly = false,
    this.sheetConfig,
    this.initialRecord,
    this.adverseActionId,
    this.checkIssueId,
    this.evidenceKey,
    this.submitKind,
    this.wardCode,
    this.proofs,
  });

  final String sheetCode;
  final String sheetName;
  final String cureNo;
  final String? recordId;
  final String mode;
  final String? nurseTaskId;
  final String? bloodBagId;
  final String? bloodAction;
  final List<Map<String, String>>? bloodProofs;
  final Map<String, dynamic>? extraParams;
  final bool archiveOnly;
  final Map<String, dynamic>? sheetConfig;
  final Map<String, dynamic>? initialRecord;
  final int? adverseActionId;
  final int? checkIssueId;
  final String? evidenceKey;
  final String? submitKind;
  final String? wardCode;
  final List<Map<String, String>>? proofs;

  @override
  ConsumerState<SheetPage> createState() => _SheetPageState();
}

class _SheetPageState extends ConsumerState<SheetPage> {
  late final SheetPageArgs _args;
  WebViewController? _web;
  bool _mounting = false;
  int _webGeneration = 0;
  bool _voiceApplying = false;
  Completer<void>? _voiceApplyCompleter;

  @override
  void initState() {
    super.initState();
    _args = SheetPageArgs(
      sheetCode: widget.sheetCode,
      sheetName: widget.sheetName,
      cureNo: widget.cureNo,
      accessPermission: 'sheet:page',
      recordId: widget.recordId,
      mode: widget.mode,
      nurseTaskId: widget.nurseTaskId,
      bloodBagId: widget.bloodBagId,
      bloodAction: widget.bloodAction,
      bloodProofs: widget.bloodProofs,
      extraParams: widget.extraParams,
      archiveOnly: widget.archiveOnly,
      sheetConfig: widget.sheetConfig,
      initialRecord: widget.initialRecord,
      adverseActionId: widget.adverseActionId,
      checkIssueId: widget.checkIssueId,
      evidenceKey: widget.evidenceKey,
      submitKind: widget.submitKind,
      wardCode: widget.wardCode,
      proofs: widget.proofs,
    );
  }

  SheetViewModel get _viewModel =>
      ref.read(sheetViewModelProvider(_args).notifier);

  @override
  void dispose() {
    _webGeneration++;
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final viewModel = _viewModel;
    final sheetState = ref.watch(sheetViewModelProvider(_args));
    final patientProvider = patientByCureNoProvider(_args.cureNo);
    final patientAsync = viewModel.wardOnlyComplete
        ? const AsyncValue<BedPatient?>.data(null)
        : ref.watch(patientProvider);
    final title = (sheetState.title?.isNotEmpty == true)
        ? sheetState.title!
        : (_args.sheetName.isNotEmpty ? _args.sheetName : _args.sheetCode);
    // 文书头带上床号+姓名，护士可自查「写的是不是这个人」，避免归档串人不可见。
    final bedPatient = patientAsync.asData?.value;
    final header = (bedPatient == null || bedPatient.bedNo.isEmpty)
        ? title
        : '$title · ${bedPatient.bedNo}床 ${bedPatient.name}';

    if (!viewModel.wardOnlyComplete) {
      ref.listen(patientProvider, (_, next) {
        next.whenData((patient) {
          if (patient != null) _open(patient);
        });
      });
    }
    ref.listen(sessionProvider, (_, next) {
      if ((next?.accessToken ?? '').isNotEmpty) viewModel.syncAccessToken();
    });

    if (_web == null && sheetState.error == null && !sheetState.opening) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted) return;
        if (viewModel.wardOnlyComplete) {
          _open(null);
        } else {
          final patient = patientAsync.asData?.value;
          if (patient != null) _open(patient);
        }
      });
    }

    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop || sheetState.leaving) return;
        viewModel.markLeaving();
        context.pop(viewModel.exitResult);
      },
      child: Scaffold(
        appBar: TNavBar(
          centerTitle: false,
          useSafeArea: true,
          useDefaultBack: true,
          onBack: _leave,
          height: 44,
          title: Text(
            header,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w400),
          ),
          // TNavBar 会给 onTap 为空的 customWidget 套 0.4 透明度；
          // 这里合并成一个已启用 action，内部按钮各自处理点击。
          actions: [
            if ((!viewModel.readOnly && _web != null) ||
                (sheetState.showScore && sheetState.score != null))
              TNavBarItem(
                onTap: () {},
                customWidget: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    if (!viewModel.readOnly && _web != null)
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.text,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: sheetState.saving || _voiceApplying
                            ? null
                            : _openVoice,
                        child: const Text('语音'),
                      ),
                    if (sheetState.showScore && sheetState.score != null)
                      Padding(
                        padding: const EdgeInsets.only(right: 10),
                        child: Center(
                          child: Text(
                            '总分 ${_formatScore(sheetState.score!)}',
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w700,
                              color: Theme.of(context).colorScheme.error,
                            ),
                          ),
                        ),
                      ),
                    if (!viewModel.readOnly && _web != null) ...[
                      if (!viewModel.hideDraft)
                        TButton(
                          size: TButtonSize.small,
                          variant: TButtonVariant.text,
                          colorPreset: TButtonColorPreset.primary,
                          onPressed: sheetState.saving || _voiceApplying
                              ? null
                              : () => _call('saveDraft'),
                          child: const Text('草稿'),
                        ),
                      if (!viewModel.hideDraft) const SizedBox(width: 8),
                      TButton(
                        size: TButtonSize.small,
                        variant: TButtonVariant.text,
                        colorPreset: TButtonColorPreset.primary,
                        onPressed: sheetState.saving || _voiceApplying
                            ? null
                            : () => _call('submit'),
                        child: Text(
                          viewModel.evidenceComplete
                              ? '完成'
                              : (viewModel.hideDraft ? '归档' : '保存'),
                        ),
                      ),
                    ],
                  ],
                ),
              ),
          ],
        ),
        body: _body(patientAsync, viewModel),
      ),
    );
  }

  Widget _body(AsyncValue<BedPatient?> patientAsync, SheetViewModel viewModel) {
    final sheetState = ref.watch(sheetViewModelProvider(_args));
    if (sheetState.error != null) {
      return Center(
        child: TEmpty(
          emptyText: sheetState.error!,
          operation: TButton(
            size: TButtonSize.small,
            onPressed: () => _retry(viewModel, patientAsync.asData?.value),
            child: const Text('重试'),
          ),
        ),
      );
    }
    if (_web != null) {
      return WebViewWidget(
        controller: _web!,
        gestureRecognizers: {
          Factory<EagerGestureRecognizer>(() => EagerGestureRecognizer()),
        },
      );
    }
    if (viewModel.wardOnlyComplete) {
      return const Center(child: TLoading(size: 28));
    }
    return patientAsync.when(
      loading: () => const Center(child: TLoading(size: 28)),
      error: (e, _) => Center(child: TEmpty(emptyText: '$e')),
      data: (patient) => patient == null
          ? const Center(child: TEmpty(emptyText: '找不到该病人'))
          : const Center(child: TLoading(size: 28)),
    );
  }

  Future<void> _retry(SheetViewModel viewModel, BedPatient? patient) async {
    _webGeneration++;
    viewModel.retry();
    setState(() => _web = null);
    await _open(patient);
  }

  Future<void> _open(BedPatient? patient) async {
    if (!mounted || _web != null || _mounting) return;
    final viewModel = _viewModel;
    final viewModelState = viewModel.currentState;
    if (viewModelState.opening || viewModelState.error != null) return;
    _mounting = true;
    try {
      final origin = await viewModel.prepare(patient);
      if (!mounted || origin == null) return;
      await _mountWeb(origin);
    } finally {
      _mounting = false;
    }
  }

  Future<void> _mountWeb(String origin) async {
    final viewModel = _viewModel;
    final generation = _webGeneration;
    try {
      final controller = WebViewController()
        ..setJavaScriptMode(JavaScriptMode.unrestricted)
        ..setBackgroundColor(const Color(0xFFFFFFFF))
        ..addJavaScriptChannel(
          'SheetBridge',
          onMessageReceived: (message) {
            if (generation == _webGeneration) _onBridge(message);
          },
        )
        ..setNavigationDelegate(
          NavigationDelegate(
            onWebResourceError: (err) {
              if (generation != _webGeneration ||
                  err.isForMainFrame == false ||
                  !mounted) {
                return;
              }
              viewModel.failWeb(err.description);
            },
          ),
        );
      // Android WebView 默认不响应 <input type=file>，须显式接文件选择。
      await attachAndroidFileChooser(controller, context);
      if (!mounted || generation != _webGeneration) return;
      viewModel.markWebReady();
      await controller.loadRequest(Uri.parse('$origin/'));
      if (mounted && generation == _webGeneration) {
        setState(() => _web = controller);
      }
    } catch (e) {
      if (mounted && generation == _webGeneration) viewModel.failWeb('$e');
    }
  }

  void _onBridge(JavaScriptMessage message) {
    if (!mounted) return;
    Map<String, dynamic> event;
    try {
      event = (jsonDecode(message.message) as Map).cast<String, dynamic>();
    } catch (_) {
      return;
    }
    final viewModel = _viewModel;
    switch (event['type']) {
      case 'ready':
        unawaited(_bootstrap());
      case 'loaded':
        viewModel.onLoaded(event);
      case 'score':
        viewModel.onScore(event);
      case 'voiceApplied':
        _finishVoiceApply();
        final count = event['count'];
        TToast.showSuccess(
          count == null ? '已回填' : '已回填 $count 项',
          context: context,
        );
      case 'voiceError':
        _finishVoiceApply();
        TToast.showText(
          (event['message'] ?? '语音回填失败').toString(),
          context: context,
        );
      case 'saved':
        final feedback = viewModel.onSaved(event);
        TToast.showSuccess(feedback.message, context: context);
        if (feedback.submit) {
          if (feedback.shouldOpenMeasurePrompt) {
            unawaited(_maybeOpenMeasurePrompt(feedback));
          } else {
            _leave();
          }
        }
      case 'error':
        final feedback = viewModel.handleError(event);
        if (feedback.authExpired) {
          unawaited(_recoverAuth());
        } else {
          TToast.showText(feedback.message, context: context);
        }
    }
  }

  void _finishVoiceApply() {
    final completer = _voiceApplyCompleter;
    _voiceApplyCompleter = null;
    if (completer != null && !completer.isCompleted) completer.complete();
    if (mounted && _voiceApplying) setState(() => _voiceApplying = false);
  }

  Future<void> _openVoice() async {
    final web = _web;
    if (web == null) return;
    try {
      final raw = await web.runJavaScriptReturningResult(
        'JSON.stringify(window.sheetEmbed.getVoiceInput())',
      );
      if (!mounted) return;
      final snapshot = _decodeJsJson(raw);
      if (snapshot is! Map) {
        TToast.showText('文书尚未就绪，无法语音录入', context: context);
        return;
      }
      final rawFields = snapshot['fields'];
      final fields = <VoiceField>[];
      if (rawFields is List) {
        for (final rawField in rawFields) {
          if (rawField is! Map) continue;
          final code = (rawField['code'] ?? '').toString().trim();
          final key = (rawField['key'] ?? '').toString().trim();
          if (code.isEmpty || key.isEmpty) continue;
          fields.add(
            VoiceField(
              code: code,
              caption: (rawField['caption'] ?? key).toString(),
              key: key,
              type: (rawField['type'] ?? '') == 'text'
                  ? VoiceFieldType.text
                  : VoiceFieldType.number,
              min: _num(rawField['min']),
              max: _num(rawField['max']),
            ),
          );
        }
      }
      if (fields.isEmpty) {
        TToast.showText('当前文书没有可语音录入的项', context: context);
        return;
      }
      final values = <String, String>{};
      final rawValues = snapshot['currentValues'];
      if (rawValues is Map) {
        rawValues.forEach((key, value) {
          final v = value?.toString().trim() ?? '';
          if (v.isNotEmpty) values[key.toString()] = v;
        });
      }
      if (!mounted) return;
      final rows = await showVoiceInputSheet(
        context,
        fields: fields,
        currentValues: values,
        transcriber: ref.read(voiceTranscriberProvider),
        title: _args.sheetName.isNotEmpty ? _args.sheetName : _args.sheetCode,
      );
      if (rows == null || rows.isEmpty || !mounted) return;
      final payload = [
        for (final row in rows) {'code': row.code, 'value': row.value},
      ];
      final completer = Completer<void>();
      _voiceApplyCompleter = completer;
      setState(() => _voiceApplying = true);
      try {
        await web.runJavaScript(
          'window.sheetEmbed.applyVoiceValues(${jsonEncode(payload)})',
        );
        await completer.future.timeout(const Duration(seconds: 5));
      } on TimeoutException {
        if (mounted) {
          TToast.showText('语音回填超时，请确认字段后再保存', context: context);
        }
      } finally {
        if (_voiceApplyCompleter == completer) _voiceApplyCompleter = null;
        if (mounted) setState(() => _voiceApplying = false);
      }
    } catch (e) {
      if (mounted) TToast.showText('$e', context: context);
    }
  }

  Object? _decodeJsJson(Object? raw) {
    if (raw is Map || raw is List) return raw;
    if (raw is! String) return null;
    var text = raw.trim();
    if (text.isEmpty) return null;
    try {
      final unwrapped = jsonDecode(text);
      if (unwrapped is String) text = unwrapped;
      return jsonDecode(text);
    } catch (_) {
      return null;
    }
  }

  num? _num(Object? raw) {
    if (raw is num) return raw;
    return num.tryParse('${raw ?? ''}');
  }

  Future<void> _recoverAuth() async {
    final result = await _viewModel.recoverAuth();
    if (!mounted || result != SheetAuthRecovery.refreshed) return;
    TToast.showText('登录已刷新，请再试一次保存', context: context);
  }

  Future<void> _bootstrap() async {
    final web = _web;
    if (web == null) return;
    try {
      await _viewModel.bootstrap(web.runJavaScript);
    } catch (e) {
      _viewModel.failWeb('$e');
    }
  }

  Future<void> _call(String method) async {
    final web = _web;
    if (web == null) return;
    final error = await _viewModel.call(method, web.runJavaScript);
    if (mounted && error != null) TToast.showText(error, context: context);
  }

  Future<void> _maybeOpenMeasurePrompt(SheetSavedFeedback feedback) async {
    final prompt = feedback.measurePrompt;
    final sheetState = ref.read(sheetViewModelProvider(_args));
    final patientId = (sheetState.patientId ?? '').trim();
    if (prompt != null &&
        prompt.items.isNotEmpty &&
        patientId.isNotEmpty &&
        feedback.recordId.isNotEmpty &&
        mounted) {
      await openMeasurePromptSheet(
        context,
        prompt: prompt,
        patientId: patientId,
        cureNo: _args.cureNo,
        visitId: sheetState.visitId,
        sourceRecordId: feedback.recordId,
        sourceSheetCode: _args.sheetCode,
      );
    }
    if (mounted) _leave();
  }

  void _leave() {
    if (_viewModel.currentState.leaving || !mounted) return;
    _viewModel.markLeaving();
    context.pop(true);
  }
}

String _formatScore(num n) {
  if (n == n.roundToDouble()) return n.toInt().toString();
  return n.toString();
}
