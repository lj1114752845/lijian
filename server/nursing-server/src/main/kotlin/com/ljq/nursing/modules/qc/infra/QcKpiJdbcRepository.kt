package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.ResultSet
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

@Repository
class QcKpiJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	private val zone = ZoneId.of("Asia/Shanghai")

	data class PeriodRow(
		val id: Long,
		val periodType: String,
		val periodKey: String,
		val rangeFrom: java.time.LocalDate,
		val rangeTo: java.time.LocalDate,
		val wardCode: String,
		val wardName: String?,
		val status: String,
		val indicatorCodesJson: String,
		val remark: String?,
		val confirmedAt: Instant?,
		val confirmedBy: String?,
		val confirmedName: String?,
		val createTime: Instant,
		val updateTime: Instant?,
	)

	data class ValueRow(
		val id: Long,
		val periodId: Long,
		val indicatorCode: String,
		val indicatorName: String,
		val numerator: BigDecimal,
		val denominator: BigDecimal,
		val rate: BigDecimal?,
		val unit: String,
		val source: String,
		val autoNumerator: BigDecimal?,
		val autoDenominator: BigDecimal?,
		val targetValue: BigDecimal?,
		val alert: Int,
		val calcStatus: String,
		val errorMessage: String?,
		val formulaRev: Int?,
		val note: String?,
	)

	data class IndicatorRow(
		val code: String,
		val name: String,
		val unitCode: String,
		val unitLabel: String,
		val multiplier: BigDecimal,
		val rateScale: Int,
		val direction: String,
		val enabled: Int,
		val sortOrder: Int,
		val description: String?,
		val calcProc: String,
		val formulaRev: Int,
	)

	data class CalcResultRow(
		val indicatorCode: String,
		val numerator: BigDecimal,
		val denominator: BigDecimal,
	)

	data class TargetRow(
		val id: Long,
		val indicatorCode: String,
		val wardCode: String?,
		val targetValue: BigDecimal,
		val enabled: Int,
		val remark: String?,
	)

	data class AlertRow(
		val valueId: Long,
		val periodId: Long,
		val periodType: String,
		val periodKey: String,
		val wardCode: String,
		val wardName: String?,
		val indicatorCode: String,
		val indicatorName: String,
		val rate: BigDecimal?,
		val unit: String,
		val targetValue: BigDecimal?,
		val numerator: BigDecimal,
		val denominator: BigDecimal,
	)

	private val periodSelectCols = """
		id, period_type, period_key, range_from, range_to, ward_code, ward_name, status,
		indicator_codes, remark, confirmed_at, confirmed_by, confirmed_name, create_time, update_time
	""".trimIndent()

	fun findPeriod(id: Long): PeriodRow? =
		jdbc.query(
			"""
			SELECT $periodSelectCols
			FROM lmn_qc_kpi_period WHERE id = ?
			""".trimIndent(),
			{ rs, _ -> mapPeriod(rs) },
			id,
		).firstOrNull()

	fun findPeriod(periodType: String, periodKey: String, wardCode: String): PeriodRow? =
		jdbc.query(
			"""
			SELECT $periodSelectCols
			FROM lmn_qc_kpi_period WHERE period_type = ? AND period_key = ? AND ward_code = ?
			""".trimIndent(),
			{ rs, _ -> mapPeriod(rs) },
			periodType.trim().uppercase(),
			periodKey.trim(),
			wardCode.trim(),
		).firstOrNull()

	data class PeriodListRow(
		val period: PeriodRow,
		val alertCount: Int,
		val valueCount: Int,
	)

	fun listPeriods(
		periodType: String?,
		periodKey: String?,
		wardCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<PeriodListRow> {
		val sql = StringBuilder(
			"""
			SELECT p.id, p.period_type, p.period_key, p.range_from, p.range_to, p.ward_code, p.ward_name,
				p.status, p.indicator_codes, p.remark,
				p.confirmed_at, p.confirmed_by, p.confirmed_name, p.create_time, p.update_time,
				COALESCE(vc.alert_count, 0) AS alert_count,
				COALESCE(vc.value_count, 0) AS value_count
			FROM lmn_qc_kpi_period p
			LEFT JOIN (
				SELECT period_id,
					COUNT(1) AS value_count,
					SUM(CASE WHEN alert = 1 THEN 1 ELSE 0 END) AS alert_count
				FROM lmn_qc_kpi_value
				GROUP BY period_id
			) vc ON vc.period_id = p.id
			WHERE 1=1
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		if (!periodType.isNullOrBlank()) {
			sql.append(" AND p.period_type = ?")
			args += periodType.trim().uppercase()
		}
		if (!periodKey.isNullOrBlank()) {
			sql.append(" AND p.period_key = ?")
			args += periodKey.trim()
		}
		if (!scopeAll) {
			val wards = wardCodes.orEmpty().filter { it.isNotBlank() }
			if (wards.isEmpty()) return emptyList()
			sql.append(" AND UPPER(p.ward_code) IN (${wards.joinToString(",") { "?" }})")
			args.addAll(wards.map { it.uppercase() })
		}
		sql.append(" ORDER BY p.range_from DESC, p.period_type ASC, p.ward_code ASC")
		return jdbc.query(sql.toString(), { rs, _ ->
			PeriodListRow(
				period = mapPeriod(rs),
				alertCount = rs.getInt("alert_count"),
				valueCount = rs.getInt("value_count"),
			)
		}, *args.toTypedArray())
	}

	fun insertPeriod(
		periodType: String,
		periodKey: String,
		rangeFrom: java.time.LocalDate,
		rangeTo: java.time.LocalDate,
		wardCode: String,
		wardName: String?,
		indicatorCodesJson: String,
		actor: AuditActor,
	): Long {
		val key = GeneratedKeyHolder()
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_qc_kpi_period (
					period_type, period_key, range_from, range_to, ward_code, ward_name, status,
					indicator_codes, remark, create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?, NULL, ?, ?, ?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			ps.setString(1, periodType.trim().uppercase())
			ps.setString(2, periodKey.trim())
			ps.setDate(3, java.sql.Date.valueOf(rangeFrom))
			ps.setDate(4, java.sql.Date.valueOf(rangeTo))
			ps.setString(5, wardCode)
			ps.setString(6, wardName)
			ps.setString(7, indicatorCodesJson)
			ps.setTimestamp(8, Timestamp.from(actor.at))
			ps.setString(9, actor.empNo)
			ps.setString(10, actor.name)
			ps
		}, key)
		return key.key?.toLong() ?: error("insert kpi period failed")
	}

	fun updatePeriodIndicators(id: Long, indicatorCodesJson: String, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_kpi_period
			SET indicator_codes = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'DRAFT'
			""".trimIndent(),
			indicatorCodesJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	fun deleteValuesNotIn(periodId: Long, keepCodes: Collection<String>): Int {
		val codes = keepCodes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
		if (codes.isEmpty()) {
			return jdbc.update("DELETE FROM lmn_qc_kpi_value WHERE period_id = ?", periodId)
		}
		val placeholders = codes.joinToString(",") { "?" }
		return jdbc.update(
			"DELETE FROM lmn_qc_kpi_value WHERE period_id = ? AND UPPER(indicator_code) NOT IN ($placeholders)",
			periodId,
			*codes.toTypedArray(),
		)
	}

	fun confirmPeriod(id: Long, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_kpi_period
			SET status = 'CONFIRMED', confirmed_at = ?, confirmed_by = ?, confirmed_name = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'DRAFT'
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	fun reopenPeriod(id: Long, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_kpi_period
			SET status = 'DRAFT', confirmed_at = NULL, confirmed_by = NULL, confirmed_name = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'CONFIRMED'
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	private val indicatorSelect = """
		SELECT code, name, unit_code, unit_label, multiplier, rate_scale, direction, enabled,
			sort_order, description, calc_proc, formula_rev
		FROM lmn_qc_kpi_indicator
	""".trimIndent()

	fun listEnabledIndicators(): List<IndicatorRow> =
		jdbc.query(
			"$indicatorSelect WHERE enabled = 1 ORDER BY sort_order ASC, code ASC",
			{ rs, _ -> mapIndicator(rs) },
		)

	fun listAllIndicators(): List<IndicatorRow> =
		jdbc.query(
			"$indicatorSelect ORDER BY sort_order ASC, code ASC",
			{ rs, _ -> mapIndicator(rs) },
		)

	fun findIndicator(code: String): IndicatorRow? =
		jdbc.query(
			"$indicatorSelect WHERE code = ?",
			{ rs, _ -> mapIndicator(rs) },
			code.trim().uppercase(),
		).firstOrNull()

	fun countValuesByIndicator(code: String): Int =
		jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_kpi_value WHERE indicator_code = ?",
			Int::class.java,
			code.trim().uppercase(),
		) ?: 0

	/** 事务由 [com.ljq.nursing.modules.qc.application.QcKpiService.deleteIndicator] 承担。 */
	fun deleteIndicator(code: String): Int {
		val c = code.trim().uppercase()
		jdbc.update("DELETE FROM lmn_qc_kpi_target WHERE indicator_code = ?", c)
		return jdbc.update("DELETE FROM lmn_qc_kpi_indicator WHERE code = ?", c)
	}

	fun upsertIndicator(
		code: String,
		name: String,
		unitCode: String,
		unitLabel: String,
		multiplier: BigDecimal,
		rateScale: Int,
		direction: String,
		enabled: Boolean,
		sortOrder: Int,
		description: String?,
		calcProc: String,
		bumpFormulaRev: Boolean,
		actor: AuditActor,
	) {
		val existing = findIndicator(code)
		val nextRev = when {
			existing == null -> 1
			bumpFormulaRev -> existing.formulaRev + 1
			else -> existing.formulaRev
		}
		jdbc.update(
			"""
			INSERT INTO lmn_qc_kpi_indicator (
				code, name, unit_code, unit_label, multiplier, rate_scale, direction, enabled, sort_order,
				description, calc_proc, formula_rev,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			ON DUPLICATE KEY UPDATE
				name = VALUES(name),
				unit_code = VALUES(unit_code),
				unit_label = VALUES(unit_label),
				multiplier = VALUES(multiplier),
				rate_scale = VALUES(rate_scale),
				direction = VALUES(direction),
				enabled = VALUES(enabled),
				sort_order = VALUES(sort_order),
				description = VALUES(description),
				calc_proc = VALUES(calc_proc),
				formula_rev = ${if (bumpFormulaRev) "formula_rev + 1" else "VALUES(formula_rev)"},
				update_time = VALUES(create_time),
				update_by = VALUES(create_by),
				update_name = VALUES(create_name)
			""".trimIndent(),
			code.trim().uppercase(),
			name,
			unitCode,
			unitLabel,
			multiplier,
			rateScale,
			direction,
			if (enabled) 1 else 0,
			sortOrder,
			description,
			calcProc,
			nextRev,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	/**
	 * 调用核算过程；时间半开区间 [from, to)。
	 * 过程名仅允许标识符；结果列：indicator_code, numerator, denominator。
	 */
	fun updatePeriodFacts(periodId: Long, factsJson: String, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_kpi_period
			SET facts_json = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			factsJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			periodId,
		)

	fun listValues(periodId: Long): List<ValueRow> =
		jdbc.query(
			"""
			SELECT id, period_id, indicator_code, indicator_name, numerator, denominator, rate, unit,
				source, auto_numerator, auto_denominator, target_value, alert,
				calc_status, error_message, formula_rev, note
			FROM lmn_qc_kpi_value WHERE period_id = ? ORDER BY indicator_code
			""".trimIndent(),
			{ rs, _ -> mapValue(rs) },
			periodId,
		)

	fun upsertValue(
		periodId: Long,
		indicatorCode: String,
		indicatorName: String,
		numerator: BigDecimal,
		denominator: BigDecimal,
		rate: BigDecimal?,
		unit: String,
		source: String,
		autoNumerator: BigDecimal?,
		autoDenominator: BigDecimal?,
		targetValue: BigDecimal?,
		alert: Int,
		calcStatus: String,
		errorMessage: String?,
		formulaRev: Int?,
		note: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			INSERT INTO lmn_qc_kpi_value (
				period_id, indicator_code, indicator_name, numerator, denominator, rate, unit, source,
				auto_numerator, auto_denominator, target_value, alert, calc_status, error_message, formula_rev, note,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			ON DUPLICATE KEY UPDATE
				indicator_name = VALUES(indicator_name),
				numerator = VALUES(numerator),
				denominator = VALUES(denominator),
				rate = VALUES(rate),
				unit = VALUES(unit),
				source = VALUES(source),
				auto_numerator = VALUES(auto_numerator),
				auto_denominator = VALUES(auto_denominator),
				target_value = VALUES(target_value),
				alert = VALUES(alert),
				calc_status = VALUES(calc_status),
				error_message = VALUES(error_message),
				formula_rev = VALUES(formula_rev),
				note = VALUES(note),
				update_time = VALUES(create_time),
				update_by = VALUES(create_by),
				update_name = VALUES(create_name)
			""".trimIndent(),
			periodId,
			indicatorCode,
			indicatorName,
			numerator,
			denominator,
			rate,
			unit,
			source,
			autoNumerator,
			autoDenominator,
			targetValue,
			alert,
			calcStatus,
			errorMessage,
			formulaRev,
			note,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	fun findTarget(indicatorCode: String, wardCode: String?): TargetRow? {
		val ward = wardCode?.trim()?.ifBlank { null }
		if (ward != null) {
			val row = jdbc.query(
				"""
				SELECT id, indicator_code, ward_code, target_value, enabled, remark
				FROM lmn_qc_kpi_target
				WHERE indicator_code = ? AND ward_code = ? AND enabled = 1
				""".trimIndent(),
				{ rs, _ -> mapTarget(rs) },
				indicatorCode,
				ward,
			).firstOrNull()
			if (row != null) return row
		}
		return jdbc.query(
			"""
			SELECT id, indicator_code, ward_code, target_value, enabled, remark
			FROM lmn_qc_kpi_target
			WHERE indicator_code = ? AND ward_code IS NULL AND enabled = 1
			""".trimIndent(),
			{ rs, _ -> mapTarget(rs) },
			indicatorCode,
		).firstOrNull()
	}

	fun listTargets(): List<TargetRow> =
		jdbc.query(
			"""
			SELECT id, indicator_code, ward_code, target_value, enabled, remark
			FROM lmn_qc_kpi_target ORDER BY indicator_code, ward_code IS NOT NULL, ward_code
			""".trimIndent(),
			{ rs, _ -> mapTarget(rs) },
		)

	fun upsertTarget(
		indicatorCode: String,
		wardCode: String?,
		targetValue: BigDecimal,
		remark: String?,
		actor: AuditActor,
	) {
		val ward = wardCode?.trim()?.ifBlank { null }
		if (ward != null) {
			// 病区目标：唯一键 (indicator_code,ward_code) 原子 upsert，避免先查后写竞态
			jdbc.update(
				"""
				INSERT INTO lmn_qc_kpi_target (
					indicator_code, ward_code, target_value, enabled, remark,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, 1, ?, ?, ?, ?)
				ON DUPLICATE KEY UPDATE
					target_value = VALUES(target_value),
					remark = VALUES(remark),
					enabled = 1,
					update_time = VALUES(create_time),
					update_by = VALUES(create_by),
					update_name = VALUES(create_name)
				""".trimIndent(),
				indicatorCode,
				ward,
				targetValue,
				remark,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
			)
			return
		}
		// 全院默认（ward_code IS NULL）：唯一键允许多 NULL，先更新；插入撞键转更新
		val updated = jdbc.update(
			"""
			UPDATE lmn_qc_kpi_target
			SET target_value = ?, remark = ?, enabled = 1,
				update_time = ?, update_by = ?, update_name = ?
			WHERE indicator_code = ? AND ward_code IS NULL
			""".trimIndent(),
			targetValue,
			remark,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			indicatorCode,
		)
		if (updated > 0) return
		try {
			jdbc.update(
				"""
				INSERT INTO lmn_qc_kpi_target (
					indicator_code, ward_code, target_value, enabled, remark,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, 1, ?, ?, ?, ?)
				""".trimIndent(),
				indicatorCode,
				ward,
				targetValue,
				remark,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
			)
		} catch (ex: DuplicateKeyException) {
			jdbc.update(
				"""
				UPDATE lmn_qc_kpi_target
				SET target_value = ?, remark = ?, enabled = 1,
					update_time = ?, update_by = ?, update_name = ?
				WHERE indicator_code = ? AND ward_code IS NULL
				""".trimIndent(),
				targetValue,
				remark,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				indicatorCode,
			)
		}
	}

	/**
	 * 已确认超标关注。
	 * @param minRangeFrom 区间起点下限（含）；空则不限
	 */
	fun listConfirmedAlerts(
		wardCodes: Collection<String>?,
		scopeAll: Boolean,
		minRangeFrom: java.time.LocalDate?,
	): List<AlertRow> {
		val sql = StringBuilder(
			"""
			SELECT v.id AS value_id, p.id AS period_id, p.period_type, p.period_key, p.ward_code, p.ward_name,
				v.indicator_code, v.indicator_name, v.rate, v.unit, v.target_value,
				v.numerator, v.denominator
			FROM lmn_qc_kpi_value v
			INNER JOIN lmn_qc_kpi_period p ON p.id = v.period_id
			WHERE v.alert = 1 AND p.status = 'CONFIRMED'
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		if (minRangeFrom != null) {
			sql.append(" AND p.range_from >= ?")
			args += java.sql.Date.valueOf(minRangeFrom)
		}
		if (!scopeAll) {
			val wards = wardCodes.orEmpty().filter { it.isNotBlank() }
			if (wards.isEmpty()) return emptyList()
			sql.append(" AND UPPER(p.ward_code) IN (${wards.joinToString(",") { "?" }})")
			args.addAll(wards.map { it.uppercase() })
		}
		sql.append(" ORDER BY p.range_from DESC, p.period_type ASC, p.ward_code, v.indicator_code")
		return jdbc.query(sql.toString(), { rs, _ ->
			AlertRow(
				valueId = rs.getLong("value_id"),
				periodId = rs.getLong("period_id"),
				periodType = rs.getString("period_type"),
				periodKey = rs.getString("period_key"),
				wardCode = rs.getString("ward_code"),
				wardName = rs.getString("ward_name"),
				indicatorCode = rs.getString("indicator_code"),
				indicatorName = rs.getString("indicator_name"),
				rate = rs.getBigDecimal("rate"),
				unit = rs.getString("unit"),
				targetValue = rs.getBigDecimal("target_value"),
				numerator = rs.getBigDecimal("numerator") ?: BigDecimal.ZERO,
				denominator = rs.getBigDecimal("denominator") ?: BigDecimal.ZERO,
			)
		}, *args.toTypedArray())
	}

	/**
	 * 实际占用床日：住院区间与统计月相交的**含首尾**日历日数（同日进出计 1）。
	 * 日期统一按 Asia/Shanghai（会话时区 → +08:00）。
	 */
	fun findWardName(wardCode: String): String? =
		jdbc.query(
			"SELECT name FROM lmn_sys_dept WHERE code = ? OR his_code = ? LIMIT 1",
			{ rs, _ -> rs.getString("name") },
			wardCode.trim(),
			wardCode.trim(),
		).firstOrNull()

	private fun mapPeriod(rs: ResultSet) = PeriodRow(
		id = rs.getLong("id"),
		periodType = rs.getString("period_type"),
		periodKey = rs.getString("period_key"),
		rangeFrom = rs.getDate("range_from").toLocalDate(),
		rangeTo = rs.getDate("range_to").toLocalDate(),
		wardCode = rs.getString("ward_code"),
		wardName = rs.getString("ward_name"),
		status = rs.getString("status"),
		indicatorCodesJson = rs.getString("indicator_codes") ?: "[]",
		remark = rs.getString("remark"),
		confirmedAt = rs.getTimestamp("confirmed_at")?.toInstant(),
		confirmedBy = rs.getString("confirmed_by"),
		confirmedName = rs.getString("confirmed_name"),
		createTime = rs.getTimestamp("create_time").toInstant(),
		updateTime = rs.getTimestamp("update_time")?.toInstant(),
	)

	private fun mapValue(rs: ResultSet) = ValueRow(
		id = rs.getLong("id"),
		periodId = rs.getLong("period_id"),
		indicatorCode = rs.getString("indicator_code"),
		indicatorName = rs.getString("indicator_name"),
		numerator = rs.getBigDecimal("numerator") ?: BigDecimal.ZERO,
		denominator = rs.getBigDecimal("denominator") ?: BigDecimal.ZERO,
		rate = rs.getBigDecimal("rate"),
		unit = rs.getString("unit"),
		source = rs.getString("source"),
		autoNumerator = rs.getBigDecimal("auto_numerator"),
		autoDenominator = rs.getBigDecimal("auto_denominator"),
		targetValue = rs.getBigDecimal("target_value"),
		alert = rs.getInt("alert"),
		calcStatus = rs.getString("calc_status") ?: "OK",
		errorMessage = rs.getString("error_message"),
		formulaRev = rs.getObject("formula_rev")?.let { (it as Number).toInt() },
		note = rs.getString("note"),
	)

	private fun mapIndicator(rs: ResultSet) = IndicatorRow(
		code = rs.getString("code"),
		name = rs.getString("name"),
		unitCode = rs.getString("unit_code"),
		unitLabel = rs.getString("unit_label"),
		multiplier = rs.getBigDecimal("multiplier") ?: BigDecimal.ONE,
		rateScale = rs.getInt("rate_scale"),
		direction = rs.getString("direction") ?: "DOWN",
		enabled = rs.getInt("enabled"),
		sortOrder = rs.getInt("sort_order"),
		description = rs.getString("description"),
		calcProc = rs.getString("calc_proc")?.trim().orEmpty().ifBlank { "usp_qc_kpi_calc" },
		formulaRev = rs.getInt("formula_rev"),
	)

	private fun mapTarget(rs: ResultSet) = TargetRow(
		id = rs.getLong("id"),
		indicatorCode = rs.getString("indicator_code"),
		wardCode = rs.getString("ward_code"),
		targetValue = rs.getBigDecimal("target_value") ?: BigDecimal.ZERO,
		enabled = rs.getInt("enabled"),
		remark = rs.getString("remark"),
	)
}
