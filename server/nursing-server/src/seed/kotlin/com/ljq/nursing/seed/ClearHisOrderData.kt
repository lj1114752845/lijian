package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 清空护理侧医嘱镜像与相关执行任务、医嘱入出站流水。
 * 保留：病人/就诊、科室账号、检验检查危急值、文书。
 *
 * 运行：`gradlew clearHisOrderData`
 */
fun main() {
	SeedDb.open(ClearHisOrderData::class.java).use { conn ->
		conn.autoCommit = false
		val report = clearHisOrderData(conn)
		conn.commit()
		println(report)
	}
}

private object ClearHisOrderData

internal fun clearHisOrderData(conn: Connection): String {
	val lines = ArrayList<String>()
	fun tableExists(name: String): Boolean {
		conn.prepareStatement(
			"""
			SELECT COUNT(1) FROM information_schema.tables
			WHERE table_schema = DATABASE() AND table_name = ?
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, name)
			ps.executeQuery().use { rs ->
				rs.next()
				return rs.getInt(1) > 0
			}
		}
	}
	fun count(name: String): Int {
		if (!tableExists(name)) return -1
		conn.createStatement().use { st ->
			st.executeQuery("SELECT COUNT(1) FROM `$name`").use { rs ->
				rs.next()
				return rs.getInt(1)
			}
		}
	}
	fun exec(sql: String): Int {
		conn.createStatement().use { st ->
			return st.executeUpdate(sql)
		}
	}

	val watch = listOf(
		"his_order",
		"lmn_nurse_task",
		"lmn_his_inbound_log",
		"lmn_his_outbound_log",
		"lmn_visit",
		"lmn_patient",
	)
	lines += "清理前："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}

	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		if (tableExists("his_order")) {
			lines += "已删 his_order ${exec("DELETE FROM his_order")} 行"
		}
		if (tableExists("lmn_blood_check")) {
			lines += "已删 lmn_blood_check ${exec("DELETE FROM lmn_blood_check")} 行"
		}
		if (tableExists("lmn_nurse_task")) {
			val n = exec(
				"""
				DELETE FROM lmn_nurse_task
				WHERE source_type IN ('HIS_EXEC')
				""".trimIndent(),
			)
			lines += "已删医嘱任务 $n 行"
		}
		if (tableExists("lmn_his_inbound_log")) {
			val n = exec(
				"""
				DELETE FROM lmn_his_inbound_log
				WHERE event_code IN (
					'ORDER_UPSERT','ORDER_NEW','ORDER_UPDATE','ORDER_STOP','ORDER_CANCEL','ORDER_VERIFY',
					'ORDER_EXEC_PLAN','DISPENSE_UPSERT'
				)
				""".trimIndent(),
			)
			lines += "已删医嘱入站流水 $n 行"
		}
		if (tableExists("lmn_his_outbound_log")) {
			val n = exec(
				"""
				DELETE FROM lmn_his_outbound_log
				WHERE channel IN ('ORDER_REVIEW','ORDER_EXEC')
				""".trimIndent(),
			)
			lines += "已删医嘱出站流水 $n 行"
		}
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}

	lines += "清理后："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}
	lines += "保留：病人就诊 / 科室账号 / 检验检查 / 文书"
	return lines.joinToString("\n")
}
