package com.ljq.nursing.modules.medteam.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.LocalDateTime

@Repository
class MedTeamJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class TeamRow(
		val id: Long,
		val code: String,
		val name: String,
		val wardCode: String,
		val enabled: Int,
		val remark: String?,
		val createTime: String?,
		val createName: String?,
		val updateTime: String?,
		val updateName: String?,
	)

	data class MemberRow(
		val id: Long,
		val teamId: Long,
		val userId: Long,
		val empNo: String,
		val name: String,
	)

	fun findByWardCodes(wardCodes: Collection<String>): List<TeamRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val placeholders = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT id, code, name, ward_code, enabled, remark,
				create_time, create_name, update_time, update_name
			FROM lmn_med_team
			WHERE ward_code IN ($placeholders)
			ORDER BY ward_code, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapTeam(rs) }, *wardCodes.toTypedArray())
	}

	fun findById(id: Long): TeamRow? {
		val sql = """
			SELECT id, code, name, ward_code, enabled, remark,
				create_time, create_name, update_time, update_name
			FROM lmn_med_team WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapTeam(rs) }, id).firstOrNull()
	}

	fun existsByCode(code: String): Boolean {
		val n = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_med_team WHERE code = ?",
			Int::class.javaObjectType,
			code,
		) ?: 0
		return n > 0
	}

	fun insert(
		code: String,
		name: String,
		wardCode: String,
		remark: String?,
		enabled: Int,
		actor: AuditActor,
	): Long {
		val now = LocalDateTime.now()
		val sql = """
			INSERT INTO lmn_med_team (
				code, name, ward_code, enabled, remark,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			var i = 1
			ps.setString(i++, code)
			ps.setString(i++, name)
			ps.setString(i++, wardCode)
			ps.setInt(i++, enabled)
			ps.setString(i++, remark)
			ps.setTimestamp(i++, Timestamp.valueOf(now))
			ps.setString(i++, actor.empNo)
			ps.setString(i, actor.name)
		}
	}

	fun update(id: Long, name: String, remark: String?, actor: AuditActor) {
		val now = LocalDateTime.now()
		jdbc.update(
			"""
			UPDATE lmn_med_team SET name = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name, remark, Timestamp.valueOf(now), actor.empNo, actor.name, id,
		)
	}

	fun updateStatus(id: Long, enabled: Int, actor: AuditActor) {
		val now = LocalDateTime.now()
		jdbc.update(
			"""
			UPDATE lmn_med_team SET enabled = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			enabled, Timestamp.valueOf(now), actor.empNo, actor.name, id,
		)
	}

	fun delete(id: Long) {
		jdbc.update("DELETE FROM lmn_med_team WHERE id = ?", id)
	}

	fun memberCounts(teamIds: Collection<Long>): Map<Long, Int> {
		if (teamIds.isEmpty()) return emptyMap()
		val placeholders = teamIds.joinToString(",") { "?" }
		val sql = """
			SELECT team_id, COUNT(1) AS cnt
			FROM lmn_med_team_member
			WHERE team_id IN ($placeholders)
			GROUP BY team_id
		""".trimIndent()
		val map = mutableMapOf<Long, Int>()
		jdbc.query(sql, { rs, _ ->
			map[rs.getLong("team_id")] = rs.getInt("cnt")
		}, *teamIds.toTypedArray())
		return map
	}

	fun findMembers(teamId: Long): List<MemberRow> {
		val sql = """
			SELECT m.id, m.team_id, m.user_id, u.emp_no, u.name
			FROM lmn_med_team_member m
			INNER JOIN lmn_sys_user u ON u.id = m.user_id
			WHERE m.team_id = ?
			ORDER BY u.emp_no, m.id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ ->
			MemberRow(
				id = rs.getLong("id"),
				teamId = rs.getLong("team_id"),
				userId = rs.getLong("user_id"),
				empNo = rs.getString("emp_no") ?: "",
				name = rs.getString("name") ?: "",
			)
		}, teamId)
	}

	fun replaceMembers(teamId: Long, userIds: List<Long>, actor: AuditActor) {
		jdbc.update("DELETE FROM lmn_med_team_member WHERE team_id = ?", teamId)
		if (userIds.isEmpty()) return
		val now = LocalDateTime.now()
		val sql = """
			INSERT INTO lmn_med_team_member (team_id, user_id, create_time, create_by, create_name)
			VALUES (?, ?, ?, ?, ?)
		""".trimIndent()
		jdbc.batchUpdate(sql, userIds.distinct().map { uid ->
			arrayOf(teamId, uid, Timestamp.valueOf(now), actor.empNo, actor.name)
		})
	}

	fun userScopeCodes(userId: Long): List<String> {
		return jdbc.query(
			"SELECT scope_code FROM lmn_sys_user_scope WHERE user_id = ?",
			{ rs, _ -> rs.getString(1) ?: "" },
			userId,
		).filter { it.isNotBlank() }
	}

	/** 批量拉用户病区 scope；返回 userId → scope_code 集合（已去空白）。 */
	fun userScopeCodesByUserIds(userIds: Collection<Long>): Map<Long, Set<String>> {
		val distinct = userIds.distinct()
		if (distinct.isEmpty()) return emptyMap()
		val placeholders = distinct.joinToString(",") { "?" }
		val sql = """
			SELECT user_id, scope_code
			FROM lmn_sys_user_scope
			WHERE user_id IN ($placeholders)
		""".trimIndent()
		val pairs = jdbc.query(sql, { rs, _ ->
			rs.getLong("user_id") to (rs.getString("scope_code")?.trim().orEmpty())
		}, *distinct.toTypedArray())
		val out = linkedMapOf<Long, MutableSet<String>>()
		for ((uid, code) in pairs) {
			if (code.isNotEmpty()) {
				out.getOrPut(uid) { linkedSetOf() }.add(code)
			}
		}
		return out
	}

	private fun mapTeam(rs: java.sql.ResultSet): TeamRow {
		return TeamRow(
			id = rs.getLong("id"),
			code = rs.getString("code") ?: "",
			name = rs.getString("name") ?: "",
			wardCode = rs.getString("ward_code") ?: "",
			enabled = rs.getInt("enabled"),
			remark = rs.getString("remark"),
			createTime = rs.getTimestamp("create_time")?.toLocalDateTime()?.toString(),
			createName = rs.getString("create_name"),
			updateTime = rs.getTimestamp("update_time")?.toLocalDateTime()?.toString(),
			updateName = rs.getString("update_name"),
		)
	}
}
