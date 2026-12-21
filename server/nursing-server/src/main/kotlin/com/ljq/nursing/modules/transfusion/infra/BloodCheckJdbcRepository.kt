package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.transfusion.application.BloodCheckStatuses
import com.ljq.nursing.modules.transfusion.application.BloodCheckTypes
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class BloodCheckJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class CheckRow(
		val id: String,
		val transfusionId: String,
		val bagId: String,
		val checkType: String,
		/** 结论码：-1 待核对 / 1 已核对 / 5 未通过（可重做）/ 2 已取消。 */
		val status: Int,
		val cureNo: String,
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val title: String,
		val barcode: String?,
		val issueNo: String?,
		val checkBy: String?,
		val checkName: String?,
		val otherBy: String?,
		val otherName: String?,
		val checkTime: Instant?,
		val result: String?,
		val remark: String?,
		val proofJson: String?,
		val planTime: Instant?,
		val dueTime: Instant?,
		val endedAt: Instant?,
	)

	data class Insert(
		val transfusionId: String,
		val bagId: String,
		val checkType: String,
		val status: Int = BloodCheckStatuses.PENDING,
		val cureNo: String,
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val title: String,
		val barcode: String?,
		val issueNo: String?,
		val planTime: Instant? = null,
		val dueTime: Instant? = null,
	)

	private val cols = """
		id, transfusion_id, bag_id, check_type, status, cure_no, patient_id, visit_id, ward_code,
		title, barcode, issue_no, check_by, check_name, other_by, other_name,
		check_time, result, remark, proof_json, plan_time, due_time, ended_at
	""".trimIndent()

	fun findById(id: String): CheckRow? =
		jdbc.query("SELECT $cols FROM lmn_blood_check WHERE id = ?", { rs, _ -> map(rs) }, id.trim())
			.firstOrNull()

	fun findByBagAndType(bagId: String, checkType: String): CheckRow? =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_check WHERE bag_id = ? AND check_type = ? LIMIT 1",
			{ rs, _ -> map(rs) },
			bagId.trim(),
			checkType.trim().uppercase(),
		).firstOrNull()

	fun listByBag(bagId: String): List<CheckRow> =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_check WHERE bag_id = ? ORDER BY create_time ASC",
			{ rs, _ -> map(rs) },
			bagId.trim(),
		)

	fun listByWard(wardKeys: Collection<String>, status: Int?, checkType: String?, limit: Int = 200): List<CheckRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val args = mutableListOf<Any>()
		val ph = keys.joinToString(",") { "?" }
		args.addAll(keys)
		// 转科改造（方案B）：病区+在院合并进同一 EXISTS，按病人当前就诊病区过滤。
		val sql = StringBuilder(
			"SELECT $cols FROM lmn_blood_check c WHERE EXISTS (" +
				" SELECT 1 FROM lmn_visit v" +
				" WHERE v.cure_no = c.cure_no COLLATE utf8mb4_unicode_ci" +
				" AND v.ward_code IN ($ph)" +
				" AND v.status IN (${VisitStatuses.ON_BED_SQL_IN}))",
		)
		appendFilters(sql, args, status, checkType)
		sql.append(" ORDER BY CASE WHEN status = ${BloodCheckStatuses.PENDING} THEN 0 ELSE 1 END, plan_time IS NULL, plan_time ASC, create_time ASC LIMIT ?")
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	fun listByCure(cureNo: String, status: Int?, checkType: String?, limit: Int = 100): List<CheckRow> {
		val args = mutableListOf<Any>(cureNo.trim())
		val sql = StringBuilder("SELECT $cols FROM lmn_blood_check WHERE cure_no = ?")
		appendFilters(sql, args, status, checkType)
		sql.append(" ORDER BY CASE WHEN status = ${BloodCheckStatuses.PENDING} THEN 0 ELSE 1 END, plan_time IS NULL, plan_time ASC, create_time ASC LIMIT ?")
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	fun insert(row: Insert, actor: AuditActor): String {
		val id = TimeOrderedUuid.next()
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_blood_check (
				id, transfusion_id, bag_id, check_type, status, cure_no, patient_id, visit_id, ward_code,
				title, barcode, issue_no, plan_time, due_time,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			id,
			row.transfusionId,
			row.bagId,
			row.checkType.trim().uppercase(),
			row.status,
			row.cureNo.trim(),
			row.patientId.trim(),
			row.visitId?.trim()?.takeIf { it.isNotEmpty() },
			row.wardCode?.trim()?.takeIf { it.isNotEmpty() },
			row.title.take(200),
			row.barcode?.trim()?.takeIf { it.isNotEmpty() },
			row.issueNo?.trim()?.takeIf { it.isNotEmpty() },
			row.planTime?.let { Timestamp.from(it) },
			row.dueTime?.let { Timestamp.from(it) },
			now, actor.empNo, actor.name,
		)
		return id
	}

	fun upsertIssue(row: Insert, actor: AuditActor): Pair<String, Boolean> {
		val existing = findByBagAndType(row.bagId, row.checkType)
		if (existing == null) return insert(row, actor) to true
		if (!BloodCheckStatuses.canComplete(existing.status)) return existing.id to false
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			UPDATE lmn_blood_check SET
				title = ?, barcode = ?, issue_no = ?,
				plan_time = ?, due_time = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN (${BloodCheckStatuses.PENDING}, ${BloodCheckStatuses.SKIPPED})
			""".trimIndent(),
			row.title.take(200),
			row.barcode?.trim()?.takeIf { it.isNotEmpty() },
			row.issueNo?.trim()?.takeIf { it.isNotEmpty() },
			row.planTime?.let { Timestamp.from(it) },
			row.dueTime?.let { Timestamp.from(it) },
			now, actor.empNo, actor.name, existing.id,
		)
		return existing.id to false
	}

	fun markDone(
		id: String,
		actor: AuditActor,
		checkBy: String,
		checkName: String?,
		otherBy: String?,
		otherName: String?,
		proofJson: String?,
		result: String = "PASS",
		remark: String? = null,
	): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_blood_check SET
				status = ${BloodCheckStatuses.DONE}, check_by = ?, check_name = ?, other_by = ?, other_name = ?,
				check_time = ?, result = ?, remark = ?, proof_json = ?, ended_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN (${BloodCheckStatuses.PENDING}, ${BloodCheckStatuses.SKIPPED})
			""".trimIndent(),
			checkBy, checkName, otherBy, otherName, now, result, remark, proofJson, now,
			now, actor.empNo, actor.name, id.trim(),
		)
	}

	fun markFailed(id: String, actor: AuditActor, remark: String): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_check SET status = ${BloodCheckStatuses.SKIPPED}, result = 'FAIL', remark = ?,
				ended_at = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodCheckStatuses.PENDING}
			""".trimIndent(),
			remark.take(500), Timestamp.from(actor.at), Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun cancelOpen(id: String, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_check SET status = ${BloodCheckStatuses.CANCELLED}, update_time = ?, update_by = ?, update_name = ? WHERE id = ? AND status = ${BloodCheckStatuses.PENDING}",
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	private fun appendFilters(sql: StringBuilder, args: MutableList<Any>, status: Int?, checkType: String?) {
		status?.let {
			sql.append(" AND status = ?")
			args.add(it)
		}
		checkType?.trim()?.takeIf { it.isNotEmpty() }?.let {
			sql.append(" AND check_type = ?")
			args.add(it.uppercase())
		}
	}

	private fun map(rs: ResultSet): CheckRow =
		CheckRow(
			id = rs.getString("id"),
			transfusionId = rs.getString("transfusion_id"),
			bagId = rs.getString("bag_id"),
			checkType = rs.getString("check_type"),
			status = rs.getInt("status"),
			cureNo = rs.getString("cure_no"),
			patientId = rs.getString("patient_id"),
			visitId = rs.getString("visit_id"),
			wardCode = rs.getString("ward_code"),
			title = rs.getString("title"),
			barcode = rs.getString("barcode"),
			issueNo = rs.getString("issue_no"),
			checkBy = rs.getString("check_by"),
			checkName = rs.getString("check_name"),
			otherBy = rs.getString("other_by"),
			otherName = rs.getString("other_name"),
			checkTime = rs.getTimestamp("check_time")?.toInstant(),
			result = rs.getString("result"),
			remark = rs.getString("remark"),
			proofJson = rs.getString("proof_json"),
			planTime = rs.getTimestamp("plan_time")?.toInstant(),
			dueTime = rs.getTimestamp("due_time")?.toInstant(),
			endedAt = rs.getTimestamp("ended_at")?.toInstant(),
		)
}
