package com.ljq.nursing.seed

import com.ljq.nursing.modules.nursetask.application.TaskScanDefaults

/**
 * 把种子契约缺行 upsert 进 `lmn_sys_config`（固定键 + TASK.{taskType}）。
 * 已有行：覆盖 cfg_value / remark / name / sort_no（与基线对齐）。
 *
 * 用法：`gradlew syncSysConfigBaseline`
 */
fun main() {
	SeedDb.open(SyncSysConfigBaseline::class.java).use { conn ->
		conn.createStatement().use { it.execute("SET time_zone = '+08:00'") }
		val update = conn.prepareStatement(
			"""
			UPDATE lmn_sys_config
			SET cfg_value = ?, name = ?, remark = ?, sort_no = ?,
			    update_time = CURRENT_TIMESTAMP, update_by = 'SYSTEM', update_name = '系统初始化'
			WHERE cfg_group = ? AND cfg_key = ?
			""".trimIndent(),
		)
		val insert = conn.prepareStatement(
			"""
			INSERT INTO lmn_sys_config (
				enabled, cfg_group, cfg_key, cfg_value, name, remark, sort_no,
				create_time, create_by, create_name
			) VALUES (
				1, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'
			)
			""".trimIndent(),
		)

		fun upsert(row: SysConfigSeedRow): String {
			update.setString(1, row.value)
			update.setString(2, row.name)
			update.setString(3, row.remark)
			update.setInt(4, row.sortNo)
			update.setString(5, row.group)
			update.setString(6, row.key)
			val n = update.executeUpdate()
			if (n > 0) return "updated ${row.group}.${row.key}"
			insert.setString(1, row.group)
			insert.setString(2, row.key)
			insert.setString(3, row.value)
			insert.setString(4, row.name)
			insert.setString(5, row.remark)
			insert.setInt(6, row.sortNo)
			insert.executeUpdate()
			return "inserted ${row.group}.${row.key}"
		}

		var updated = 0
		var inserted = 0
		for (row in SysConfigBaselineRows.fixed) {
			val msg = upsert(row)
			println(msg)
			if (msg.startsWith("inserted")) inserted++ else updated++
		}
		for ((taskType, name, sortNo) in TaskScanDefaults.seeds) {
			val json = TaskScanDefaults.jsonFor(taskType)
			val remark = when (taskType) {
				"his_skin_result" -> "仅 sheetCode；扫码在 lmn_bedside_flow_step"
				else -> "任务类型配置 JSON"
			}
			val msg = upsert(
				SysConfigSeedRow("TASK", taskType, json, name, remark, sortNo),
			)
			println(msg)
			if (msg.startsWith("inserted")) inserted++ else updated++
		}
		var deleted = 0
		conn.prepareStatement(
			"DELETE FROM lmn_sys_config WHERE cfg_group = ? AND cfg_key = ?",
		).use { del ->
			for ((group, key) in SysConfigBaselineRows.obsoleteFixed) {
				del.setString(1, group)
				del.setString(2, key)
				val n = del.executeUpdate()
				if (n > 0) {
					deleted += n
					println("deleted $group.$key")
				}
			}
			for (key in TaskScanDefaults.obsoleteKeys) {
				del.setString(1, "TASK")
				del.setString(2, key)
				val n = del.executeUpdate()
				if (n > 0) {
					deleted += n
					println("deleted TASK.$key")
				}
			}
		}
		val cancelled = cancelOpenObsoleteNurseTasks(conn)
		update.close()
		insert.close()
		println("done: updated=$updated inserted=$inserted deletedObsolete=$deleted cancelledObsoleteTasks=$cancelled")
	}
}

/** 取消已迁床旁/质控的旧护理任务待办（status -1 → 2 未执行取消）。 */
private fun cancelOpenObsoleteNurseTasks(conn: java.sql.Connection): Int {
	val types = TaskScanDefaults.obsoleteKeys.toList()
	if (types.isEmpty()) return 0
	val ph = types.joinToString(",") { "?" }
	return conn.prepareStatement(
		"""
		UPDATE lmn_nurse_task SET
			status = 2,
			list_open = 0,
			list_rank_time = CURRENT_TIMESTAMP,
			update_time = CURRENT_TIMESTAMP,
			update_by = 'SYSTEM',
			update_name = '系统初始化'
		WHERE status = -1 AND task_type IN ($ph)
		""".trimIndent(),
	).use { ps ->
		types.forEachIndexed { i, t -> ps.setString(i + 1, t) }
		val n = ps.executeUpdate()
		if (n > 0) println("cancelled obsolete nurse tasks: $n")
		n
	}
}

private object SyncSysConfigBaseline
