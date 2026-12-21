/// 本 App 进程一份 SSE 连接 id（与 PC 每 tab 的 sessionStorage id 对应）。
String? _cached;
int _seq = 0;

String realtimeConnectionId() {
  final hit = _cached;
  if (hit != null && hit.isNotEmpty) return hit;
  final id = 'app-${DateTime.now().microsecondsSinceEpoch}-${++_seq}';
  _cached = id;
  return id;
}

const realtimeConnectionHeader = 'X-Realtime-Connection-Id';
