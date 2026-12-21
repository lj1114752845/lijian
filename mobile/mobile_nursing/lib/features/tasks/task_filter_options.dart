import 'package:mobile_nursing/core/models/work_status.dart';

/// 任务列表筛选选项（病区 / 病人任务共用）。
/// 用药 / 输液 / 皮试 / 标本采集 / 护理治疗两类 / 质控已迁床旁或质控模块，用血已独立输血模块；
/// 术前动作由规则护理包派生（his_surgery 已退役）；任务页仅保留护理待办类型。
///
/// 键用结论码：-1 待办（未到 plan_time 的 6 无需执行仍在待办）、1 已完成、
/// 2 已取消（含 3/4 作废态与 5 未执行）；null = 全部。
const taskStatusFilterOptions = <(int?, String)>[
  (WorkStatus.pending, '待办'),
  (WorkStatus.done, '已完成'),
  (WorkStatus.cancelled, '已取消/未执行'),
  (null, '全部'),
];

const taskTypeFilterOptions = <(String?, String)>[
  (null, '全部类型'),
  ('his_task', 'HIS 通知'),
  ('his_surgery_notice', '手术通知'),
  ('patrol', '巡视'),
  ('sheet', '文书填写'),
];
