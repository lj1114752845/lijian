package com.ljq.nursing.modules.skin.api.dto

import java.time.Instant

/** 皮试作业列表项。核对/结果统一走 /api/bedside/works/{id}/steps/{action}，此处只读。 */
data class SkinWorkVo(
	val id: String,
	val category: String,
	val flowVersion: Int = 1,
	val status: Int,
	/** 当前待完成 action（指针，流程可配置，常见 VERIFY / RESULT）。 */
	val currentAction: String? = null,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	val wardCode: String? = null,
	val title: String,
	val barcode: String? = null,
	val sourceType: String,
	val sourceRefId: String,
	val sheetCode: String? = null,
	val payload: Map<String, Any?>? = null,
	val beforeComplete: List<Map<String, Any?>> = emptyList(),
	val nextActionName: String? = null,
	val nextSheetCode: String? = null,
	val requireSecondCheck: Boolean = false,
	val planTime: Instant? = null,
	val dueTime: Instant? = null,
	val startedAt: Instant? = null,
	val endedAt: Instant? = null,
)
