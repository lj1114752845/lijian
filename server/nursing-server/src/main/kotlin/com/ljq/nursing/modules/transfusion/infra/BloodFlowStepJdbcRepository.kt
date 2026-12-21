package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp

@Repository
class BloodFlowStepJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class StepRow(
		val id: String,
		val category: String,
		val flowVersion: Int,
		val action: String,
		val actionName: String,
		val stepType: String,
		/** 独立入口：不参与主链推进，由页面按钮单独触发（可与文书/执行类型组合）。 */
		val isEntry: Boolean,
		val sortNo: Int,
		val required: Boolean,
		val enabled: Boolean,
		val hisWriteback: Boolean,
		val scanJson: String?,
		val uiOptions: String?,
	)

	data class Upsert(
		val category: String = "BLOOD",
		val flowVersion: Int = 1,
		val action: String,
		val actionName: String,
		val stepType: String,
		val isEntry: Boolean = false,
		val sortNo: Int,
		val required: Boolean,
		val enabled: Boolean,
		val hisWriteback: Boolean,
		val scanJson: String?,
		val uiOptions: String?,
		val name: String? = null,
		val remark: String? = null,
		/** 传 id 时按行更新（支持改动作编码），否则按 category + flow_version + action 新增。 */
		val id: String? = null,
	)

	private val cols = """
		id, category, flow_version, action, action_name, step_type, is_entry, sort_no,
		required, enabled, his_writeback, scan_json, ui_options
	""".trimIndent()

	/** 输血流程固定 category=BLOOD，按版本维护一套动态动作链。 */
	fun list(category: String = "BLOOD", flowVersion: Int = 1): List<StepRow> =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_flow_step WHERE category = ? AND flow_version = ? ORDER BY sort_no",
			{ rs, _ -> map(rs) },
			category,
			flowVersion,
		)

	fun listAll(category: String = "BLOOD", flowVersion: Int = 1): List<StepRow> = list(category, flowVersion)

	fun findByAction(category: String, flowVersion: Int, action: String): StepRow? =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_flow_step WHERE category = ? AND flow_version = ? AND action = ?",
			{ rs, _ -> map(rs) },
			category, flowVersion, action.trim().uppercase(),
		).firstOrNull()

	fun findById(id: String): StepRow? =
		jdbc.query("SELECT $cols FROM lmn_blood_flow_step WHERE id = ?", { rs, _ -> map(rs) }, id.trim())
			.firstOrNull()

	fun isSheetReferenced(sheetCode: String): Boolean {
		val code = sheetCode.trim()
		if (code.isEmpty()) return false
		val count = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_blood_flow_step WHERE JSON_UNQUOTE(JSON_EXTRACT(ui_options, '$.sheetCode')) = ?",
			Int::class.java,
			code,
		)
		return (count ?: 0) > 0
	}

	fun referencedSheetCodes(): Set<String> = jdbc.queryForList(
		"""
		SELECT JSON_UNQUOTE(JSON_EXTRACT(ui_options, '$.sheetCode'))
		FROM lmn_blood_flow_step
		WHERE JSON_EXTRACT(ui_options, '$.sheetCode') IS NOT NULL
		""".trimIndent(),
		String::class.java,
	).mapNotNull { it?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }.toSet()

	fun deleteById(id: String): Int =
		jdbc.update("DELETE FROM lmn_blood_flow_step WHERE id = ?", id.trim())

	fun upsert(row: Upsert, actor: AuditActor): String {
		val existing = row.id?.trim()?.takeIf { it.isNotEmpty() }?.let { findById(it) }
			?: findByAction(row.category, row.flowVersion, row.action)
		val now = Timestamp.from(actor.at)
		if (existing == null) {
			val id = TimeOrderedUuid.next()
			jdbc.update(
				"""
				INSERT INTO lmn_blood_flow_step (
					id, category, flow_version, action, action_name, step_type, is_entry, sort_no,
					required, enabled, his_writeback, scan_json, ui_options,
					name, remark, create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
				id, row.category, row.flowVersion, row.action.trim().uppercase(),
				row.actionName.trim(), row.stepType.trim().uppercase(), if (row.isEntry) 1 else 0, row.sortNo,
				if (row.required) 1 else 0, if (row.enabled) 1 else 0, if (row.hisWriteback) 1 else 0,
				row.scanJson, row.uiOptions,
				row.name?.trim(), row.remark?.trim(), now, actor.empNo, actor.name,
			)
			return id
		}
		jdbc.update(
			"""
			UPDATE lmn_blood_flow_step SET
				flow_version = ?, action = ?, action_name = ?, step_type = ?, is_entry = ?, sort_no = ?,
				required = ?, enabled = ?, his_writeback = ?, scan_json = ?, ui_options = ?,
				name = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			row.flowVersion, row.action.trim().uppercase(),
			row.actionName.trim(), row.stepType.trim().uppercase(), if (row.isEntry) 1 else 0, row.sortNo,
			if (row.required) 1 else 0, if (row.enabled) 1 else 0, if (row.hisWriteback) 1 else 0,
			row.scanJson, row.uiOptions,
			row.name?.trim(), row.remark?.trim(),
			now, actor.empNo, actor.name, existing.id,
		)
		return existing.id
	}

	private fun map(rs: ResultSet): StepRow =
		StepRow(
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
			hisWriteback = rs.getInt("his_writeback") == 1,
			scanJson = rs.getString("scan_json"),
			uiOptions = rs.getString("ui_options"),
		)
}
