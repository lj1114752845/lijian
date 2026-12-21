package com.ljq.nursing.modules.qc.api.dto

/**
 * 质控看板拉数：仅执行 usp_ 存过。
 * [args] 均为字面量，按序绑定；当前无程序注入变量。
 * JSONata → ECharts option 由前端面板执行。
 */
data class QcHomeProcRequest(
	val procedure: String = "",
	val args: List<String> = emptyList(),
)
