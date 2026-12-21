import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/api/api_types.dart';
import 'package:mobile_nursing/core/models/auth_models.dart';
import 'package:mobile_nursing/core/realtime/realtime_connection_id.dart';
import 'package:mobile_nursing/core/storage/secure_store.dart';
import 'package:mobile_nursing/core/auth/session_provider.dart';

final dioProvider = Provider<Dio>((ref) {
  final apiBase = ref.watch(apiBaseProvider);
  final dio = Dio(
    BaseOptions(
      baseUrl: '$apiBase/api',
      connectTimeout: const Duration(seconds: 15),
      receiveTimeout: const Duration(seconds: 30),
      headers: {
        'Content-Type': 'application/json',
        ...appChannelHeaders(),
        realtimeConnectionHeader: realtimeConnectionId(),
      },
    ),
  );

  dio.interceptors.add(
    InterceptorsWrapper(
      onRequest: (options, handler) async {
        options.headers[realtimeConnectionHeader] = realtimeConnectionId();
        final skipAuth = options.extra['auth'] == false;
        if (!skipAuth) {
          final token = ref.read(sessionProvider)?.accessToken;
          if (token != null && token.isNotEmpty) {
            options.headers['Authorization'] = 'Bearer $token';
          }
        }
        handler.next(options);
      },
      onError: (err, handler) async {
        final req = err.requestOptions;
        final skipAuth = req.extra['auth'] == false;
        if (!skipAuth && err.response?.statusCode == 401 && req.extra['retried'] != true) {
          final hadSession = ref.read(sessionProvider) != null;
          final ok = await ref.read(sessionProvider.notifier).refreshTokens();
          if (ok) {
            final token = ref.read(sessionProvider)?.accessToken;
            final opts = req.copyWith(
              extra: Map<String, dynamic>.from(req.extra)..['retried'] = true,
              headers: Map<String, dynamic>.from(req.headers)
                ..['Authorization'] = 'Bearer $token',
            );
            try {
              final res = await dio.fetch(opts);
              return handler.resolve(res);
            } catch (_) {
              // 刷新成功但重试仍失败：同样踢出，避免停在业务页
              final reason = _authGoneReason(err, hadSession: true);
              await ref.read(sessionProvider.notifier).forceLogout(reason);
              return handler.next(
                DioException(
                  requestOptions: req,
                  response: err.response,
                  type: err.type,
                  error: ApiException(reason, code: 401, status: 401, suppressToast: true),
                ),
              );
            }
          }
          final reason = _authGoneReason(err, hadSession: hadSession);
          await ref.read(sessionProvider.notifier).forceLogout(reason);
          return handler.next(
            DioException(
              requestOptions: req,
              response: err.response,
              type: err.type,
              error: ApiException(reason, code: 401, status: 401, suppressToast: true),
            ),
          );
        }
        handler.next(err);
      },
    ),
  );

  return dio;
});

final apiClientProvider = Provider<ApiClient>((ref) => ApiClient(ref.watch(dioProvider)));

class ApiClient {
  ApiClient(this._dio);

  final Dio _dio;

  Future<T> get<T>(
    String path, {
    Map<String, dynamic>? query,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) {
    return _request('GET', path, query: query, auth: auth, parse: parse);
  }

  Future<T> post<T>(
    String path, {
    Object? body,
    Map<String, dynamic>? headers,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) {
    return _request('POST', path, body: body, headers: headers, auth: auth, parse: parse);
  }

  Future<T> put<T>(
    String path, {
    Object? body,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) {
    return _request('PUT', path, body: body, auth: auth, parse: parse);
  }

  Future<T> patch<T>(
    String path, {
    Object? body,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) {
    return _request('PATCH', path, body: body, auth: auth, parse: parse);
  }

  Future<T> delete<T>(
    String path, {
    Object? body,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) {
    return _request('DELETE', path, body: body, auth: auth, parse: parse);
  }

  /// multipart 上传（让 Dio 自动带 boundary，勿手工锁死 Content-Type）。
  Future<T> upload<T>(
    String path, {
    required FormData formData,
    Map<String, dynamic>? query,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) async {
    try {
      final res = await _dio.post<dynamic>(
        path,
        data: formData,
        queryParameters: query,
        options: Options(
          extra: {'auth': auth},
          contentType: Headers.multipartFormDataContentType,
        ),
      );
      return await _unwrap(res.data, parse);
    } on DioException catch (e) {
      throw _mapDio(e);
    }
  }

  Future<T> _request<T>(
    String method,
    String path, {
    Object? body,
    Map<String, dynamic>? query,
    Map<String, dynamic>? headers,
    bool auth = true,
    T Function(dynamic data)? parse,
  }) async {
    try {
      final res = await _dio.request<dynamic>(
        path,
        data: body,
        queryParameters: query,
        options: Options(method: method, headers: headers, extra: {'auth': auth}),
      );
      return await _unwrap(res.data, parse);
    } on DioException catch (e) {
      throw _mapDio(e);
    }
  }

  T _unwrap<T>(dynamic raw, T Function(dynamic data)? parse) {
    if (raw is! Map) {
      throw ApiException('服务器返回内容异常，请稍后重试');
    }
    final map = Map<String, dynamic>.from(raw);
    final code = (map['code'] as num?)?.toInt() ?? -1;
    final message = (map['message'] ?? '请求失败').toString();
    if (code != 1) {
      throw ApiException(message, code: code);
    }
    final data = map['data'];
    if (parse != null) return parse(data);
    return data as T;
  }

  ApiException _mapDio(DioException e) {
    if (e.error is ApiException) return e.error as ApiException;
    final status = e.response?.statusCode ?? 0;
    final data = e.response?.data;
    if (data is Map && data['message'] != null) {
      return ApiException(
        data['message'].toString(),
        code: (data['code'] as num?)?.toInt() ?? status,
        status: status,
        suppressToast: status == 401,
      );
    }
    if (status == 401) {
      return ApiException('登录已过期，请重新登录', code: 401, status: 401, suppressToast: true);
    }
    switch (e.type) {
      case DioExceptionType.connectionTimeout:
      case DioExceptionType.sendTimeout:
        return ApiException('网络连接超时，请检查手机网络后重试');
      case DioExceptionType.receiveTimeout:
        return ApiException('服务器响应较慢，请稍后重试');
      case DioExceptionType.connectionError:
        return ApiException('连不上护理服务，请检查手机网络；仍不行可长按登录按钮核对服务器地址');
      default:
        break;
    }
    if (status >= 500) {
      return ApiException('服务暂时不可用，请稍后重试', status: status);
    }
    if (status > 0) {
      return ApiException('请求未成功，请稍后重试', status: status);
    }
    return ApiException('网络异常，请稍后重试', status: status);
  }
}

String _authGoneReason(DioException err, {required bool hadSession}) {
  final data = err.response?.data;
  if (data is Map && data['message'] != null) {
    final msg = data['message'].toString().trim();
    if (msg.isNotEmpty) return msg;
  }
  return hadSession ? '登录已过期，请重新登录' : '未登录，请先登录';
}

/// 登录前拉公钥（不走 ApiClient 解析循环时可用）。
Future<Map<String, dynamic>> fetchPasswordKey(Dio dio) async {
  final res = await dio.get<dynamic>('/auth/password-key', options: Options(extra: {'auth': false}));
  final raw = res.data;
  if (raw is! Map) throw ApiException('获取加密公钥失败');
  final map = Map<String, dynamic>.from(raw);
  if ((map['code'] as num?)?.toInt() != 1 || map['data'] is! Map) {
    throw ApiException((map['message'] ?? '获取加密公钥失败').toString());
  }
  return Map<String, dynamic>.from(map['data'] as Map);
}

Future<void> persistSession(AuthSession session) async {
  await SecureStore.write(SecureStore.accessToken, session.accessToken);
  await SecureStore.write(SecureStore.refreshToken, session.refreshToken);
  await SecureStore.write(SecureStore.sessionJson, jsonEncode(session.toJson()));
}
