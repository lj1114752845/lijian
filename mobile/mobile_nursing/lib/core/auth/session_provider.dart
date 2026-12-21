import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_client.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/auth/login_crypto.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/storage/prefs.dart';
import 'package:mobile_nursing/core/storage/secure_store.dart';

/// 跳转登录页时展示的原因（如「登录已过期」）；展示后由登录页清空。
final logoutReasonProvider = StateProvider<String?>((ref) => null);

class SessionNotifier extends StateNotifier<AuthSession?> {
  SessionNotifier(this._ref) : super(null) {
    _restore();
  }

  final Ref _ref;
  bool _ready = false;
  bool get ready => _ready;

  /// 与 PC 一致：并发 401 只发一次 refresh，避免旧 refresh 被轮换后二次刷新失败踢人。
  Future<bool>? _refreshInFlight;

  Future<void> _restore() async {
    try {
      // 一次性清掉历史上明文记住的密码键（已停用）
      await SecureStore.delete('remembered_password');
      final raw = await SecureStore.read(SecureStore.sessionJson);
      if (raw != null && raw.isNotEmpty) {
        state = AuthSession.fromJson(jsonDecode(raw) as Map<String, dynamic>);
        await _ensureSessionStillValid();
      }
    } catch (_) {
      state = null;
    } finally {
      _ready = true;
      _ref.read(sessionReadyProvider.notifier).state = true;
    }
  }

  /// 冷启动校验：本地有会话则打 /auth/me；401 由拦截器 forceLogout。
  Future<void> _ensureSessionStillValid() async {
    if (state == null) return;
    try {
      await refreshCurrentUser();
    } on ApiException catch (e) {
      if (e.isUnauthorized || state == null) return;
      // 非鉴权错误（网络等）保留本地会话，进入后再由业务请求处理
    } catch (_) {
      // 保留本地会话
    }
  }

  Future<void> signIn(
    String empNo,
    String password, {
    required bool remember,
    required String captchaId,
    required String captchaCode,
  }) async {
    final dio = _ref.read(dioProvider);
    final key = await fetchPasswordKey(dio);
    final publicKey = (key['publicKey'] ?? '').toString();
    if (publicKey.isEmpty) throw ApiException('获取加密公钥失败');
    final encrypted = encryptLoginPassword(password, publicKey);
    final api = _ref.read(apiClientProvider);
    final session = await api.post<AuthSession>(
      '/auth/login',
      body: {
        'empNo': empNo.trim(),
        'password': encrypted,
        'captchaId': captchaId,
        'captchaCode': captchaCode,
      },
      headers: {'X-Client-Time': DateTime.now().toUtc().millisecondsSinceEpoch.toString()},
      auth: false,
      parse: (d) => AuthSession.fromJson((d as Map).cast<String, dynamic>()),
    );
    _ref.read(logoutReasonProvider.notifier).state = null;
    state = session;
    await persistSession(session);
    await AppPrefs.instance.setBool(AppPrefs.rememberFlagKey, remember);
    if (remember) {
      await SecureStore.write(SecureStore.rememberedEmpNo, empNo.trim());
    } else {
      await SecureStore.write(SecureStore.rememberedEmpNo, null);
    }
  }

  Future<bool> refreshTokens() {
    return _refreshInFlight ??= _doRefresh().whenComplete(() {
      _refreshInFlight = null;
    });
  }

  Future<bool> _doRefresh() async {
    final current = state;
    final refresh = current?.refreshToken ?? await SecureStore.read(SecureStore.refreshToken);
    if (refresh == null || refresh.isEmpty) return false;
    try {
      final plain = Dio(
        BaseOptions(
          baseUrl: _ref.read(dioProvider).options.baseUrl,
          // M3：refresh 必须设超时，否则半开网络下挂死全部 401 重试链路
          connectTimeout: const Duration(seconds: 15),
          receiveTimeout: const Duration(seconds: 30),
          headers: {
            'Content-Type': 'application/json',
            // 渠道头唯一来源 appChannelHeaders；缺此头服务端按 Cookie 端处理会掏空 JSON Token
            ...appChannelHeaders(),
          },
        ),
      );
      final res = await plain.post<dynamic>(
        '/auth/refresh',
        data: {'refreshToken': refresh},
      );
      final raw = res.data;
      if (raw is! Map || (raw['code'] as num?)?.toInt() != 1 || raw['data'] is! Map) {
        return false;
      }
      final session = AuthSession.fromJson(Map<String, dynamic>.from(raw['data'] as Map));
      state = session;
      await persistSession(session);
      return true;
    } catch (_) {
      return false;
    }
  }

  Future<void> signOut() async {
    final refresh = state?.refreshToken;
    try {
      if (refresh != null) {
        await _ref.read(apiClientProvider).post<dynamic>(
              '/auth/logout',
              body: {'refreshToken': refresh},
            );
      }
    } catch (_) {
      // 登出失败仍清本地
    }
    _ref.read(logoutReasonProvider.notifier).state = null;
    await clearLocal();
  }

  /// 鉴权失效踢出：清会话并记下原因，供路由进登录页后 toast。
  Future<void> forceLogout(String reason) async {
    final msg = reason.trim().isEmpty ? '登录已过期，请重新登录' : reason.trim();
    _ref.read(logoutReasonProvider.notifier).state = msg;
    await clearLocal();
  }

  Future<void> clearLocal() async {
    state = null;
    await SecureStore.clearSession();
  }

  Future<void> patchUser(CurrentUser user) async {
    final current = state;
    if (current == null) return;
    final next = AuthSession(
      accessToken: current.accessToken,
      refreshToken: current.refreshToken,
      tokenType: current.tokenType,
      expiresIn: current.expiresIn,
      user: user,
    );
    state = next;
    await persistSession(next);
  }

  Future<CurrentUser> refreshCurrentUser() async {
    final api = _ref.read(apiClientProvider);
    final user = await api.get<CurrentUser>(
      '/auth/me',
      parse: (d) => CurrentUser.fromJson((d as Map).cast<String, dynamic>()),
    );
    await patchUser(user);
    return user;
  }
}

final sessionProvider = StateNotifierProvider<SessionNotifier, AuthSession?>((ref) {
  return SessionNotifier(ref);
});

final sessionReadyProvider = StateProvider<bool>((ref) => false);

final currentUserProvider = Provider<CurrentUser?>((ref) => ref.watch(sessionProvider)?.user);
