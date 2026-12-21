package com.ljq.nursing.seed

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

private data class BloodRecordStep(
	val id: String,
	val action: String,
	val actionName: String,
	val sortNo: Int,
	val sheetCode: String,
	val remark: String,
)

/** 补齐输血文书节点；已存在的配置不覆盖。 */
fun main() {
	SeedDb.open(SeedBloodFlowRecordSteps::class.java).use { conn ->
		conn.autoCommit = false
		val steps = listOf(
			BloodRecordStep("bfs_pre_assess", "PRE_ASSESS", "输血前评估", 15, "TRANSFUSION_PRE_ASSESS", "核收后、开始输注前填写；可按院规停用"),
			BloodRecordStep("bfs_vital", "VITAL", "输血中体征", 35, "TRANSFUSION_VITAL", "输注过程中体征文书；可按院规停用"),
			BloodRecordStep("bfs_post_assess", "POST_ASSESS", "输血后评估", 55, "TRANSFUSION_POST_ASSESS", "结束后观察后填写疗效与反应；可按院规停用"),
		)
		var added = 0
		for (step in steps) {
			if (existsBloodAction(conn, step.action)) continue
			insertBloodRecordStep(conn, step)
			added++
		}
		conn.commit()
		println("输血文书节点补齐：+$added")
	}
}

private fun existsBloodAction(conn: Connection, action: String): Boolean =
	conn.prepareStatement(
		"SELECT 1 FROM lmn_blood_flow_step WHERE category = 'BLOOD' AND flow_version = 1 AND action = ? LIMIT 1",
	).use { ps ->
		ps.setString(1, action)
		ps.executeQuery().use { it.next() }
	}

private fun insertBloodRecordStep(conn: Connection, step: BloodRecordStep) {
	conn.prepareStatement(
		"""
		INSERT INTO lmn_blood_flow_step (
			id, category, flow_version, action, action_name, step_type, sort_no,
			required, enabled, his_writeback, is_entry, scan_json, ui_options,
			name, remark, create_time, create_by, create_name
		) VALUES (?, 'BLOOD', 1, ?, ?, 'RECORD', ?, 0, 1, 1, 0, '[]', ?, ?, ?, ?, 'SYSTEM', '流程补全')
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, step.id)
		ps.setString(2, step.action)
		ps.setString(3, step.actionName)
		ps.setInt(4, step.sortNo)
		ps.setString(5, """{"sheetCode":"${step.sheetCode}"}""")
		ps.setString(6, step.actionName)
		ps.setString(7, step.remark)
		ps.setTimestamp(8, Timestamp.from(Instant.now()))
		ps.executeUpdate()
	}
}

/** SeedDb.open 的资源锚点；不承载逻辑。 */
private object SeedBloodFlowRecordSteps
