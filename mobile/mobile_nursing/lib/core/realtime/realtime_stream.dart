import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_nursing/core/realtime/realtime_connection_id.dart';
import 'package:mobile_nursing/core/realtime/realtime_event.dart';

typedef RealtimeEventHandler = void Function(RealtimeEvent event);

/// fetch + Bearer 订阅病区 SSE（与 PC connectRealtimeStream 同协议）。
class RealtimeStreamClient {
  RealtimeStreamClient({
    required this.apiBase,
    required this.wardCode,
    required this.accessToken,
    required this.onEvent,
    this.onUnauthorized,
  });

  final String apiBase;
  final String wardCode;
  final String accessToken;
  final RealtimeEventHandler onEvent;

  /// 401（token 过期）回调：调用方应刷新会话重建连接，而非持旧 token 空转。
  final void Function()? onUnauthorized;

  bool _stopped = false;
  CancelToken? _cancel;
  Timer? _retryTimer;
  int _retryDelaySec = 3;

  void start() {
    _stopped = false;
    unawaited(_loop());
  }

  void stop() {
    _stopped = true;
    _retryTimer?.cancel();
    _retryTimer = null;
    _cancel?.cancel();
    _cancel = null;
  }

  Future<void> _loop() async {
    while (!_stopped) {
      var unauthorized = false;
      try {
        await _connectOnce();
        _retryDelaySec = 3; // 连接成功（含正常断开）重置退避
      } on DioException catch (e) {
        if (_stopped) return;
        if (e.response?.statusCode == 401) unauthorized = true;
      } catch (_) {
        if (_stopped) return;
      }
      if (_stopped) return;
      if (unauthorized) {
        // token 过期：交由调用方刷新重建；无回调则停止，避免持旧 token 无限空转
        final cb = onUnauthorized;
        if (cb != null) {
          cb();
        }
        return;
      }
      final done = Completer<void>();
      _retryTimer = Timer(Duration(seconds: _retryDelaySec), done.complete);
      await done.future;
      _retryDelaySec = (_retryDelaySec * 2).clamp(3, 60);
    }
  }

  Future<void> _connectOnce() async {
    final dio = Dio(
      BaseOptions(
        baseUrl: apiBase.endsWith('/') ? apiBase.substring(0, apiBase.length - 1) : apiBase,
        connectTimeout: const Duration(seconds: 15),
        // SSE 长连接：禁止读超时
        receiveTimeout: Duration.zero,
        responseType: ResponseType.stream,
        headers: {
          'Accept': 'text/event-stream',
          'Authorization': 'Bearer $accessToken',
          ...appChannelHeaders(),
          realtimeConnectionHeader: realtimeConnectionId(),
        },
      ),
    );
    final token = CancelToken();
    _cancel = token;
    final res = await dio.get<ResponseBody>(
      '/api/events/stream',
      queryParameters: {'wardCode': wardCode},
      cancelToken: token,
    );
    final body = res.data;
    if (body == null) throw StateError('SSE empty body');

    var buffer = '';
    // 心跳看门狗：服务端每 25s 发 HEARTBEAT；TCP 半开时流会永久挂起，
    // 超过 60s 未收到任何数据（HEARTBEAT 也刷新）即断开，走 _loop 既有退避重连。
    var lastReceivedAt = DateTime.now();
    final done = Completer<void>();
    // 流式解码器跨 chunk 保留不完整多字节序列（避免逐块 decode 毁掉跨包中文）；
    // allowMalformed 使畸形字节替换为 U+FFFD 而非抛 FormatException 断流。
    final sub = const Utf8Decoder(allowMalformed: true).bind(body.stream).listen(
      (text) {
        lastReceivedAt = DateTime.now();
        if (_stopped) {
          if (!done.isCompleted) done.complete();
          return;
        }
        buffer += text;
        final parsed = _parseSseChunk(buffer);
        buffer = parsed.rest;
        for (final ev in parsed.events) {
          if (ev.type == RealtimeEvent.heartbeat || ev.type.isEmpty) continue;
          onEvent(ev);
        }
      },
      onError: (Object e, StackTrace st) {
        if (!done.isCompleted) done.completeError(e, st);
      },
      onDone: () {
        if (!done.isCompleted) done.complete();
      },
      cancelOnError: true,
    );
    final watchdog = Timer.periodic(const Duration(seconds: 15), (_) {
      if (done.isCompleted) return;
      if (_stopped) {
        done.complete();
      } else if (DateTime.now().difference(lastReceivedAt) > const Duration(seconds: 60)) {
        done.completeError(StateError('SSE 心跳超时（60s 未收到任何事件）'));
      }
    });
    try {
      await done.future;
    } finally {
      // Timer 与订阅成对释放；cancel token 兜底关闭底层 HTTP 连接
      watchdog.cancel();
      await sub.cancel();
      token.cancel();
    }
  }

  static ({List<RealtimeEvent> events, String rest}) _parseSseChunk(String buffer) {
    final parts = buffer.split('\n\n');
    final rest = parts.isEmpty ? '' : parts.removeLast();
    final events = <RealtimeEvent>[];
    for (final block in parts) {
      var dataLine = '';
      for (final line in block.split('\n')) {
        if (line.startsWith('data:')) {
          dataLine += line.substring(5).trim();
        }
      }
      if (dataLine.isEmpty) continue;
      try {
        final map = jsonDecode(dataLine);
        if (map is Map) {
          final ev = RealtimeEvent.fromJson(map.cast<String, dynamic>());
          if (ev.type.isNotEmpty) events.add(ev);
        }
      } catch (_) {
        // ignore malformed
      }
    }
    return (events: events, rest: rest);
  }
}
