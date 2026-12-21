import 'package:intl/intl.dart';

String formatDateTime(String? raw) {
  if (raw == null || raw.isEmpty) return '-';
  try {
    final dt = DateTime.parse(raw).toLocal();
    return DateFormat('yyyy-MM-dd HH:mm').format(dt);
  } catch (_) {
    return raw;
  }
}

String formatDate(DateTime d) => DateFormat('yyyy-MM-dd').format(d);

String formatYm(DateTime d) => DateFormat('yyyy-MM').format(d);

DateTime parseYmdOrNow(String? raw) {
  final s = (raw ?? '').trim();
  if (s.length >= 10) {
    final d = DateTime.tryParse(s.substring(0, 10));
    if (d != null) return DateTime(d.year, d.month, d.day);
  }
  if (RegExp(r'^\d{4}-\d{2}$').hasMatch(s)) {
    final y = int.tryParse(s.substring(0, 4));
    final m = int.tryParse(s.substring(5, 7));
    if (y != null && m != null) return DateTime(y, m, 1);
  }
  final n = DateTime.now();
  return DateTime(n.year, n.month, n.day);
}
