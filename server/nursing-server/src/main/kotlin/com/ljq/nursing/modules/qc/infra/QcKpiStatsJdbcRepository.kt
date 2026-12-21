package com.ljq.nursing.modules.qc.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.Timestamp
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * KPI 核算过程与统计口径 SQL（占用床日、期初在院等）。
 * 从 [QcKpiJdbcRepository] 按业务拆出。
 */
@Repository
class QcKpiStatsJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	private val zone = ZoneId.of("Asia/Shanghai")
	fun callKpiCalc(procName: String, wardCode: String, timeFrom: Instant, timeTo: Instant): List<QcKpiJdbcRepository.CalcResultRow> {
		val proc = procName.trim()
		require(proc.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$")) && proc.startsWith("usp_", ignoreCase = true)) {
			"非法存储过程名: $proc（须 usp_ 前缀）"
		}
		return jdbc.query(
			"CALL $proc(?, ?, ?)",
			{ rs, _ ->
				QcKpiJdbcRepository.CalcResultRow(
					indicatorCode = rs.getString("indicator_code")?.trim()?.uppercase().orEmpty(),
					numerator = rs.getBigDecimal("numerator") ?: BigDecimal.ZERO,
					denominator = rs.getBigDecimal("denominator") ?: BigDecimal.ZERO,
				)
			},
			wardCode.trim(),
			Timestamp.from(timeFrom),
			Timestamp.from(timeTo),
		).filter { it.indicatorCode.isNotEmpty() }
	}

	fun countOccupiedBedDays(wardCode: String, ym: YearMonth): BigDecimal {
		val start = ym.atDay(1)
		val monthLast = ym.atEndOfMonth()
		val endExclusive = ym.plusMonths(1).atDay(1)
		val inDate = shDate("v.in_time")
		val outDate = shDate("v.out_time")
		val days = jdbc.queryForObject(
			"""
			SELECT COALESCE(SUM(
				GREATEST(
					0,
					DATEDIFF(
						LEAST(COALESCE($outDate, ?), ?),
						GREATEST($inDate, ?)
					) + 1
				)
			), 0)
			FROM lmn_visit v
			WHERE v.ward_code = ?
				AND $inDate < ?
				AND COALESCE($outDate, ?) >= ?
			""".trimIndent(),
			Int::class.java,
			java.sql.Date.valueOf(monthLast),
			java.sql.Date.valueOf(monthLast),
			java.sql.Date.valueOf(start),
			wardCode.trim(),
			java.sql.Date.valueOf(endExclusive),
			java.sql.Date.valueOf(monthLast),
			java.sql.Date.valueOf(start),
		) ?: 0
		return BigDecimal.valueOf(days.toLong().coerceAtLeast(0))
	}

	/**
	 * NQI-08 分母：期初在院 + 周期内新入院（就诊人次，不去重患者身份）。
	 * 期初=入院日 &lt; 月初且出院日空或 ≥ 月初；新入院=入院日落在月内。
	 */
	fun countPeriodPatients(wardCode: String, ym: YearMonth): BigDecimal {
		val start = ym.atDay(1)
		val endExclusive = ym.plusMonths(1).atDay(1)
		val inDate = shDate("v.in_time")
		val outDate = shDate("v.out_time")
		val n = jdbc.queryForObject(
			"""
			SELECT COUNT(1) FROM lmn_visit v
			WHERE v.ward_code = ?
				AND (
					($inDate < ? AND ($outDate IS NULL OR $outDate >= ?))
					OR ($inDate >= ? AND $inDate < ?)
				)
			""".trimIndent(),
			Int::class.java,
			wardCode.trim(),
			java.sql.Date.valueOf(start),
			java.sql.Date.valueOf(start),
			java.sql.Date.valueOf(start),
			java.sql.Date.valueOf(endExclusive),
		) ?: 0
		return BigDecimal.valueOf(n.toLong())
	}

	/** 已发生不良事件例次（排除草稿、退回；可选类型）。月界按 Asia/Shanghai Instant。 */
	fun countAdverseHappened(
		wardCode: String,
		ym: YearMonth,
		eventType: String?,
	): BigDecimal {
		val start = ym.atDay(1).atStartOfDay(zone).toInstant()
		val end = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant()
		val sql = StringBuilder(
			"""
			SELECT COUNT(1) FROM lmn_qc_adverse_event
			WHERE ward_code = ?
				AND occurrence_kind = 'HAPPENED'
				AND status NOT IN ('DRAFT', 'RETURNED')
				AND occurred_at >= ? AND occurred_at < ?
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		args += wardCode.trim()
		args += Timestamp.from(start)
		args += Timestamp.from(end)
		if (!eventType.isNullOrBlank()) {
			sql.append(" AND event_type = ?")
			args += eventType.trim().uppercase()
		}
		val n = jdbc.queryForObject(sql.toString(), Int::class.java, *args.toTypedArray()) ?: 0
		return BigDecimal.valueOf(n.toLong())
	}

	/** 约束在监人日：RESTRAINT 个案与周期相交的含首尾日历日（同日计 1）。 */
	fun countRestraintCaseDays(wardCode: String, ym: YearMonth): BigDecimal {
		val start = ym.atDay(1)
		val monthLast = ym.atEndOfMonth()
		val endExclusive = ym.plusMonths(1).atDay(1)
		val enrolled = shDate("c.enrolled_at")
		val cleared = shDate("c.cleared_at")
		val n = jdbc.queryForObject(
			"""
			SELECT COALESCE(SUM(
				GREATEST(
					0,
					DATEDIFF(
						LEAST(COALESCE($cleared, ?), ?),
						GREATEST($enrolled, ?)
					) + 1
				)
			), 0)
			FROM lmn_qc_risk_case c
			WHERE c.ward_code = ?
				AND c.risk_code = 'RESTRAINT'
				AND c.status IN ('ACTIVE', 'CLEARED')
				AND $enrolled < ?
				AND COALESCE($cleared, ?) >= ?
			""".trimIndent(),
			Int::class.java,
			java.sql.Date.valueOf(monthLast),
			java.sql.Date.valueOf(monthLast),
			java.sql.Date.valueOf(start),
			wardCode.trim(),
			java.sql.Date.valueOf(endExclusive),
			java.sql.Date.valueOf(monthLast),
			java.sql.Date.valueOf(start),
		) ?: 0
		return BigDecimal.valueOf(n.toLong().coerceAtLeast(0))
	}

	/** 会话时区日期 → Asia/Shanghai 日历日。 */
	private fun shDate(expr: String): String =
		"DATE(CONVERT_TZ($expr, @@session.time_zone, '+08:00'))"
}

