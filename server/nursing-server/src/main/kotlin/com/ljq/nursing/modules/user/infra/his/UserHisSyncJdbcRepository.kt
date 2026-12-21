package com.ljq.nursing.modules.user.infra.his

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.modules.user.infra.account.UserAccountJdbcRepository
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/** HIS 同步的账号写入。 */
@Repository
class UserHisSyncJdbcRepository(
	private val jdbc: JdbcTemplate,
	private val accounts: UserAccountJdbcRepository,
) {
	fun insertHis(
		empNo: String,
		name: String,
		passwordHash: String,
		defaultDeptId: Long?,
		phone: String?,
		jobTitle: String?,
		status: Int,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_user (
				emp_no, name, password_hash, status, reserved, phone, job_title, default_dept_id,
				account_realm, source, create_time, create_by, create_name
			)
			VALUES (?, ?, ?, ?, 0, ?, ?, ?, 'CLINICAL', 'HIS', ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, empNo)
			ps.setString(2, name)
			ps.setString(3, passwordHash)
			ps.setInt(4, status)
			ps.setString(5, phone)
			ps.setString(6, jobTitle)
			ps.setObject(7, defaultDeptId)
			ps.setTimestamp(8, Timestamp.from(actor.at))
			ps.setString(9, actor.empNo)
			ps.setString(10, actor.name)
		}
	}

	fun updateHisProfile(
		id: Long,
		name: String,
		defaultDeptId: Long?,
		phone: String?,
		jobTitle: String?,
		status: Int,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET name = ?, default_dept_id = ?, phone = ?, job_title = ?, status = ?, source = 'HIS',
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			defaultDeptId,
			phone,
			jobTitle,
			status,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	/**
	 * HIS 职工批量 upsert，返回工号（大写）→用户 id。
	 * 更新与插入分开批处理：更新分支绝不读写 password_hash，避免覆盖已改密码。
	 */
	fun upsertHis(
		inserts: Collection<UserJdbcRepository.HisInsert>,
		updates: Collection<UserJdbcRepository.HisProfileUpdate>,
		actor: AuditActor,
	): Map<String, Long> {
		val ids = updates.associate { it.empNo.uppercase() to it.id }.toMutableMap()
		val timestamp = Timestamp.from(actor.at)
		if (updates.isNotEmpty()) {
			jdbc.batchUpdate(
				"""
				UPDATE lmn_sys_user
				SET name = ?, default_dept_id = ?, phone = ?, job_title = ?, status = ?, source = 'HIS',
					update_time = ?, update_by = ?, update_name = ?
				WHERE id = ?
				""".trimIndent(),
				updates.map { row ->
					arrayOf<Any?>(
						row.name, row.defaultDeptId, row.phone, row.jobTitle, row.status,
						timestamp, actor.empNo, actor.name, row.id,
					)
				},
			)
		}
		if (inserts.isNotEmpty()) {
			jdbc.batchUpdate(
				"""
				INSERT INTO lmn_sys_user (
					emp_no, name, password_hash, status, reserved, phone, job_title, default_dept_id,
					account_realm, source, create_time, create_by, create_name
				)
				VALUES (?, ?, ?, ?, 0, ?, ?, ?, 'CLINICAL', 'HIS', ?, ?, ?)
				""".trimIndent(),
				inserts.map { row ->
					arrayOf<Any?>(
						row.empNo, row.name, row.passwordHash, row.status, row.phone, row.jobTitle,
						row.defaultDeptId, timestamp, actor.empNo, actor.name,
					)
				},
			)
			accounts.findByEmpNos(inserts.map { it.empNo }).forEach { ids[it.empNo.uppercase()] = it.id }
		}
		return ids
	}

	fun disableHisMissing(keepEmpNos: Collection<String>, actor: AuditActor): Int {
		if (keepEmpNos.isEmpty()) return 0
		val ph = keepEmpNos.joinToString(",") { "?" }
		val args = mutableListOf<Any>(Timestamp.from(actor.at), actor.empNo, actor.name)
		args.addAll(keepEmpNos)
		return jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET status = 0, update_time = ?, update_by = ?, update_name = ?
			WHERE source = 'HIS' AND account_realm = 'CLINICAL' AND reserved = 0 AND status = 1
				AND emp_no NOT IN ($ph)
			""".trimIndent(),
			*args.toTypedArray(),
		)
	}
}
