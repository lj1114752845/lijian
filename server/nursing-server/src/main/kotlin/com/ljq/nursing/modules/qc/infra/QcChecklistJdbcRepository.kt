package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class QcChecklistJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class ChecklistRow(
		val id: Long,
		val code: String,
		val name: String,
		val mode: String,
		val standardRef: String?,
		val description: String?,
		val enabled: Boolean,
		val createTime: Instant?,
		val updateTime: Instant?,
	)

	data class ItemRow(
		val id: Long,
		val checklistId: Long,
		val content: String,
		val itemRole: String,
		val maxScore: Int,
		val required: Boolean,
		val evidenceReqs: String?,
		val sortOrder: Int,
	)

	fun list(enabledOnly: Boolean?): List<ChecklistRow> {
		val sql = StringBuilder(
			"""
			SELECT id, code, name, mode, standard_ref, description, enabled,
				create_time, update_time
			FROM lmn_qc_checklist
			WHERE 1=1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (enabledOnly == true) {
			sql.append(" AND enabled = 1")
		}
		sql.append(" ORDER BY mode ASC, code ASC, id ASC")
		return jdbc.query(sql.toString(), { rs, _ -> mapChecklist(rs) }, *args.toTypedArray())
	}

	fun findById(id: Long): ChecklistRow? {
		val sql = """
			SELECT id, code, name, mode, standard_ref, description, enabled,
				create_time, update_time
			FROM lmn_qc_checklist WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapChecklist(rs) }, id).firstOrNull()
	}

	fun findByIds(ids: Collection<Long>): List<ChecklistRow> {
		val keys = ids.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT id, code, name, mode, standard_ref, description, enabled,
				create_time, update_time
			FROM lmn_qc_checklist
			WHERE id IN ($placeholders)
			ORDER BY id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapChecklist(rs) }, *keys.toTypedArray())
	}

	fun findByCode(code: String): ChecklistRow? {
		val sql = """
			SELECT id, code, name, mode, standard_ref, description, enabled,
				create_time, update_time
			FROM lmn_qc_checklist WHERE code = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapChecklist(rs) }, code).firstOrNull()
	}

	fun countItems(checklistId: Long): Int {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_checklist_item WHERE checklist_id = ?",
			Int::class.java,
			checklistId,
		) ?: 0
	}

	fun countItemsByChecklistIds(ids: Collection<Long>): Map<Long, Int> {
		val keys = ids.distinct()
		if (keys.isEmpty()) return emptyMap()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT checklist_id, COUNT(1) AS item_count
			FROM lmn_qc_checklist_item
			WHERE checklist_id IN ($placeholders)
			GROUP BY checklist_id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> rs.getLong("checklist_id") to rs.getInt("item_count") }, *keys.toTypedArray())
			.associate { it }
	}

	fun listItems(checklistId: Long): List<ItemRow> {
		val sql = """
			SELECT id, checklist_id, content, item_role, max_score, required, evidence_reqs, sort_order
			FROM lmn_qc_checklist_item
			WHERE checklist_id = ?
			ORDER BY sort_order ASC, id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapItem(rs) }, checklistId)
	}

	fun listItemsByChecklistIds(ids: Collection<Long>): List<ItemRow> {
		val keys = ids.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT id, checklist_id, content, item_role, max_score, required, evidence_reqs, sort_order
			FROM lmn_qc_checklist_item
			WHERE checklist_id IN ($placeholders)
			ORDER BY checklist_id ASC, sort_order ASC, id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapItem(rs) }, *keys.toTypedArray())
	}

	fun findItemById(id: Long): ItemRow? {
		val sql = """
			SELECT id, checklist_id, content, item_role, max_score, required, evidence_reqs, sort_order
			FROM lmn_qc_checklist_item WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapItem(rs) }, id)
			.firstOrNull()
	}

	fun insert(
		code: String,
		name: String,
		mode: String,
		standardRef: String?,
		description: String?,
		enabled: Boolean,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_checklist (
				code, name, mode, standard_ref, description, enabled,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setString(1, code)
			ps.setString(2, name)
			ps.setString(3, mode)
			ps.setString(4, standardRef)
			ps.setString(5, description)
			ps.setInt(6, if (enabled) 1 else 0)
			ps.setTimestamp(7, Timestamp.from(actor.at))
			ps.setString(8, actor.empNo)
			ps.setString(9, actor.name)
		}
	}

	fun update(
		id: Long,
		code: String,
		name: String,
		mode: String,
		standardRef: String?,
		description: String?,
		enabled: Boolean,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_checklist
			SET code = ?, name = ?, mode = ?, standard_ref = ?, description = ?, enabled = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			code,
			name,
			mode,
			standardRef,
			description,
			if (enabled) 1 else 0,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun deleteItemsNotIn(checklistId: Long, keepIds: Collection<Long>) {
		if (keepIds.isEmpty()) {
			jdbc.update("DELETE FROM lmn_qc_checklist_item WHERE checklist_id = ?", checklistId)
			return
		}
		val placeholders = keepIds.joinToString(",") { "?" }
		val args = mutableListOf<Any>(checklistId)
		args.addAll(keepIds)
		jdbc.update(
			"DELETE FROM lmn_qc_checklist_item WHERE checklist_id = ? AND id NOT IN ($placeholders)",
			*args.toTypedArray(),
		)
	}

	fun insertItem(
		checklistId: Long,
		content: String,
		itemRole: String,
		maxScore: Int,
		required: Boolean,
		evidenceReqs: String?,
		sortOrder: Int,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_checklist_item (
				checklist_id, content, item_role, max_score, required, evidence_reqs, sort_order,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setLong(1, checklistId)
			ps.setString(2, content)
			ps.setString(3, itemRole)
			ps.setInt(4, maxScore)
			ps.setInt(5, if (required) 1 else 0)
			ps.setString(6, evidenceReqs)
			ps.setInt(7, sortOrder)
			ps.setTimestamp(8, Timestamp.from(actor.at))
			ps.setString(9, actor.empNo)
			ps.setString(10, actor.name)
		}
	}

	fun updateItem(
		id: Long,
		content: String,
		itemRole: String,
		maxScore: Int,
		required: Boolean,
		evidenceReqs: String?,
		sortOrder: Int,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_checklist_item
			SET content = ?, item_role = ?, max_score = ?, required = ?, evidence_reqs = ?, sort_order = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			content,
			itemRole,
			maxScore,
			if (required) 1 else 0,
			evidenceReqs,
			sortOrder,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun countPlansUsing(checklistId: Long): Int {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_check_plan WHERE checklist_id = ?",
			Int::class.java,
			checklistId,
		) ?: 0
	}

	fun deleteById(id: Long) {
		jdbc.update("DELETE FROM lmn_qc_checklist WHERE id = ?", id)
	}

	private fun mapChecklist(rs: ResultSet) = ChecklistRow(
		id = rs.getLong("id"),
		code = rs.getString("code"),
		name = rs.getString("name"),
		mode = rs.getString("mode"),
		standardRef = rs.getString("standard_ref"),
		description = rs.getString("description"),
		enabled = rs.getInt("enabled") == 1,
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		updateTime = rs.getTimestamp("update_time")?.toInstant(),
	)

	private fun mapItem(rs: ResultSet) = ItemRow(
		id = rs.getLong("id"),
		checklistId = rs.getLong("checklist_id"),
		content = rs.getString("content"),
		itemRole = rs.getString("item_role") ?: "INSPECT",
		maxScore = rs.getInt("max_score"),
		required = rs.getInt("required") == 1,
		evidenceReqs = rs.getString("evidence_reqs"),
		sortOrder = rs.getInt("sort_order"),
	)
}
