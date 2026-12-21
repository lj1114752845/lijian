package com.ljq.nursing.modules.asr.api.dto

import com.fasterxml.jackson.annotation.JsonCreator
import java.math.BigDecimal

enum class AsrFieldType {
	NUMBER,
	TEXT;

	companion object {
		@JvmStatic
		@JsonCreator
		fun from(value: String?): AsrFieldType = when (value?.trim()?.lowercase()) {
			"number" -> NUMBER
			"text" -> TEXT
			else -> throw IllegalArgumentException("type 只能是 number 或 text")
		}
	}
}

data class AsrFieldRequest(
	val key: String = "",
	val type: AsrFieldType = AsrFieldType.NUMBER,
	val min: BigDecimal? = null,
	val max: BigDecimal? = null,
)

data class AsrVo(
	val text: String,
	val values: Map<String, Any?>,
	val outOfRange: List<String>,
	val missing: List<String>,
	val costMs: Long,
	val audioMs: Long,
)
