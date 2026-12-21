package com.ljq.nursing.common.db

/**
 * MySQL / OceanBase(MySQL 模式) 通用 LIMIT 片段。
 */
object SqlPaging {
	fun limitClause(offset: Int, limit: Int): String {
		require(offset >= 0) { "offset >= 0" }
		require(limit > 0) { "limit > 0" }
		return " LIMIT $limit OFFSET $offset "
	}
}
