package com.ljq.nursing.modules.user.infra

import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.PreparedStatement
import java.sql.SQLException
import java.sql.Statement

/**
 * 插入后用 JDBC getGeneratedKeys 取自增主键（MySQL / OceanBase MySQL 模式）。
 * 唯一冲突（MySQL 1062）在回调内转成 [DuplicateKeyException]，避免落到「服务异常」。
 */
internal fun JdbcTemplate.insertWithIdentity(sql: String, bind: (PreparedStatement) -> Unit): Long {
	return execute(ConnectionCallback { con ->
		try {
			con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
				bind(ps)
				ps.executeUpdate()
				ps.generatedKeys.use { rs ->
					if (!rs.next()) throw IllegalStateException("新增未返回主键")
					rs.getLong(1)
				}
			}
		} catch (ex: SQLException) {
			if (isUniqueViolation(ex)) {
				throw DuplicateKeyException("唯一约束冲突", ex)
			}
			throw ex
		}
	})
}

internal fun isUniqueViolation(ex: SQLException): Boolean {
	var current: SQLException? = ex
	while (current != null) {
		if (current.errorCode == 1062) {
			return true
		}
		val sqlState = current.sqlState?.uppercase().orEmpty()
		if (sqlState == "23000" || sqlState.startsWith("23")) {
			val msg = current.message.orEmpty().lowercase()
			if (
				"唯一" in msg ||
				"unique" in msg ||
				"duplicate" in msg ||
				"primary" in msg ||
				"主键" in msg
			) {
				return true
			}
		}
		val msg = current.message.orEmpty().lowercase()
		if ("唯一" in msg || "unique constraint" in msg || "duplicate entry" in msg || "duplicate key" in msg) {
			return true
		}
		current = current.nextException
	}
	return false
}
