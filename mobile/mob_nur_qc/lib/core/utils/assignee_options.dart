import 'package:mob_nur_qc/core/api/qc_models.dart';

enum QcAssigneeLabelStyle {
  /// 姓名（角色）——质控检查执行人
  nameRole,

  /// 姓名（角色） · 工号——不良事件责任人
  nameRoleEmp,
}

class QcAssigneeOption {
  const QcAssigneeOption({
    required this.empNo,
    required this.name,
    required this.label,
  });

  final String empNo;
  final String name;
  final String label;
}

/// 按系统配置角色编码筛职工；顺序即配置顺序。
/// 配置为空=不限制；配置有值但本病区无人命中时回落为全员，避免列表空白。
List<QcAssigneeOption> buildAssigneeOptions(
  List<QcUserLookup> users,
  List<String> roleOrder, {
  String? keepEmpNo,
  QcAssigneeLabelStyle labelStyle = QcAssigneeLabelStyle.nameRole,
}) {
  final order = roleOrder.map((c) => c.trim()).where((c) => c.isNotEmpty).toList();
  final orderUpper = order.map((c) => c.toUpperCase()).toList();
  final keep = (keepEmpNo ?? '').trim().toUpperCase();

  final seenEmp = <String>{};
  final rows = <({String empNo, String name, String label, int rank})>[];

  for (final u in users) {
    final empNo = u.empNo.trim();
    if (empNo.isEmpty || seenEmp.contains(empNo)) continue;
    seenEmp.add(empNo);

    final codes = u.roleCodes.map((e) => e.trim()).where((e) => e.isNotEmpty).toList();
    final names = u.roles.map((e) => e.trim()).where((e) => e.isNotEmpty).toList();
    var rank = order.length;
    final shown = <String>[];

    if (order.isNotEmpty) {
      final hits = <({int idx, String name})>[];
      for (var i = 0; i < codes.length; i++) {
        final idx = orderUpper.indexOf(codes[i].toUpperCase());
        if (idx < 0) continue;
        hits.add((idx: idx, name: i < names.length ? names[i] : codes[i]));
      }
      if (hits.isEmpty) {
        final isKeep = empNo.toUpperCase() == keep;
        if (codes.isNotEmpty && !isKeep) continue;
        rank = order.length;
        for (final n in names) {
          if (!shown.contains(n)) shown.add(n);
        }
      } else {
        hits.sort((a, b) => a.idx.compareTo(b.idx));
        rank = hits.first.idx;
        for (final h in hits) {
          if (!shown.contains(h.name)) shown.add(h.name);
        }
      }
    } else {
      for (final n in names) {
        if (!shown.contains(n)) shown.add(n);
      }
      rank = 0;
    }

    final withRoles = shown.isNotEmpty ? '${u.name}（${shown.join('、')}）' : u.name;
    final label = labelStyle == QcAssigneeLabelStyle.nameRoleEmp
        ? '$withRoles · $empNo'
        : withRoles;
    rows.add((empNo: empNo, name: u.name, label: label, rank: rank));
  }

  if (rows.isEmpty && users.isNotEmpty && order.isNotEmpty) {
    return buildAssigneeOptions(
      users,
      const [],
      keepEmpNo: keepEmpNo,
      labelStyle: labelStyle,
    );
  }

  rows.sort((a, b) {
    final byRank = a.rank.compareTo(b.rank);
    if (byRank != 0) return byRank;
    final byName = a.name.compareTo(b.name);
    if (byName != 0) return byName;
    return a.empNo.compareTo(b.empNo);
  });

  return [
    for (final r in rows)
      QcAssigneeOption(empNo: r.empNo, name: r.name, label: r.label),
  ];
}
