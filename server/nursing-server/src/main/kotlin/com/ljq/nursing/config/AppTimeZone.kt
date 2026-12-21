package com.ljq.nursing.config

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * 业务展示时区：库内仍用 Instant（UTC 语义），API JSON 统一写成 Asia/Shanghai 偏移。
 * 例：`2026-09-16T15:35:00+08:00`（勿再输出裸 `Z`，避免前端把 UTC 墙钟当本地时间）。
 */
object AppTimeZone {
	val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

	private val OFFSET_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
	private val LOCAL_SPACE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
	private val LOCAL_T: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

	fun formatInstant(instant: Instant): String =
		OFFSET_FORMATTER.format(instant.atZone(ZONE).toOffsetDateTime())

	fun parseInstant(raw: String): Instant {
		val text = raw.trim()
		if (text.isEmpty()) {
			throw DateTimeParseException("empty instant", text, 0)
		}
		try {
			return Instant.parse(text)
		} catch (_: DateTimeParseException) {
			// fall through
		}
		try {
			return OffsetDateTime.parse(text).toInstant()
		} catch (_: DateTimeParseException) {
			// fall through
		}
		val local =
			try {
				LocalDateTime.parse(text, LOCAL_T)
			} catch (_: DateTimeParseException) {
				LocalDateTime.parse(text, LOCAL_SPACE)
			}
		return local.atZone(ZONE).toInstant()
	}
}
