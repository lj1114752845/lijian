import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/assess/sheet_embed_server.dart';
import 'package:mobile_nursing/features/assess/sheet_page_args.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

class SheetUiState {
  const SheetUiState({
    this.opening = false,
    this.webReady = false,
    this.bootstrapped = false,
    this.changed = false,
    this.saving = false,
    this.leaving = false,
    this.title,
    this.error,
    this.showScore = false,
    this.score,
    this.patientId,
    this.visitId,
  });

  final bool opening;
  final bool webReady;
  final bool bootstrapped;
  final bool changed;
  final bool saving;
  final bool leaving;
  final String? title;
  final String? error;
  final bool showScore;
  final num? score;
  final String? patientId;
  final String? visitId;

  SheetUiState copyWith({
    bool? opening,
    bool? webReady,
    bool? bootstrapped,
    bool? changed,
    bool? saving,
    bool? leaving,
    String? title,
    String? error,
    bool? showScore,
    num? score,
    String? patientId,
    String? visitId,
    bool clearError = false,
  }) => SheetUiState(
    opening: opening ?? this.opening,
    webReady: webReady ?? this.webReady,
    bootstrapped: bootstrapped ?? this.bootstrapped,
    changed: changed ?? this.changed,
    saving: saving ?? this.saving,
    leaving: leaving ?? this.leaving,
    title: title ?? this.title,
    error: clearError ? null : (error ?? this.error),
    showScore: showScore ?? this.showScore,
    score: score ?? this.score,
    patientId: patientId ?? this.patientId,
    visitId: visitId ?? this.visitId,
  );
}

class SheetSavedFeedback {
  const SheetSavedFeedback({
    required this.message,
    required this.submit,
    this.measurePrompt,
    this.recordId = '',
  });

  final String message;
  final bool submit;
  final CareMeasurePrompt? measurePrompt;
  final String recordId;

  bool get shouldOpenMeasurePrompt =>
      submit && measurePrompt?.items.isNotEmpty == true;
}

enum SheetAuthRecovery { refreshed, loggedOut }

class SheetErrorFeedback {
  const SheetErrorFeedback({required this.message, required this.authExpired});

  final String message;
  final bool authExpired;
}

final sheetViewModelProvider = StateNotifierProvider.autoDispose
    .family<SheetViewModel, SheetUiState, SheetPageArgs>(SheetViewModel.new);

/// 文书业务编排：参数/令牌、保存、鉴权恢复、评分与退出结果。
/// WebView 控制器和路由仍由 View 持有，令牌永不写入 WebView payload。
class SheetViewModel extends StateNotifier<SheetUiState> {
  SheetViewModel(this.ref, this.args) : super(const SheetUiState()) {
    ref.onDispose(() => _disposed = true);
  }

  final Ref ref;
  final SheetPageArgs args;
  bool _disposed = false;
  bool _bootstrapped = false;
  Map<String, dynamic>? _payload;

  bool get readOnly => args.mode == 'view';
  bool get evidenceComplete => args.sheetConfig != null;
  bool get fromTask => (args.nurseTaskId ?? '').trim().isNotEmpty;
  bool get wardOnlyComplete =>
      args.checkIssueId != null ||
      (args.adverseActionId != null && args.sheetConfig != null) ||
      (args.submitKind ?? '').trim().startsWith('check-') ||
      (args.submitKind ?? '').trim() == 'qc-risk-evidence';
  bool get hideDraft => fromTask || args.archiveOnly || wardOnlyComplete;
  bool get exitResult => state.changed;

  Map<String, dynamic>? get preparedPayload => _payload;

  SheetUiState get currentState => state;

  String get resolvedSubmitKind {
    final explicit = (args.submitKind ?? '').trim();
    if (explicit.isNotEmpty) return explicit;
    if (args.checkIssueId != null) {
      return args.sheetConfig != null ? 'check-evidence' : 'check-sheet';
    }
    if (evidenceComplete) return 'adverse-evidence';
    return '';
  }

  void _set(SheetUiState next) {
    if (!_disposed) state = next;
  }

  void syncAccessToken() {
    final token = ref.read(sessionProvider)?.accessToken ?? '';
    if (token.isNotEmpty) SheetEmbedServer.instance.setAccessToken(token);
  }

  /// 返回本地文书服务 origin；失败时状态带错误，由 View 渲染 TEmpty。
  Future<String?> prepare(
    BedPatient? patient, {
    AuthSession? Function()? readSession,
    Future<String> Function(String apiBase)? serverOrigin,
  }) async {
    if (state.webReady || state.opening || state.error != null) return null;
    _set(state.copyWith(opening: true, clearError: true));
    try {
      final session = (readSession ?? () => ref.read(sessionProvider))();
      final token = session?.accessToken ?? '';
      if (token.isEmpty) throw StateError('未登录');
      final apiBase = ref.read(apiBaseProvider);
      final api = Uri.tryParse(apiBase);
      if (api == null || api.host.isEmpty) {
        throw StateError('服务器地址无效，请长按登录按钮进入服务器设置');
      }
      SheetEmbedServer.instance.setAccessToken(token);
      final user = session!.user;
      final kind = resolvedSubmitKind;
      final actionId = args.checkIssueId ?? args.adverseActionId;
      final Map<String, dynamic> externalParams;
      if (patient == null) {
        externalParams = sheetExternalParams(args.cureNo, args.extraParams);
      } else {
        externalParams = sheetPatientParams(
          patient,
          user.empNo,
          user.name,
          _wardName(patient),
        );
        mergeSheetTaskParams(externalParams, args.extraParams);
        mergeSheetExtraParams(externalParams, args.extraParams);
      }
      _payload = {
        // 令牌仅由 SheetEmbedServer 代理注入，不进入 WebView JS。
        'accessToken': '',
        'sheetCode': args.sheetCode,
        'recordId': args.recordId,
        'mode': readOnly ? 'disabled' : 'edit',
        'patientId': patient?.patientId ?? '',
        'visitId': patient?.id,
        'operator': {'code': user.empNo, 'name': user.name},
        'externalParams': externalParams,
        if ((args.nurseTaskId ?? '').trim().isNotEmpty)
          'nurseTaskId': args.nurseTaskId,
        if ((args.bloodBagId ?? '').trim().isNotEmpty)
          'bloodBagId': args.bloodBagId,
        if ((args.bloodAction ?? '').trim().isNotEmpty)
          'bloodAction': args.bloodAction,
        if (args.bloodProofs != null) 'bloodProofs': args.bloodProofs,
        if (args.sheetConfig != null) 'sheetConfig': args.sheetConfig,
        if (args.initialRecord != null) 'initialRecord': args.initialRecord,
        if (kind.isNotEmpty) 'submitKind': kind,
        'actionId': ?actionId,
        if ((args.evidenceKey ?? '').trim().isNotEmpty)
          'evidenceKey': args.evidenceKey,
        if ((args.wardCode ?? '').trim().isNotEmpty) 'wardCode': args.wardCode,
        if (args.sheetName.trim().isNotEmpty)
          'pageTitle': args.sheetName.trim(),
        if (args.proofs != null && args.proofs!.isNotEmpty)
          'proofs': args.proofs,
      };
      _set(state.copyWith(patientId: patient?.patientId, visitId: patient?.id));
      return await (serverOrigin ?? SheetEmbedServer.instance.origin)(apiBase);
    } catch (e) {
      _set(state.copyWith(error: '文书页启动失败：$e'));
      return null;
    } finally {
      _set(state.copyWith(opening: false));
    }
  }

  String _wardName(BedPatient patient) {
    final wards = ref.read(wardsProvider).asData?.value;
    if (wards != null) {
      for (final ward in wards) {
        if (ward.id == patient.wardId || ward.code == patient.wardId) {
          return ward.name;
        }
      }
      final working = ref.read(workingWardProvider);
      for (final ward in wards) {
        if (ward.code == working || ward.id == working) return ward.name;
      }
    }
    return patient.wardId;
  }

  void markWebReady() => _set(state.copyWith(webReady: true));

  void failWeb(String message) =>
      _set(state.copyWith(error: '文书页打不开。\n$message'));

  void onLoaded(Map<String, dynamic> event) {
    if (args.sheetName.trim().isNotEmpty) return;
    final name = event['name']?.toString() ?? '';
    if (name.isNotEmpty) _set(state.copyWith(title: name));
  }

  void onScore(Map<String, dynamic> event) {
    final raw = event['score'];
    final parsed = raw is num ? raw : num.tryParse('${raw ?? ''}');
    _set(
      state.copyWith(
        score: parsed,
        showScore:
            parsed != null && (event['hasScores'] == true || parsed != 0),
      ),
    );
  }

  SheetSavedFeedback onSaved(Map<String, dynamic> event) {
    final submit = event['action'] == 'submit';
    _set(state.copyWith(saving: false, changed: true));
    final partial = event['message']?.toString().trim();
    final message = submit
        ? ((partial != null && partial.isNotEmpty)
              ? partial
              : (evidenceComplete ? '已完成' : (fromTask ? '已归档并完成任务' : '已归档')))
        : '已暂存草稿';
    final canPrompt =
        submit && !fromTask && !evidenceComplete && !wardOnlyComplete;
    return SheetSavedFeedback(
      message: message,
      submit: submit,
      recordId: '${event['id'] ?? ''}'.trim(),
      measurePrompt: canPrompt
          ? _parseMeasurePrompt(event['measurePrompt'])
          : null,
    );
  }

  CareMeasurePrompt? _parseMeasurePrompt(Object? raw) {
    if (raw is! Map) return null;
    try {
      return CareMeasurePrompt.fromJson(raw.cast<String, dynamic>());
    } catch (_) {
      return null;
    }
  }

  SheetErrorFeedback handleError(Map<String, dynamic> event) {
    _set(state.copyWith(saving: false));
    final message = event['message']?.toString() ?? '文书出错';
    return SheetErrorFeedback(
      message: message,
      authExpired: looksLikeAuthError(message),
    );
  }

  static bool looksLikeAuthError(String text) {
    final lower = text.toLowerCase();
    return lower.contains('401') ||
        text.contains('未登录') ||
        text.contains('登录已过期') ||
        text.contains('令牌') ||
        lower.contains('token');
  }

  Future<SheetAuthRecovery> recoverAuth({
    Future<bool> Function()? refresh,
    Future<void> Function(String reason)? logout,
    String? Function()? readToken,
  }) async {
    final ok =
        await (refresh ?? ref.read(sessionProvider.notifier).refreshTokens)();
    if (_disposed) return SheetAuthRecovery.loggedOut;
    if (!ok) {
      await (logout ?? ref.read(sessionProvider.notifier).forceLogout)(
        '登录已过期，请重新登录',
      );
      return SheetAuthRecovery.loggedOut;
    }
    final token =
        (readToken ?? () => ref.read(sessionProvider)?.accessToken ?? '')() ??
        '';
    if (token.isEmpty || _payload == null) {
      await (logout ?? ref.read(sessionProvider.notifier).forceLogout)(
        '登录已过期，请重新登录',
      );
      return SheetAuthRecovery.loggedOut;
    }
    SheetEmbedServer.instance.setAccessToken(token);
    return SheetAuthRecovery.refreshed;
  }

  Future<void> bootstrap(
    Future<void> Function(String script) runJavaScript,
  ) async {
    if (_bootstrapped || _payload == null || !state.webReady) return;
    _bootstrapped = true;
    _set(state.copyWith(bootstrapped: true));
    try {
      await runJavaScript(
        'window.sheetEmbed.bootstrap(${jsonEncode(_payload)})',
      );
    } catch (e) {
      _bootstrapped = false;
      _set(state.copyWith(bootstrapped: false));
      throw StateError('打开文书失败：$e');
    }
  }

  Future<String?> call(
    String method,
    Future<void> Function(String script) runJavaScript,
  ) async {
    if (!state.webReady || state.saving) return null;
    syncAccessToken();
    _set(state.copyWith(saving: true));
    try {
      await runJavaScript('window.sheetEmbed.$method()');
      return null;
    } catch (e) {
      _set(state.copyWith(saving: false));
      return '$e';
    }
  }

  void retry() {
    _bootstrapped = false;
    _payload = null;
    _set(
      state.copyWith(webReady: false, bootstrapped: false, clearError: true),
    );
  }

  void markLeaving() => _set(state.copyWith(leaving: true));
}
