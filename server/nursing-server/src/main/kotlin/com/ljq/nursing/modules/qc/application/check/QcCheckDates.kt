package com.ljq.nursing.modules.qc.application.check

import com.ljq.nursing.common.exception.BizException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 检查模块日期解析与时间格式化（无状态共享）。 */
internal object QcCheckDates {
	private val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE
	private val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
		.withZone(ZoneId.of("Asia/Shanghai"))

	fun formatDate(value: LocalDate): String = value.format(dateFmt)

	fun parseDate(raw: String): LocalDate {
		return try {
			LocalDate.parse(raw.trim(), dateFmt)
		} catch (_: DateTimeParseException) {
			throw BizException.badRequest("计划日格式须为 yyyy-MM-dd")
		}
	}

	fun parseOptionalDate(raw: String?): LocalDate? {
		val text = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			LocalDate.parse(text.take(10), dateFmt)
		} catch (_: DateTimeParseException) {
			throw BizException.badRequest("完成日格式须为 yyyy-MM-dd")
		}
	}

	fun formatInstant(value: Instant?): String? {
		return value?.let { dateTimeFmt.format(it) }
	}
}