package com.ljq.nursing.common.audit

import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

/** JDBC 时间读取：NULL / Unix epoch（1970）一律视为未设置。 */
object AuditTimes {
	fun read(rs: ResultSet, index: Int): Instant? {
		val ts: Timestamp = rs.getTimestamp(index) ?: return null
		if (rs.wasNull()) return null
		val instant = ts.toInstant()
		return if (instant.epochSecond <= 0L) null else instant
	}
}
