import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:mob_nur_qc/core/api/api_config.dart';
import 'package:mob_nur_qc/core/realtime/realtime_connection_id.dart';
import 'package:mob_nur_qc/core/realtime/realtime_event.dart';

typedef RealtimeEventHandler = void Function(RealtimeEvent event);

/// fetch + Bearer 订阅病区 SSE（与 PC connectRealtimeStream 同协议）。
/// 多病区走 `wardCodes` 单连接，避免一路一连接占满代理/设备限制。
class RealtimeStreamClient {
  RealtimeStreamClient({
    required this.apiBase,
    required this.accessToken,
    required this.onEvent,
    this.onUnauthorized,
    String? wardCode,
    List<String>? wardCodes,
  }) : wardCodes = _normalizeWards(wardCode: wardCode, wardCodes: wardCodes);

  final String apiBase;
  final List<String> wardCodes;
  final String accessToken;
  final RealtimeEventHandler onEvent;

  /// 401（token 过期）回调：调用方应刷新会话重建连接，而非持旧 token 空转。
  final void Function()? onUnauthorized;

  static const maxWardsPerStream = 32;

  bool _stopped = false;
  CancelToken? _cancel;
  Timer? _retryTimer;
  int _retryDelaySec = 3;

  static List<String> _normalizeWards({
    String? wardCode,
    List<String>? wardCodes,
  }) {
    final out = <String>[];
    final seen = <String>{};
    void push(String? raw) {
      final w = (raw ?? '').trim();
      if (w.isEmpty) return;
      final key = w.toUpperCase();
      if (!seen.add(key)) return;
      if (out.length >= maxWardsPerStream) return;
      out.add(w);
    }

    for (final w in wardCodes ?? const <String>[]) {
      push(w);
    }
    push(wardCode);
    return out;
  }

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
    if (wardCodes.isEmpty) throw StateError('SSE wardCodes empty');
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
    final query = wardCodes.length == 1
        ? <String, dynamic>{'wardCode': wardCodes.first}
        : <String, dynamic>{'wardCodes': wardCodes.join(',')};
    final res = await dio.get<ResponseBody>(
      '/api/events/stream',
      queryParameters: query,
      cancelToken: token,
    );
    final body = res.data;
    if (body == null) throw StateError('SSE empty body');

    var buffer = '';
    // 12a-H1：流式解码器跨 chunk 保留不完整多字节序列（避免逐块 decode 毁掉跨包中文）；
    // allowMalformed 使畸形字节替换为 U+FFFD 而非抛 FormatException 断流。
    await for (final text in const Utf8Decoder(allowMalformed: true).bind(body.stream)) {
      if (_stopped) break;
      buffer += text;
      final parsed = _parseSseChunk(buffer);
      buffer = parsed.rest;
      for (final ev in parsed.events) {
        if (ev.type == RealtimeEvent.heartbeat || ev.type.isEmpty) continue;
        onEvent(ev);
      }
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
