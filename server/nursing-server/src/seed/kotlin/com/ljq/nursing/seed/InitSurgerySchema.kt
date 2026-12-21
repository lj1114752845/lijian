package com.ljq.nursing.seed

/**
 * 初始化手术台账表 lmn_surgery。
 * 只影响 lmn_surgery；不动其它表。
 * 手术与护理任务的关联走规则派生（任务 payload 带 surgeryId/surgeryName），任务表无手术外键列。
 * **幂等且不清数据**：表已存在则跳过（脚本首句是 DROP，重跑会清空台账、自增 id 重排）；
 * 要重建表请用 createSheetTables。
 * 运行：gradlew initSurgerySchema
 */
object InitSurgerySchema {
	@JvmStatic
	fun main(args: Array<String>) {
		val script = InitSurgerySchema::class.java.getResource("/db/surgery-schema-mysql.sql")!!
			.readText(Charsets.UTF_8)
		SeedDb.open(InitSurgerySchema::class.java).use { conn ->
			conn.createStatement().use { st ->
				if (tableExists(conn, "lmn_surgery")) {
					println(">> lmn_surgery 已存在，跳过建表（不重建、不清数据）")
				} else {
					for (statement in splitSql(script)) st.execute(statement)
					println(">> lmn_surgery created")
				}
				println("surgery schema initialized")
			}
		}
	}

	/** MySQL DDL 隐式提交，用 information_schema 判定列是否存在，避免重复 ALTER 报错。 */
	private fun hasColumn(conn: java.sql.Connection, table: String, column: String): Boolean =
		conn.createStatement().use { st ->
			st.executeQuery(
				"""
				SELECT COUNT(*) FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE()
				  AND TABLE_NAME = '$table'
				  AND COLUMN_NAME = '$column'
				""".trimIndent(),
			).use { rs -> rs.next() && rs.getInt(1) > 0 }
		}

	private fun tableExists(conn: java.sql.Connection, table: String): Boolean =
		conn.createStatement().use { st ->
			st.executeQuery(
				"""
				SELECT COUNT(*) FROM information_schema.TABLES
				WHERE TABLE_SCHEMA = DATABASE()
				  AND TABLE_NAME = '$table'
				""".trimIndent(),
			).use { rs -> rs.next() && rs.getInt(1) > 0 }
		}
}
