package com.ljq.nursing.modules.critical.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.visit.VisitStatuses
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

/**
 * 危急值仓储（lmn_critical_value）：HIS 入站唯一落库点。
 * 状态复用 [WorkStatus]：-1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废。
 * 终态不被 HIS 重推覆盖（幂等键 critical_id）。
 */
@Repository
class CriticalValueJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class CriticalValueRow(
		val id: String,
		val criticalId: String,
		val kind: String,
		val status: Int,
		val patientId: String,
		val visitId: String?,
		val cureNo: String,
		val wardCode: String?,
		val itemCode: String?,
		val itemName: String?,
		val resultValue: String?,
		val resultUnit: String?,
		val criticalLevel: String?,
		val applyNo: String?,
		val notifyRemark: String?,
		val reportTime: Instant?,
		val dueTime: Instant?,
		val signOffAt: Instant?,
		val signOffBy: String?,
		val signOffName: String?,
		val payload: String?,
		/** 弹窗回填：床号 / 姓名 / 责护工号（无 join 的查询为空） */
		val bedNo: String? = null,
		val patientName: String? = null,
		val dutyNurseEmpNo: String? = null,
	)

	data class CriticalInsert(
		val criticalId: String,
		val kind: String,
		val patientId: String,
		val visitId: String?,
		val cureNo: String,
		val wardCode: String?,
		val itemCode: String?,
		val itemName: String?,
		val resultValue: String?,
		val resultUnit: String?,
		val criticalLevel: String?,
		val applyNo: String?,
		val notifyRemark: String?,
		val reportTime: Instant,
		val dueTime: Instant?,
		val sourceEvent: String?,
		val payload: String?,
	)

	enum class UpsertResult { CREATED, UPDATED, SKIPPED }

	private val selectCols = """
		id, critical_id, kind, status, patient_id, visit_id, cure_no, ward_code,
		item_code, item_name, result_value, result_unit, critical_level, apply_no,
		notify_remark, report_time, due_time, sign_off_time, sign_off_by, sign_off_name, payload
	""".trimIndent()

	fun findByCriticalId(criticalId: String): CriticalValueRow? {
		val key = criticalId.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"SELECT $selectCols FROM lmn_critical_value WHERE critical_id = ? LIMIT 1",
			{ rs, _ -> mapRow(rs) },
			key,
		).firstOrNull()
	}

	fun findById(id: String): CriticalValueRow? {
		val key = id.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"SELECT $selectCols FROM lmn_critical_value WHERE id = ? LIMIT 1",
			{ rs, _ -> mapRow(rs) },
			key,
		).firstOrNull()
	}

	/** 病人危急值记录（只读，报告时间倒序）。 */
	fun findByCureNo(cureNo: String, limit: Int = 50): List<CriticalValueRow> {
		val key = cureNo.trim()
		if (key.isEmpty()) return emptyList()
		return jdbc.query(
			"""
			SELECT $selectCols FROM lmn_critical_value
			WHERE cure_no = ?
			ORDER BY report_time DESC, create_time DESC
			LIMIT ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			key,
			limit.coerceIn(1, 200),
		)
	}

	/**
	 * 强制弹窗查询：病区内开放（status = -1）危急值。
	 * 带床号/姓名/责护工号；按报告时间正序（先报先签收）。
	 * 归属过滤（责护=本人，无责护全员）在应用层做——SQL 只取病区开放集，量小。
	 */
	fun findOpenAlertsByWardKeys(wardKeys: Collection<String>, limit: Int = 50): List<CriticalValueRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val wardCodes = resolveWardCodes(keys)
		if (wardCodes.isEmpty()) return emptyList()
		val keyPh = wardCodes.joinToString(",") { "?" }
		val args = mutableListOf<Any>()
		args.addAll(wardCodes)
		args.add(limit.coerceIn(1, 200))
		val sql = """
			SELECT
				c.id, c.critical_id, c.kind, c.status, c.patient_id, c.visit_id, c.cure_no, c.ward_code,
				c.item_code, c.item_name, c.result_value, c.result_unit, c.critical_level, c.apply_no,
				c.notify_remark, c.report_time, c.due_time, c.sign_off_time, c.sign_off_by, c.sign_off_name, c.payload,
				v.bed_no AS bed_no, p.name AS patient_name, v.duty_nurse_emp_no AS duty_nurse_emp_no
			FROM lmn_critical_value c
			INNER JOIN lmn_visit v ON v.cure_no = c.cure_no
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($keyPh)
				AND v.status IN (${VisitStatuses.ON_BED_SQL_IN})
				AND c.status = ${WorkStatus.PENDING}
			ORDER BY c.report_time ASC, c.create_time ASC
			LIMIT ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs, withPatient = true) }, *args.toTypedArray())
	}

	/**
	 * 病区键（科室 code / his_code）解析为可落到 lmn_visit.ward_code 的集合。
	 * 原 SQL 用 LEFT JOIN 三列 OR 匹配；先解析成集合再 IN，避免 JOIN 导致索引失效，语义不变。
	 */
	private fun resolveWardCodes(keys: List<String>): List<String> {
		if (keys.isEmpty()) return emptyList()
		val ph = keys.joinToString(",") { "?" }
		val args = keys + keys
		val matched = jdbc.query(
			"""
			SELECT code, his_code FROM lmn_sys_dept
			WHERE type = 'WARD' AND enabled = 1
				AND (code IN ($ph) OR his_code IN ($ph))
			""".trimIndent(),
			{ rs, _ -> listOfNotNull(rs.getString("code"), rs.getString("his_code")) },
			*args.toTypedArray(),
		).flatten()
		return (keys + matched).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
	}

	/**
	 * HIS 危急值入站：按 critical_id 幂等写入。
	 * 开放态（-1）才更新；已签收/已作废等终态返回 SKIPPED，不回退临床结论。
	 */
	fun upsertExternal(value: CriticalInsert, actor: AuditActor): UpsertResult {
		val criticalId = value.criticalId.trim()
		if (criticalId.isEmpty()) return UpsertResult.SKIPPED
		var existing = findByCriticalId(criticalId)
		if (existing == null) {
			try {
				insert(value.copy(criticalId = criticalId), actor)
				return UpsertResult.CREATED
			} catch (_: DuplicateKeyException) {
				// 并发重推撞 uk_lmn_critical_value_critical_id：回读后按开放/终态分流
				existing = findByCriticalId(criticalId) ?: return UpsertResult.SKIPPED
			}
		}
		if (existing.status != WorkStatus.PENDING) return UpsertResult.SKIPPED
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			UPDATE lmn_critical_value SET
				kind = ?, patient_id = ?, visit_id = ?, cure_no = ?, ward_code = ?,
				item_code = ?, item_name = ?, result_value = ?, result_unit = ?, critical_level = ?,
				apply_no = ?, notify_remark = ?, report_time = ?, due_time = ?,
				source_event = ?, payload = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1
			""".trimIndent(),
			value.kind,
			value.patientId,
			value.visitId,
			value.cureNo,
			value.wardCode,
			value.itemCode,
			value.itemName,
			value.resultValue,
			value.resultUnit,
			value.criticalLevel,
			value.applyNo,
			value.notifyRemark,
			Timestamp.from(value.reportTime),
			value.dueTime?.let { Timestamp.from(it) },
			value.sourceEvent,
			value.payload,
			now,
			actor.empNo,
			actor.name,
			existing.id,
		)
		return UpsertResult.UPDATED
	}

	/** 签收：仅开放态（-1 → 1）；返回影响行数，0 表示已被他人签收或作废。 */
	fun signOff(id: String, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_critical_value SET
				status = 1, sign_off_time = ?, sign_off_by = ?, sign_off_name = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1
			""".trimIndent(),
			now,
			actor.empNo,
			actor.name,
			now,
			actor.empNo,
			actor.name,
			id.trim(),
		)
	}

	/**
	 * HIS 作废：未签收（-1 → 2）、已签收（1 → 4）各走一次。
	 * 终态（2/4）不重复覆盖。返回受影响行数。
	 */
	fun cancelByCriticalId(criticalId: String, actor: AuditActor): Int {
		val key = criticalId.trim()
		if (key.isEmpty()) return 0
		val now = Timestamp.from(actor.at)
		val unsigned = jdbc.update(
			"""
			UPDATE lmn_critical_value SET
				status = 2, update_time = ?, update_by = ?, update_name = ?
			WHERE critical_id = ? AND status = -1
			""".trimIndent(),
			now,
			actor.empNo,
			actor.name,
			key,
		)
		val signed = jdbc.update(
			"""
			UPDATE lmn_critical_value SET
				status = 4, update_time = ?, update_by = ?, update_name = ?
			WHERE critical_id = ? AND status = 1
			""".trimIndent(),
			now,
			actor.empNo,
			actor.name,
			key,
		)
		return unsigned + signed
	}

	private fun insert(value: CriticalInsert, actor: AuditActor) {
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_critical_value (
				id, critical_id, kind, status, patient_id, visit_id, cure_no, ward_code,
				item_code, item_name, result_value, result_unit, critical_level, apply_no,
				notify_remark, report_time, due_time, source_event, payload,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			TimeOrderedUuid.next(),
			value.criticalId,
			value.kind,
			WorkStatus.PENDING,
			value.patientId,
			value.visitId,
			value.cureNo,
			value.wardCode,
			value.itemCode,
			value.itemName,
			value.resultValue,
			value.resultUnit,
			value.criticalLevel,
			value.applyNo,
			value.notifyRemark,
			Timestamp.from(value.reportTime),
			value.dueTime?.let { Timestamp.from(it) },
			value.sourceEvent,
			value.payload,
			now,
			actor.empNo,
			actor.name,
		)
	}

	private fun mapRow(rs: ResultSet, withPatient: Boolean = false): CriticalValueRow = CriticalValueRow(
		id = rs.getString("id"),
		criticalId = rs.getString("critical_id"),
		kind = rs.getString("kind") ?: "LAB",
		status = rs.getInt("status"),
		patientId = rs.getString("patient_id") ?: "",
		visitId = rs.getString("visit_id"),
		cureNo = rs.getString("cure_no"),
		wardCode = rs.getString("ward_code"),
		itemCode = rs.getString("item_code"),
		itemName = rs.getString("item_name"),
		resultValue = rs.getString("result_value"),
		resultUnit = rs.getString("result_unit"),
		criticalLevel = rs.getString("critical_level"),
		applyNo = rs.getString("apply_no"),
		notifyRemark = rs.getString("notify_remark"),
		reportTime = rs.getTimestamp("report_time")?.toInstant(),
		dueTime = rs.getTimestamp("due_time")?.toInstant(),
		signOffAt = rs.getTimestamp("sign_off_time")?.toInstant(),
		signOffBy = rs.getString("sign_off_by"),
		signOffName = rs.getString("sign_off_name"),
		payload = rs.getString("payload"),
		bedNo = if (withPatient) rs.getString("bed_no") else null,
		patientName = if (withPatient) rs.getString("patient_name") else null,
		dutyNurseEmpNo = if (withPatient) rs.getString("duty_nurse_emp_no") else null,
	)
}
