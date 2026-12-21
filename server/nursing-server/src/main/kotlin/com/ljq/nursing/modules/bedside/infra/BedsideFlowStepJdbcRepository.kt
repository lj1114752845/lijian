package com.ljq.nursing.modules.bedside.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp

@Repository
class BedsideFlowStepJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Upsert(
		val category: String,
		val flowVersion: Int = 1,
		val action: String,
		val actionName: String,
		val stepType: String,
		val isEntry: Boolean = false,
		val sortNo: Int,
		val required: Boolean,
		val enabled: Boolean,
		val scanJson: String?,
		val uiOptions: String?,
		val hisWriteback: Boolean = false,
		val name: String? = null,
		val remark: String? = null,
		/** 传 id 时按行更新（支持改动作编码），否则按 category + flow_version + action 新增。 */
		val id: String? = null,
	)

	private val cols = """
		id, category, flow_version, action, action_name, step_type, is_entry, sort_no,
		required, enabled, scan_json, ui_options, his_writeback, name, remark,
		create_time, update_time
	""".trimIndent()

	fun list(category: String, flowVersion: Int): List<BedsideFlowStepRow> =
		jdbc.query(
			"""
			SELECT $cols FROM lmn_bedside_flow_step
			WHERE category = ? AND flow_version = ?
			ORDER BY sort_no
			""".trimIndent(),
			{ rs, _ -> map(rs) },
			category.trim().uppercase(),
			flowVersion,
		)

	fun listForMaintain(category: String?, flowVersion: Int?): List<BedsideFlowStepRow> {
		val sql = StringBuilder("SELECT $cols FROM lmn_bedside_flow_step WHERE 1=1")
		val args = mutableListOf<Any>()
		category?.trim()?.takeIf { it.isNotEmpty() }?.let {
			sql.append(" AND category = ?")
			args += it.uppercase()
		}
		flowVersion?.let {
			sql.append(" AND flow_version = ?")
			args += it
		}
		sql.append(" ORDER BY category ASC, flow_version ASC, sort_no ASC")
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	fun findById(id: String): BedsideFlowStepRow? {
		val key = id.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"SELECT $cols FROM lmn_bedside_flow_step WHERE id = ?",
			{ rs, _ -> map(rs) },
			key,
		).firstOrNull()
	}

	fun upsert(row: Upsert, actor: AuditActor): String {
		val existing = row.id?.trim()?.takeIf { it.isNotEmpty() }?.let { findById(it) }
			?: findByAction(row.category, row.flowVersion, row.action)
		val now = Timestamp.from(actor.at)
		if (existing == null) {
			val id = TimeOrderedUuid.next()
			jdbc.update(
				"""
				INSERT INTO lmn_bedside_flow_step (
					id, category, flow_version, action, action_name, step_type, is_entry, sort_no,
					required, enabled, scan_json, ui_options, his_writeback,
					name, remark, create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
				id,
				row.category.trim().uppercase(),
				row.flowVersion,
				row.action.trim().uppercase(),
				row.actionName.trim(),
				row.stepType.trim().uppercase(),
				if (row.isEntry) 1 else 0,
				row.sortNo,
				if (row.required) 1 else 0,
				if (row.enabled) 1 else 0,
				row.scanJson,
				row.uiOptions,
				if (row.hisWriteback) 1 else 0,
				row.name?.trim(),
				row.remark?.trim(),
				now,
				actor.empNo,
				actor.name,
			)
			return id
		}
		jdbc.update(
			"""
			UPDATE lmn_bedside_flow_step SET
				flow_version = ?, action = ?, action_name = ?, step_type = ?, is_entry = ?, sort_no = ?,
				required = ?, enabled = ?, scan_json = ?, ui_options = ?, his_writeback = ?,
				name = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			row.flowVersion,
			row.action.trim().uppercase(),
			row.actionName.trim(),
			row.stepType.trim().uppercase(),
			if (row.isEntry) 1 else 0,
			row.sortNo,
			if (row.required) 1 else 0,
			if (row.enabled) 1 else 0,
			row.scanJson,
			row.uiOptions,
			if (row.hisWriteback) 1 else 0,
			row.name?.trim(),
			row.remark?.trim(),
			now,
			actor.empNo,
			actor.name,
			existing.id,
		)
		return existing.id
	}

	fun isSheetReferenced(sheetCode: String): Boolean {
		val code = sheetCode.trim()
		if (code.isEmpty()) return false
		val count = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_bedside_flow_step WHERE JSON_UNQUOTE(JSON_EXTRACT(ui_options, '$.sheetCode')) = ?",
			Int::class.java,
			code,
		)
		return (count ?: 0) > 0
	}

	fun referencedSheetCodes(): Set<String> = jdbc.queryForList(
		"""
		SELECT JSON_UNQUOTE(JSON_EXTRACT(ui_options, '$.sheetCode'))
		FROM lmn_bedside_flow_step
		WHERE JSON_EXTRACT(ui_options, '$.sheetCode') IS NOT NULL
		""".trimIndent(),
		String::class.java,
	).mapNotNull { it?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }.toSet()

	fun delete(id: String): Int = jdbc.update("DELETE FROM lmn_bedside_flow_step WHERE id = ?", id.trim())

	fun exists(category: String, flowVersion: Int, action: String): Boolean =
		findByAction(category, flowVersion, action) != null

	fun findByAction(category: String, flowVersion: Int, action: String): BedsideFlowStepRow? =
		jdbc.query(
			"""
			SELECT $cols FROM lmn_bedside_flow_step
			WHERE category = ? AND flow_version = ? AND action = ?
			""".trimIndent(),
			{ rs, _ -> map(rs) },
			category.trim().uppercase(),
			flowVersion,
			action.trim().uppercase(),
		).firstOrNull()

	private fun map(rs: ResultSet) = BedsideFlowStepRow(
		id = rs.getString("id"),
		category = rs.getString("category"),
		flowVersion = rs.getInt("flow_version"),
		action = rs.getString("action"),
		actionName = rs.getString("action_name"),
		stepType = rs.getString("step_type"),
		isEntry = rs.getInt("is_entry") == 1,
		sortNo = rs.getInt("sort_no"),
		required = rs.getInt("required") == 1,
		enabled = rs.getInt("enabled") == 1,
		scanJson = rs.getString("scan_json"),
		uiOptions = rs.getString("ui_options"),
		hisWriteback = rs.getInt("his_writeback") == 1,
		name = rs.getString("name"),
		remark = rs.getString("remark"),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		updateTime = rs.getTimestamp("update_time")?.toInstant(),
	)
}
