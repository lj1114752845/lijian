package com.ljq.nursing.modules.bedside.api.dto

import java.time.Instant

/** 逾期未执行的床旁作业（用药/输液/皮试/抽血统一清单，按 due_time 升序）。 */
data class BedsideOverdueVo(
	val id: String,
	val category: String,
	val title: String,
	val status: Int,
	val cureNo: String,
	val wardCode: String? = null,
	val currentAction: String? = null,
	val currentActionName: String? = null,
	val planTime: Instant? = null,
	val dueTime: Instant? = null,
	/** 已逾期分钟数（向上取整，最小 1）。 */
	val overdueMinutes: Long = 0,
)
