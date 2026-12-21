package com.ljq.nursing.seed

/**
 * 按当前 care-schema 重建护理任务表（补 ward_code 等）。
 * 开发库：会清空 lmn_nurse_task。
 * 运行：gradlew rebuildNurseTaskTable
 */
fun main() {
	val schema = RebuildNurseTaskTable::class.java
		.getResource("/db/care-schema-mysql.sql")!!
		.readText(Charsets.UTF_8)
	val start = schema.indexOf("CREATE TABLE lmn_nurse_task (")
	require(start >= 0) { "未找到 lmn_nurse_task 建表片段" }
	val after = schema.substring(start)
	val endRel = after.indexOf("ENGINE=InnoDB")
	require(endRel > 0) { "未找到 lmn_nurse_task 表尾" }
	val endLine = after.indexOf('\n', endRel)
	val createSql = after.substring(0, if (endLine > 0) endLine else after.length).trim().trimEnd(';')
	val indexes = listOf(
		"CREATE INDEX idx_lmn_nurse_task_cure ON lmn_nurse_task (cure_no, status, plan_time)",
		"CREATE INDEX idx_lmn_nurse_task_visit ON lmn_nurse_task (visit_id, status)",
		"CREATE INDEX idx_lmn_nurse_task_overdue ON lmn_nurse_task (status, due_time)",
		"CREATE INDEX idx_lmn_nurse_task_type ON lmn_nurse_task (task_type, status)",
		"CREATE INDEX idx_lmn_nurse_task_care_item ON lmn_nurse_task (care_item_id, status, plan_time)",
		"CREATE UNIQUE INDEX uk_lmn_nurse_task_care_item_time ON lmn_nurse_task (care_item_id, plan_time)",
		"CREATE UNIQUE INDEX uk_lmn_nurse_task_source_ref ON lmn_nurse_task (source_type, source_ref_id)",
		"CREATE INDEX idx_lmn_nurse_task_source ON lmn_nurse_task (source_type, status, plan_time)",
		"CREATE INDEX idx_lmn_nurse_task_assignee ON lmn_nurse_task (assignee_emp_no, status)",
		"CREATE INDEX idx_lmn_nurse_task_ward_list ON lmn_nurse_task (ward_code, list_open, list_rank_time)",
		"CREATE INDEX idx_lmn_nurse_task_cure_list ON lmn_nurse_task (cure_no, list_open, list_rank_time)",
	)
	SeedDb.open(RebuildNurseTaskTable::class.java).use { conn ->
		conn.createStatement().use { st ->
			println(">> DROP TABLE IF EXISTS lmn_nurse_task")
			st.execute("DROP TABLE IF EXISTS lmn_nurse_task")
			println(">> CREATE TABLE lmn_nurse_task …")
			st.execute(createSql)
			for (ix in indexes) {
				println(">> " + ix.take(72))
				st.execute(ix)
			}
			println("--- columns ---")
			st.executeQuery("SHOW COLUMNS FROM lmn_nurse_task").use { rs ->
				while (rs.next()) println(rs.getString(1))
			}
		}
	}
}

private object RebuildNurseTaskTable
