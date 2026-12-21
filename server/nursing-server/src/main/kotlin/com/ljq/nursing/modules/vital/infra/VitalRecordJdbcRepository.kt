package com.ljq.nursing.modules.vital.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate

/**
 * 体温单保存记录（总表）。
 *
 * 一个逻辑记录（同一时点体征 / 同一天日项目）只有一条总表：
 * 每次保存更新总表并覆盖项表（`lmn_vital_item` 按 `group_id` 关联），
 * `items_json` 始终是当前版快照；`ca_sign_json` 第三方 CA 签名结果预留位。
 */
@Repository
class VitalRecordJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: String,
		val groupId: String,
		val visitId: Long,
		val cureNo: String,
		val patientId: String,
		val wardCode: String?,
		val recordKind: String,
		val recordTime: Instant,
		val recordDate: LocalDate?,
		/** SLOT 录入模式：ROUTINE|FREE|H24；DAY 为空 */
		val entryMode: String?,
		val itemsJson: String,
		val caSignJson: String?,
		val createTime: Instant?,
		val createName: String?,
	)

	/**
	 * 取同一逻辑记录的总表 group_id；没有则返回 null（调用方生成新 group_id）。
	 * SLOT 按时点，DAY 按日期（record_time 固定当日 00:00）。
	 */
	fun findGroupId(
		cureNo: String,
		recordKind: String,
		recordTime: Instant,
	): String? =
		jdbc.query(
			"""
			SELECT group_id
			FROM lmn_vital_record
			WHERE cure_no = ? AND record_kind = ? AND record_time = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> rs.getString("group_id") },
			cureNo.trim(),
			recordKind,
			Timestamp.from(recordTime),
		).firstOrNull()

	/** 有则更新总表（覆盖快照），无则新增。返回 group_id。 */
	fun upsert(
		groupId: String,
		visitId: Long,
		cureNo: String,
		patientId: String,
		wardCode: String?,
		recordKind: String,
		recordTime: Instant,
		recordDate: LocalDate?,
		entryMode: String?,
		itemsJson: String,
		actor: AuditActor,
	): String {
		val gid = groupId.trim()
		require(gid.isNotEmpty()) { "group_id required" }
		val existing = findGroupId(cureNo, recordKind, recordTime)
		if (existing != null) {
			jdbc.update(
				"""
				UPDATE lmn_vital_record
				SET patient_id = ?, ward_code = ?, record_date = ?, entry_mode = ?, items_json = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE group_id = ?
				""".trimIndent(),
				patientId,
				wardCode?.trim()?.ifBlank { null },
				recordDate?.let { java.sql.Date.valueOf(it) },
				entryMode?.trim()?.ifBlank { null },
				itemsJson,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				gid,
			)
			return existing
		}
		val id = TimeOrderedUuid.next()
		jdbc.update(
			"""
			INSERT INTO lmn_vital_record (
				id, group_id, visit_id, cure_no, patient_id, ward_code,
				record_kind, record_time, record_date, entry_mode, items_json, ca_sign_json,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,NULL,?,?,?)
			""".trimIndent(),
			id,
			gid,
			visitId,
			cureNo.trim(),
			patientId,
			wardCode?.trim()?.ifBlank { null },
			recordKind,
			Timestamp.from(recordTime),
			recordDate?.let { java.sql.Date.valueOf(it) },
			entryMode?.trim()?.ifBlank { null },
			itemsJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
		return gid
	}

	fun findByGroupId(cureNo: String, groupId: String): Row? =
		jdbc.query(
			"""
			SELECT id, group_id, visit_id, cure_no, patient_id, ward_code,
				record_kind, record_time, record_date, entry_mode, items_json, ca_sign_json,
				create_time, create_name
			FROM lmn_vital_record
			WHERE cure_no = ? AND group_id = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			cureNo.trim(),
			groupId.trim(),
		).firstOrNull()

	/** [fromInclusive, toExclusive) 内的保存记录，按时间倒序。 */
	fun listInRange(
		cureNo: String,
		fromInclusive: Instant,
		toExclusive: Instant,
	): List<Row> =
		jdbc.query(
			"""
			SELECT id, group_id, visit_id, cure_no, patient_id, ward_code,
				record_kind, record_time, record_date, entry_mode, items_json, ca_sign_json,
				create_time, create_name
			FROM lmn_vital_record
			WHERE cure_no = ? AND record_time >= ? AND record_time < ?
			ORDER BY record_time DESC, create_time DESC, id DESC
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			cureNo.trim(),
			Timestamp.from(fromInclusive),
			Timestamp.from(toExclusive),
		)

	private fun mapRow(rs: ResultSet) = Row(
		id = rs.getString("id"),
		groupId = rs.getString("group_id"),
		visitId = rs.getLong("visit_id"),
		cureNo = rs.getString("cure_no"),
		patientId = rs.getString("patient_id"),
		wardCode = rs.getString("ward_code"),
		recordKind = rs.getString("record_kind"),
		recordTime = rs.getTimestamp("record_time").toInstant(),
		recordDate = rs.getDate("record_date")?.toLocalDate(),
		entryMode = rs.getString("entry_mode"),
		itemsJson = rs.getString("items_json"),
		caSignJson = rs.getString("ca_sign_json"),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		createName = rs.getString("create_name"),
	)
}
