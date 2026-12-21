package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class QcCheckAssigneeTplJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class TplRow(
		val id: Long,
		val name: String,
		val remark: String?,
		val createTime: Instant?,
		val updateTime: Instant?,
	)

	data class ItemRow(
		val id: Long,
		val tplId: Long,
		val wardCode: String,
		val assigneeEmpNo: String,
		val assigneeName: String,
		val sortOrder: Int,
	)

	fun list(): List<TplRow> {
		val sql = """
			SELECT id, name, remark, create_time, update_time
			FROM lmn_qc_check_assignee_tpl
			ORDER BY update_time DESC, id DESC
		""".trimIndent()
		return jdbc.query(sql) { rs, _ -> mapTpl(rs) }
	}

	fun findById(id: Long): TplRow? {
		val sql = """
			SELECT id, name, remark, create_time, update_time
			FROM lmn_qc_check_assignee_tpl WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapTpl(rs) }, id).firstOrNull()
	}

	fun findByName(name: String): TplRow? {
		val sql = """
			SELECT id, name, remark, create_time, update_time
			FROM lmn_qc_check_assignee_tpl WHERE name = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapTpl(rs) }, name).firstOrNull()
	}

	fun countItems(tplId: Long): Int {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_check_assignee_tpl_item WHERE tpl_id = ?",
			Int::class.java,
			tplId,
		) ?: 0
	}

	fun listItems(tplId: Long): List<ItemRow> {
		val sql = """
			SELECT id, tpl_id, ward_code, assignee_emp_no, assignee_name, sort_order
			FROM lmn_qc_check_assignee_tpl_item
			WHERE tpl_id = ?
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapItem(rs) }, tplId)
	}

	fun insert(name: String, remark: String?, actor: AuditActor): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_check_assignee_tpl (
				name, remark, create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setString(1, name)
			ps.setString(2, remark)
			ps.setTimestamp(3, Timestamp.from(actor.at))
			ps.setString(4, actor.empNo)
			ps.setString(5, actor.name)
		}
	}

	fun updateMeta(id: Long, name: String, remark: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_assignee_tpl
			SET name = ?, remark = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			remark,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun deleteById(id: Long) {
		jdbc.update("DELETE FROM lmn_qc_check_assignee_tpl WHERE id = ?", id)
	}

	fun deleteItems(tplId: Long) {
		jdbc.update("DELETE FROM lmn_qc_check_assignee_tpl_item WHERE tpl_id = ?", tplId)
	}

	fun insertItem(
		tplId: Long,
		wardCode: String,
		assigneeEmpNo: String,
		assigneeName: String,
		sortOrder: Int,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_check_assignee_tpl_item (
				tpl_id, ward_code, assignee_emp_no, assignee_name, sort_order,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setLong(1, tplId)
			ps.setString(2, wardCode)
			ps.setString(3, assigneeEmpNo)
			ps.setString(4, assigneeName)
			ps.setInt(5, sortOrder)
			ps.setTimestamp(6, Timestamp.from(actor.at))
			ps.setString(7, actor.empNo)
			ps.setString(8, actor.name)
		}
	}

	private fun mapTpl(rs: ResultSet) = TplRow(
		id = rs.getLong("id"),
		name = rs.getString("name"),
		remark = rs.getString("remark"),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		updateTime = rs.getTimestamp("update_time")?.toInstant(),
	)

	private fun mapItem(rs: ResultSet) = ItemRow(
		id = rs.getLong("id"),
		tplId = rs.getLong("tpl_id"),
		wardCode = rs.getString("ward_code"),
		assigneeEmpNo = rs.getString("assignee_emp_no"),
		assigneeName = rs.getString("assignee_name"),
		sortOrder = rs.getInt("sort_order"),
	)
}
