package com.ljq.nursing.modules.nursetask.api.dto

import java.time.Instant

/**
 * 护理任务 VO（任务列表一行）。
 * 常见列：状态 / 计划时间 / 执行内容 / 用法 / 频次 / 执行人；
 * careItemId 指向所属措施 lmn_care_item（CARE_RULE）；HIS 类任务看 sourceType/sourceRefId。
 * beforeComplete：任务 payload 有快照则用快照，否则取 TASK.{taskType}。
 */
data class NurseTaskVo(
	val id: String,
	val careItemId: String? = null,
	val taskType: String,
	val title: String,
	val content: String? = null,
	val usageText: String? = null,
	val freq: String? = null,
	/** 长临：LONG / TEMP（自 payload.longTempFlag；无则空）。 */
	val longTempFlag: String? = null,
	/** 加急/ST 等（payload.priorityCode；非长临） */
	val priorityCode: String? = null,
	/**
	 * 结论码（与 `WorkStatus` 同一套）：-1 未完成 / 1 已完成 / 2 未执行取消 /
	 * 4 已执行作废 / 5 未执行（拒药挂起）。
	 * **逾期不是状态码**：前端按 `status = -1 && dueTime < now` 与
	 * `status = 1 && completeTime > dueTime` 自行判定「已超时 / 超时完成」。
	 */
	val status: Int,
	val patientId: String,
	val visitId: String? = null,
	val cureNo: String,
	/** 病区级任务锚点（无就诊号时） */
	val wardCode: String? = null,
	/** 病区列表展示用（按 ward 查询时回填） */
	val bedNo: String? = null,
	val patientName: String? = null,
	val planTime: Instant? = null,
	val dueTime: Instant? = null,
	/** 指派责任人；病区列表有值时仅本人可见，病人页仍可见 */
	val assigneeEmpNo: String? = null,
	val assigneeName: String? = null,
	val executorEmpNo: String? = null,
	val executorName: String? = null,
	val sourceType: String = "CARE_RULE",
	val sourceRefId: String? = null,
	val sourceEvent: String? = null,
	val sourceRecordId: String? = null,
	val sheetCode: String? = null,
	/**
	 * 任务业务载荷（JSON 解析后的 map）。
	 * sheet 任务常见：hisOrderId / execPlanId / itemName / sheetCode（供文书 $Param 注入）。
	 */
	val payload: Map<String, Any?>? = null,
	val beforeComplete: List<TaskScanStepVo> = emptyList(),
	val completeTime: Instant? = null,
	val completeName: String? = null,
	val createTime: Instant? = null,
	val createName: String? = null,
	/** 取消等终态以 updateTime 为事件时间（列表排序） */
	val updateTime: Instant? = null,
	/** 列表置顶：1=开放，0=其余（库列 list_open） */
	val listOpen: Int = 0,
	/** 列表时间锚点倒序（库列 list_rank_time） */
	val listRankTime: Instant? = null,
)

data class TaskScanStepVo(
	val op: String,
	val label: String,
	val expect: String,
	/** patient=同病人批量共用；task=每任务单独扫 */
	val scope: String = "patient",
	/** 服务端按当前病人解析出的期望值，供床旁按序比对；空表示无法校验 */
	val expectedValue: String? = null,
)

data class CompleteProofDto(
	val expect: String = "",
	val value: String = "",
)

data class CompleteTaskRequest(
	/**
	 * 扫码证明；缺省/null 按空列表。
	 * Jackson 3 不会应用 Kotlin 默认参数，非空 List 缺字段会传 null 导致绑定失败。
	 */
	val proofs: List<CompleteProofDto>? = null,
	/** 护理措施挂证时：证据编号（通常 "1"） */
	val evidenceKey: String? = null,
	/**
	 * 护理措施挂证时：SheetForm 提交的 RecordData。
	 * 用 Map（与质控证据入参同形），避免请求体直接绑 JsonNode 在 Jackson 3 下反序列化失败。
	 */
	val evidenceData: Map<String, Any?>? = null,
	/**
	 * 静配条码 REMIND：缺码时须 true 才可继续；REQUIRE 下无效。
	 */
	val pharmBarcodeAck: Boolean? = null,
)

data class BatchCompleteItemDto(
	/** Jackson 3 缺字段为 null，勿用非空默认 String */
	val id: String? = null,
	/** 同 [CompleteTaskRequest.proofs]：Jackson 3 下须可空 */
	val proofs: List<CompleteProofDto>? = null,
)

data class BatchCompleteRequest(
	/** Jackson 3 缺字段为 null */
	val items: List<BatchCompleteItemDto>? = null,
)

data class BatchCompleteFailVo(
	val id: String,
	val message: String,
)

data class BatchCompleteResultVo(
	val ok: List<String> = emptyList(),
	val failed: List<BatchCompleteFailVo> = emptyList(),
)

data class NurseTaskIdVo(
	val id: String,
	/** false=仅写入证据进度，任务仍未完结（多份证据未齐） */
	val completed: Boolean = true,
)
