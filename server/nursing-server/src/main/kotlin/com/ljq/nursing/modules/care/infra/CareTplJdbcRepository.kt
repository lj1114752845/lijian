package com.ljq.nursing.modules.care.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

@Repository
class CareTplJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class TplRow(
		val code: String,
		val name: String,
		val memo: String?,
		val wardScope: String,
		val enabled: Int,
		val sortNo: Int,
	)

	data class ItemRow(
		val id: String,
		val tplCode: String,
		val itemCode: String,
		val itemName: String,
		val freq: String?,
		val execType: String,
		val execRef: String?,
		val execAction: String?,
		val autoExec: Int,
		val execLimit: Int?,
		val evidenceReqs: String?,
		val beforeComplete: String?,
		val enabled: Int,
		val sortNo: Int,
	)

	fun listTpls(): List<TplRow> =
		jdbc.query(
			"""
			SELECT code, name, memo, ward_scope, enabled, sort_no
			FROM lmn_care_tpl
			ORDER BY sort_no, code
			""".trimIndent(),
		) { rs, _ ->
			TplRow(
				code = rs.getString("code"),
				name = rs.getString("name"),
				memo = rs.getString("memo"),
				wardScope = rs.getString("ward_scope") ?: "*",
				enabled = rs.getInt("enabled"),
				sortNo = rs.getInt("sort_no"),
			)
		}

	fun findTpl(code: String): TplRow? =
		jdbc.query(
			"""
			SELECT code, name, memo, ward_scope, enabled, sort_no
			FROM lmn_care_tpl WHERE code = ?
			""".trimIndent(),
			{ rs, _ ->
				TplRow(
					code = rs.getString("code"),
					name = rs.getString("name"),
					memo = rs.getString("memo"),
					wardScope = rs.getString("ward_scope") ?: "*",
					enabled = rs.getInt("enabled"),
					sortNo = rs.getInt("sort_no"),
				)
			},
			code,
		).firstOrNull()

	fun insertTpl(row: TplRow, actor: AuditActor) {
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_care_tpl (
				code, name, memo, ward_scope, enabled, sort_no,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			row.code, row.name, row.memo, row.wardScope, row.enabled, row.sortNo,
			now, actor.empNo, actor.name,
		)
	}

	fun updateTpl(row: TplRow, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_care_tpl SET name=?, memo=?, ward_scope=?, enabled=?, sort_no=?,
				update_time=?, update_by=?, update_name=?
			WHERE code=?
			""".trimIndent(),
			row.name, row.memo, row.wardScope, row.enabled, row.sortNo,
			Timestamp.from(actor.at), actor.empNo, actor.name, row.code,
		)
	}

	fun updateTplStatus(code: String, enabled: Int, actor: AuditActor) {
		jdbc.update(
			"UPDATE lmn_care_tpl SET enabled=?, update_time=?, update_by=?, update_name=? WHERE code=?",
			enabled, Timestamp.from(actor.at), actor.empNo, actor.name, code,
		)
	}

	fun countPlans(tplCode: String): Int =
		jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_care_plan WHERE tpl_code=?",
			Int::class.java,
			tplCode,
		) ?: 0

	fun deleteItemsByTpl(tplCode: String) {
		jdbc.update("DELETE FROM lmn_care_tpl_item WHERE tpl_code=?", tplCode)
	}

	fun deleteTpl(code: String) {
		jdbc.update("DELETE FROM lmn_care_tpl WHERE code=?", code)
	}

	fun listItems(tplCode: String): List<ItemRow> =
		jdbc.query(
			"""
			SELECT id, tpl_code, item_code, item_name, freq, exec_type, exec_ref, exec_action, auto_exec,
				exec_limit, evidence_reqs, before_complete, enabled, sort_no
			FROM lmn_care_tpl_item WHERE tpl_code=?
			ORDER BY sort_no, item_code
			""".trimIndent(),
			{ rs, _ -> mapItem(rs) },
			tplCode,
		)

	fun findItem(id: String): ItemRow? =
		jdbc.query(
			"""
			SELECT id, tpl_code, item_code, item_name, freq, exec_type, exec_ref, exec_action, auto_exec,
				exec_limit, evidence_reqs, before_complete, enabled, sort_no
			FROM lmn_care_tpl_item WHERE id=?
			""".trimIndent(),
			{ rs, _ -> mapItem(rs) },
			id,
		).firstOrNull()

	fun findItemByCode(tplCode: String, itemCode: String): ItemRow? =
		jdbc.query(
			"""
			SELECT id, tpl_code, item_code, item_name, freq, exec_type, exec_ref, exec_action, auto_exec,
				exec_limit, evidence_reqs, before_complete, enabled, sort_no
			FROM lmn_care_tpl_item WHERE tpl_code=? AND item_code=?
			""".trimIndent(),
			{ rs, _ -> mapItem(rs) },
			tplCode,
			itemCode,
		).firstOrNull()

	fun insertItem(row: ItemRow, actor: AuditActor) {
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_care_tpl_item (
				id, tpl_code, item_code, item_name, freq, exec_type, exec_ref, exec_action, auto_exec,
				exec_limit, evidence_reqs, before_complete, enabled, sort_no, create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			row.id, row.tplCode, row.itemCode, row.itemName, row.freq,
			row.execType, row.execRef, row.execAction, row.autoExec,
			row.execLimit, row.evidenceReqs, row.beforeComplete,
			row.enabled, row.sortNo, now, actor.empNo, actor.name,
		)
	}

	fun updateItem(row: ItemRow, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_care_tpl_item SET item_code=?, item_name=?, freq=?,
				exec_type=?, exec_ref=?, exec_action=?, auto_exec=?,
				exec_limit=?, evidence_reqs=?, before_complete=?,
				enabled=?, sort_no=?, update_time=?, update_by=?, update_name=?
			WHERE id=? AND tpl_code=?
			""".trimIndent(),
			row.itemCode, row.itemName, row.freq,
			row.execType, row.execRef, row.execAction, row.autoExec,
			row.execLimit, row.evidenceReqs, row.beforeComplete,
			row.enabled, row.sortNo, Timestamp.from(actor.at), actor.empNo, actor.name,
			row.id, row.tplCode,
		)
	}

	fun deleteItem(id: String, tplCode: String) {
		jdbc.update("DELETE FROM lmn_care_tpl_item WHERE id=? AND tpl_code=?", id, tplCode)
	}

	private fun mapItem(rs: java.sql.ResultSet): ItemRow {
		val limitObj = rs.getObject("exec_limit")
		return ItemRow(
			id = rs.getString("id"),
			tplCode = rs.getString("tpl_code"),
			itemCode = rs.getString("item_code"),
			itemName = rs.getString("item_name"),
			freq = rs.getString("freq"),
			execType = rs.getString("exec_type") ?: "patrol",
			execRef = rs.getString("exec_ref"),
			execAction = rs.getString("exec_action"),
			autoExec = rs.getInt("auto_exec"),
			execLimit = (limitObj as? Number)?.toInt(),
			evidenceReqs = rs.getString("evidence_reqs"),
			beforeComplete = rs.getString("before_complete"),
			enabled = rs.getInt("enabled"),
			sortNo = rs.getInt("sort_no"),
		)
	}
}
