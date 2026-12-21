import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/core/models/work_status.dart';

int _listOpenFlag(NurseTask row) => row.listOpen == 1 ? 1 : 0;

/// 无需执行任务仍进待办的条件：plan_time 尚未到点；无计划时间不留在待办。
bool _planTimeAfter(String? raw, DateTime now) {
  final text = (raw ?? '').trim();
  if (text.isEmpty) return false;
  try {
    return DateTime.parse(text).isAfter(now);
  } catch (_) {
    return false;
  }
}

int _parseRankMs(String? raw) {
  final text = (raw ?? '').trim();
  if (text.isEmpty) return 0;
  try {
    return DateTime.parse(text).millisecondsSinceEpoch;
  } catch (_) {
    return 0;
  }
}

int _listRankMs(NurseTask row) {
  final fromServer = _parseRankMs(row.listRankTime);
  if (fromServer != 0) return fromServer;
  if (_listOpenFlag(row) == 1) {
    final c = _parseRankMs(row.createTime);
    return c != 0 ? c : _parseRankMs(row.planTime);
  }
  final upd = _parseRankMs(row.updateTime);
  if (upd != 0) return upd;
  final done = _parseRankMs(row.completeTime);
  if (done != 0) return done;
  return _parseRankMs(row.createTime);
}

/// 与后端 ORDER BY list_open DESC, list_rank_time DESC 对齐。
List<NurseTask> sortNurseTasksForList(List<NurseTask> rows) {
  final out = List<NurseTask>.from(rows);
  out.sort((a, b) {
    final ao = _listOpenFlag(a);
    final bo = _listOpenFlag(b);
    if (ao != bo) return bo.compareTo(ao);
    return _listRankMs(b).compareTo(_listRankMs(a));
  });
  return out;
}

/// 展示分组（不改 status）：-1 待办（仅未到 plan_time 的 6 无需执行）、
/// 1 已完成、2 已取消（含 3/4 作废态与 5 未执行）。
/// 5 未执行、6 无需执行都是终态，不进待办；5 归入最接近的「已取消」分组。
/// 逾期不单独分组：`-1` 且过 dueTime 的行仍在待办里，靠 [taskStatusChip] 标「已超时」。
List<NurseTask> filterTasksForPending(List<NurseTask> tasks, int? status) {
  if (status == null) return sortNurseTasksForList(tasks);
  if (status == WorkStatus.pending) {
    final now = DateTime.now();
    return sortNurseTasksForList(
      tasks
          .where(
            (t) =>
                t.status == WorkStatus.pending ||
                (t.status == WorkStatus.notRequired && _planTimeAfter(t.planTime, now)),
          )
          .toList(),
    );
  }
  if (status == WorkStatus.cancelled) {
    return sortNurseTasksForList(
      tasks
          .where(
            (t) =>
                t.status == WorkStatus.cancelled ||
                t.status == WorkStatus.voided ||
                t.status == WorkStatus.doneCancelled ||
                t.status == WorkStatus.skipped,
          )
          .toList(),
    );
  }
  return sortNurseTasksForList(tasks.where((t) => t.status == status).toList());
}
