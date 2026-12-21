package com.ljq.nursing.modules.bedside.api.dto

import java.time.Instant

/** 床旁作业通用只读 VO（标本采集/护理治疗等共用）；执行统一走 /api/bedside/works/{id}/steps/{action}。 */
data class BedsideWorkVo(
	val id: String,
	val category: String,
	val flowVersion: Int = 1,
	val status: Int,
	/** 当前待完成 action（指针）；无待执行步骤为空。 */
	val currentAction: String? = null,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	val wardCode: String? = null,
	val title: String,
	val barcode: String? = null,
	val sourceType: String,
	val sourceRefId: String,
	val payload: Map<String, Any?>? = null,
	/** 当前步骤扫码项（已剔除 staff.*）。 */
	val beforeComplete: List<Map<String, Any?>> = emptyList(),
	val nextActionName: String? = null,
	val nextSheetCode: String? = null,
	val requireSecondCheck: Boolean = false,
	val planTime: Instant? = null,
	val dueTime: Instant? = null,
	val startedAt: Instant? = null,
	val endedAt: Instant? = null,
)
