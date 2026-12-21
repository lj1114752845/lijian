package com.ljq.nursing.modules.dash.api.dto

/**
 * 大屏调用存储过程。
 * [args] 须为**字面量**（`@Xxx` 已在前端用宿主 vars 解析）；
 * 若某入参等于用户范围内病区 code/his_code，会展开为 code,his_code CSV 再执行。
 */
data class DashProcCallRequest(
	val procedure: String = "",
	val args: List<String> = emptyList(),
)
