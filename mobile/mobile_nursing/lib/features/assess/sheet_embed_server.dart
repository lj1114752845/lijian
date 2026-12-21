import 'dart:io';

import 'package:flutter/services.dart';

/// 把打包进 App 的 sheet-embed 静态页挂在 127.0.0.1，并把 `/api`、`/uploads` 转到护理服务。
/// 页面与接口同源，WebView 不依赖 5176，也不用改服务端 CORS。
class SheetEmbedServer {
  SheetEmbedServer._();

  static final instance = SheetEmbedServer._();

  static const _assetRoot = 'assets/sheet_embed/';

  HttpServer? _server;
  Future<String>? _starting;
  String _apiBase = '';
  String _accessToken = '';
  final Map<String, Uint8List> _cache = {};
  /// 代理复用，避免每请求新建 TCP。
  final HttpClient _proxyClient = HttpClient();

  /// 由 Flutter 持有 JWT，代理 `/api` 时注入 Authorization，避免 WebView JS 持有令牌。
  void setAccessToken(String? token) {
    _accessToken = (token ?? '').trim();
  }

  Future<String> origin(String apiBase) {
    _apiBase = apiBase.trim().replaceAll(RegExp(r'/+$'), '');
    final running = _server;
    if (running != null) return Future.value('http://127.0.0.1:${running.port}');
    return _starting ??= _start();
  }

  Future<String> _start() async {
    try {
      final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
      _server = server;
      server.listen(_handle, onError: (_) {});
      return 'http://127.0.0.1:${server.port}';
    } catch (e) {
      _starting = null;
      rethrow;
    }
  }

  Future<void> _handle(HttpRequest request) async {
    try {
      final path = request.uri.path;
      if (path == '/api' || path.startsWith('/api/') || path == '/uploads' || path.startsWith('/uploads/')) {
        await _proxy(request);
      } else {
        await _static(request);
      }
    } catch (_) {
      try {
        request.response.statusCode = HttpStatus.internalServerError;
        await request.response.close();
      } catch (_) {}
    }
  }

  Future<void> _static(HttpRequest request) async {
    final key = _assetKey(request.uri.path);
    if (key == null) {
      request.response.statusCode = HttpStatus.badRequest;
      await request.response.close();
      return;
    }
    var bytes = _cache[key];
    if (bytes == null) {
      try {
        final data = await rootBundle.load(key);
        bytes = data.buffer.asUint8List(data.offsetInBytes, data.lengthInBytes);
        _cache[key] = bytes;
      } catch (_) {
        request.response.statusCode = HttpStatus.notFound;
        await request.response.close();
        return;
      }
    }
    request.response.headers.set(HttpHeaders.contentTypeHeader, _mime(key));
    request.response.headers.set(HttpHeaders.cacheControlHeader, 'no-store');
    request.response.contentLength = bytes.length;
    request.response.add(bytes);
    await request.response.close();
  }

  Future<void> _proxy(HttpRequest request) async {
    final base = Uri.tryParse(_apiBase);
    if (base == null || base.host.isEmpty) {
      request.response.statusCode = HttpStatus.badGateway;
      request.response.write('未配置服务器地址');
      await request.response.close();
      return;
    }
    final target = Uri(
      scheme: base.scheme.isEmpty ? 'http' : base.scheme,
      host: base.host,
      port: base.hasPort ? base.port : (base.scheme == 'https' ? 443 : 80),
      path: request.uri.path,
      query: request.uri.hasQuery ? request.uri.query : null,
    );
    try {
      final outgoing = await _proxyClient.openUrl(request.method, target);
      outgoing.followRedirects = false;
      request.headers.forEach((name, values) {
        if (_skipHeader(name)) return;
        for (final value in values) {
          outgoing.headers.add(name, value);
        }
      });
      // 以原生侧 token 为准，覆盖页面里可能残留的 Authorization
      final reqPath = request.uri.path;
      if (_accessToken.isNotEmpty &&
          (reqPath == '/api' || reqPath.startsWith('/api/'))) {
        outgoing.headers.set(HttpHeaders.authorizationHeader, 'Bearer $_accessToken');
      }
      await outgoing.addStream(request);
      final incoming = await outgoing.close().timeout(const Duration(seconds: 30));
      request.response.statusCode = incoming.statusCode;
      incoming.headers.forEach((name, values) {
        if (_skipHeader(name)) return;
        for (final value in values) {
          request.response.headers.add(name, value);
        }
      });
      await incoming.pipe(request.response);
    } catch (e) {
      request.response.statusCode = HttpStatus.badGateway;
      request.response.write('$e');
      await request.response.close();
    }
  }

  static bool _skipHeader(String name) {
    switch (name.toLowerCase()) {
      case 'host':
      case 'content-length':
      case 'transfer-encoding':
      case 'connection':
      case 'keep-alive':
        return true;
      default:
        return false;
    }
  }

  static String? _assetKey(String path) {
    var rel = path;
    if (rel.startsWith('/')) rel = rel.substring(1);
    rel = Uri.decodeComponent(rel);
    if (rel.isEmpty || rel == 'index.html') rel = 'index.html';
    if (rel.contains('..') || rel.contains('\\')) return null;
    return '$_assetRoot$rel';
  }

  static String _mime(String key) {
    final dot = key.lastIndexOf('.');
    final ext = dot < 0 ? '' : key.substring(dot);
    switch (ext) {
      case '.html':
        return 'text/html; charset=utf-8';
      case '.js':
      case '.mjs':
        return 'text/javascript; charset=utf-8';
      case '.css':
        return 'text/css; charset=utf-8';
      case '.json':
        return 'application/json; charset=utf-8';
      case '.svg':
        return 'image/svg+xml';
      case '.png':
        return 'image/png';
      case '.wasm':
        return 'application/wasm';
      default:
        return 'application/octet-stream';
    }
  }
}
