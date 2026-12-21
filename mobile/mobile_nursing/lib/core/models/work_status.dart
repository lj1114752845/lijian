/// 作业结论码：护理任务、床旁执行、输血、手术、质控措施/整改共用一套，
/// 与后端 `WorkStatus` 逐值对齐。
///
/// 状态只回答「有没有结论」，进度/在途看各自的流程指针与 payload；
/// **超时不是状态码**：逾期 = `status = -1 && dueTime < now`，
/// 超时完成 = `status = 1 && completeTime > dueTime`，都由时间字段实时算。
class WorkStatus {
  const WorkStatus._();

  /// 未完成：一步都没做，或做到中间。
  static const int pending = -1;

  /// 已完成。
  static const int done = 1;

  /// 未执行取消（HIS 停嘱/作废，一步都没做）。
  static const int cancelled = 2;

  /// 执行中作废（已开工后被作废）。
  static const int voided = 3;

  /// 已执行作废（走完流程后又被作废，保留完成痕迹）。
  static const int doneCancelled = 4;

  /// 未执行（拒药 / 挂起 / 核对未通过）。
  static const int skipped = 5;

  /// 无需执行（HIS 手术通知等纯告知任务，到 plan_time 前仍进待办）。
  static const int notRequired = 6;
}
