package com.ljq.nursing.modules.sheetruntime.api.dto

/**
 * 宿主 SerSQL：引擎已剥 SerSQL: 前缀，这里收纯 SQL + 上下文。
 */
data class SheetSqlRequest(
	val sql: String = "",
	val params: Map<String, Any?> = emptyMap(),
	val fields: Map<String, Any?> = emptyMap(),
	val crossSheetData: Map<String, Any?> = emptyMap(),
)

data class SheetSqlResponse(
	val rows: List<Map<String, Any?>> = emptyList(),
	/** 执行失败时的说明（预览不抛死）；成功为 null */
	val error: String? = null,
)

data class SheetHttpProxyRequest(
	val method: String = "GET",
	val url: String = "",
	val body: Any? = null,
)

data class SheetHttpProxyResponse(
	val status: Int = 200,
	val data: Any? = null,
	val error: String? = null,
)
