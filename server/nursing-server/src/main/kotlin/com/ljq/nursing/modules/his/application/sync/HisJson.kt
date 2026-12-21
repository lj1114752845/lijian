package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** HIS 入站报文字段解析（原 HisClinicalSyncService 私有 helper，行为不变）。 */
object HisJson {
	private val zone = ZoneId.of("Asia/Shanghai")

	fun text(node: JsonNode, field: String): String? {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return null
		val t = if (v.isNumber) v.asText() else v.asText("").trim()
		return t.ifBlank { null }
	}

	fun textOrNumber(node: JsonNode, field: String): String? {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return null
		return v.asText("").trim().ifBlank { null }
	}

	fun intOrNull(node: JsonNode, field: String): Int? {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return null
		return if (v.isNumber) v.asInt() else v.asText("").trim().toIntOrNull()
	}

	fun decimal(node: JsonNode, field: String): BigDecimal? {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return null
		return try {
			when {
				v.isNumber -> v.decimalValue()
				else -> v.asText("").trim().takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }
			}
		} catch (_: Exception) {
			null
		}
	}

	fun bool(node: JsonNode, field: String): Boolean {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return false
		if (v.isBoolean) return v.asBoolean()
		val t = v.asText("").trim()
		return t.equals("true", true) || t.equals("Y", true) || t == "1"
	}

	fun boolOrNull(node: JsonNode, field: String): Boolean? {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return null
		if (v.isBoolean) return v.asBoolean()
		if (v.isNumber) return v.asInt() != 0
		val t = v.asText("").trim()
		if (t.isEmpty()) return null
		return t.equals("true", true) || t.equals("Y", true) || t == "1"
	}

	fun parseDate(raw: String?): LocalDate? {
		if (raw.isNullOrBlank()) return null
		return try {
			LocalDate.parse(raw.take(10))
		} catch (_: Exception) {
			null
		}
	}

	fun parseInstant(raw: String?): Instant? {
		if (raw.isNullOrBlank()) return null
		val t = raw.trim()
		return try {
			Instant.parse(t)
		} catch (_: Exception) {
			try {
				OffsetDateTime.parse(t).toInstant()
			} catch (_: Exception) {
				try {
					LocalDateTime.parse(t, DateTimeFormatter.ofPattern("yyyy-MM-dd['T'][ ]HH:mm:ss[.SSS]"))
						.atZone(zone).toInstant()
				} catch (_: Exception) {
					try {
						LocalDateTime.parse(t.replace(' ', 'T')).atZone(zone).toInstant()
					} catch (_: Exception) {
						null
					}
				}
			}
		}
	}

	fun toObjectNode(mapper: ObjectMapper, body: Any?): JsonNode? {
		if (body == null) return null
		return when (body) {
			is JsonNode -> if (body.isObject) body else null
			is Map<*, *> -> mapper.valueToTree(body)
			is String -> try {
				mapper.readTree(body).takeIf { it.isObject }
			} catch (_: Exception) {
				null
			}
			else -> try {
				mapper.valueToTree<JsonNode>(body).takeIf { it.isObject }
			} catch (_: Exception) {
				null
			}
		}
	}
}