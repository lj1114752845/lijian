import 'package:mobile_nursing/core/utils/format.dart';

/// 与 PC / temp-chart 常规时点一致。
const vitalsRoutineHours = [2, 6, 10, 14, 18, 22];

const vitalsSlotStatusOptions = <(String, String)>[
  ('none', '正常'),
  ('refused', '拒测'),
  ('not_rising', '不升'),
  ('unmeasurable', '测不出'),
  ('out', '外出'),
];

enum VitalsTimeMode { routine, free, h24 }

String weekStartFor(String admitRaw, DateTime selected) {
  DateTime? admit;
  final t = admitRaw.trim();
  if (t.isNotEmpty) {
    try {
      admit = DateTime.parse(t.length >= 10 ? t.substring(0, 10) : t);
    } catch (_) {}
  }
  final sel = DateTime(selected.year, selected.month, selected.day);
  if (admit == null) return formatDate(sel);
  final a = DateTime(admit.year, admit.month, admit.day);
  final days = sel.difference(a).inDays;
  final page = days < 0 ? 0 : days ~/ 7;
  return formatDate(a.add(Duration(days: page * 7)));
}

String hourLabel(int h) => h.toString().padLeft(2, '0');

int snapToRoutineHour(int hour, int minute, {List<int> routineHours = vitalsRoutineHours}) {
  final t = hour + minute / 60.0;
  return routineHours.reduce((best, h) {
    double dist(double a, double b) {
      final d = (a - b).abs();
      return d < 24 - d ? d : 24 - d;
    }

    return dist(h.toDouble(), t) < dist(best.toDouble(), t) ? h : best;
  });
}
