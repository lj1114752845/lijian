package com.ljq.nursing.modules.auth.infra

import com.ljq.nursing.modules.auth.api.dto.LoginLogRowVo
import com.ljq.nursing.modules.auth.domain.LoginClientInfo
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

@Repository
class LoginLogJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun insert(userId: Long, empNo: String, userName: String, at: Instant, client: LoginClientInfo) {
		try {
			jdbc.update(
				"""
				INSERT INTO lmn_sys_login_log (
					user_id, emp_no, user_name, login_time,
					client_ip, forwarded_for, user_agent,
					device_type, client_channel, os_name, browser_name, device_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
				userId,
				empNo,
				userName,
				Timestamp.from(at),
				client.clientIp,
				client.forwardedFor,
				client.userAgent,
				client.deviceType,
				client.clientChannel,
				client.osName,
				client.browserName,
				client.deviceName,
			)
		} catch (ex: Exception) {
			log.warn("写入登录日志失败 user={} : {}", empNo, ex.message)
		}
	}

	fun count(
		empNo: String?,
		userName: String?,
		clientChannel: String?,
		deviceType: String?,
		from: Instant?,
		to: Instant?,
	): Long {
		val (where, args) = buildWhere(empNo, userName, clientChannel, deviceType, from, to)
		val sql = "SELECT COUNT(1) FROM lmn_sys_login_log$where"
		return jdbc.queryForObject(sql, Long::class.java, *args.toTypedArray()) ?: 0L
	}

	fun page(
		empNo: String?,
		userName: String?,
		clientChannel: String?,
		deviceType: String?,
		from: Instant?,
		to: Instant?,
		offset: Int,
		limit: Int,
	): List<LoginLogRowVo> {
		val (where, args) = buildWhere(empNo, userName, clientChannel, deviceType, from, to)
		val sql =
			"""
			SELECT id, user_id, emp_no, user_name, login_time,
				client_ip, client_channel, device_type, os_name, browser_name, device_name, user_agent
			FROM lmn_sys_login_log
			$where
			ORDER BY login_time DESC, id DESC
			LIMIT ? OFFSET ?
			""".trimIndent()
		args += limit
		args += offset
		return jdbc.query(sql, ROW, *args.toTypedArray())
	}

	private fun buildWhere(
		empNo: String?,
		userName: String?,
		clientChannel: String?,
		deviceType: String?,
		from: Instant?,
		to: Instant?,
	): Pair<String, MutableList<Any>> {
		val clauses = ArrayList<String>()
		val args = ArrayList<Any>()
		val en = empNo?.trim().orEmpty()
		if (en.isNotEmpty()) {
			clauses += "emp_no LIKE ?"
			args += "%$en%"
		}
		val un = userName?.trim().orEmpty()
		if (un.isNotEmpty()) {
			clauses += "user_name LIKE ?"
			args += "%$un%"
		}
		val ch = clientChannel?.trim().orEmpty()
		if (ch.isNotEmpty()) {
			clauses += "client_channel = ?"
			args += ch.uppercase()
		}
		val dt = deviceType?.trim().orEmpty()
		if (dt.isNotEmpty()) {
			clauses += "device_type = ?"
			args += dt.uppercase()
		}
		if (from != null) {
			clauses += "login_time >= ?"
			args += Timestamp.from(from)
		}
		if (to != null) {
			clauses += "login_time <= ?"
			args += Timestamp.from(to)
		}
		val where = if (clauses.isEmpty()) "" else " WHERE " + clauses.joinToString(" AND ")
		return where to args
	}

	companion object {
		private val ROW = RowMapper { rs, _ ->
			LoginLogRowVo(
				id = rs.getLong("id"),
				userId = rs.getLong("user_id"),
				empNo = rs.getString("emp_no") ?: "",
				userName = rs.getString("user_name") ?: "",
				loginTime = rs.getTimestamp("login_time")?.toInstant() ?: Instant.EPOCH,
				clientIp = rs.getString("client_ip"),
				clientChannel = rs.getString("client_channel") ?: "",
				deviceType = rs.getString("device_type") ?: "",
				osName = rs.getString("os_name"),
				browserName = rs.getString("browser_name"),
				deviceName = rs.getString("device_name"),
				userAgent = rs.getString("user_agent"),
			)
		}
	}
}
