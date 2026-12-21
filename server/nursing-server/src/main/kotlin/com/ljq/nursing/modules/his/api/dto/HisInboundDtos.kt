package com.ljq.nursing.modules.his.api.dto

data class HisInboundEventResult(
	val eventId: String,
	val processStatus: String,
	val duplicate: Boolean = false,
	val syncSummary: Map<String, Int>? = null,
)

data class HisInboundBatchResult(
	val events: List<HisInboundEventResult>,
)
