package com.ljq.nursing.modules.bedside.api.dto

import java.time.Instant

/** 床旁作业详情（match 后按 id 拉齐当前步骤 / 扫码项 / 事件）。 */
data class BedsideWorkDetailVo(
	val id: String,
	val category: String,
	val flowVersion: Int,
	val status: Int,
	val currentAction: String? = null,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	val wardCode: String? = null,
	val title: String,
	val barcode: String? = null,
	val groupId: String? = null,
	val sourceType: String,
	val sourceRefId: String,
	val payload: Map<String, Any?>? = null,
	/** 当前步骤扫码项（已剔除 staff.*，复核人走双人核对闸门）。 */
	val beforeComplete: List<Map<String, Any?>> = emptyList(),
	val nextAction: String? = null,
	val nextActionType: String? = null,
	val nextActionName: String? = null,
	val nextSheetCode: String? = null,
	val requireSecondCheck: Boolean = false,
	/** 巡视类下一步的配置时长（分钟），非 TOUR 步骤为空。 */
	val nextIntervalMinutes: Int? = null,
	val entries: List<BedsideEntryVo> = emptyList(),
	val events: List<BedsideEventVo> = emptyList(),
	/** 线性主链展示步骤：启用项，以及已执行但停用的历史项；独立入口走 entries。 */
	val flowSteps: List<BedsideFlowStepVo> = emptyList(),
	val planTime: Instant? = null,
	val dueTime: Instant? = null,
	/** 是否已逾期（due_time 已过且仍在 OPEN/INFUSING）：读路径计算，不改作业状态。 */
	val overdue: Boolean = false,
	val overdueMinutes: Long = 0,
	val startedAt: Instant? = null,
	val endedAt: Instant? = null,
)
