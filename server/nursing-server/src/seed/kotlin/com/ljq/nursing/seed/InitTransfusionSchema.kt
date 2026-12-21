package com.ljq.nursing.seed

import java.sql.DriverManager
import java.util.Properties

/**
 * 初始化/重置独立输血表（transfusion/bag/check/event/flow_step）。
 * 只影响 lmn_blood_*；不动病人、床旁、医嘱等其它表。
 */
object InitTransfusionSchema {
	@JvmStatic
	fun main(args: Array<String>) {
		val base = Properties()
		InitTransfusionSchema::class.java.getResourceAsStream("/application.properties")!!.use { base.load(it) }
		val profile = base.getProperty("spring.profiles.active")?.trim().orEmpty()
		if (profile.isNotEmpty()) {
			InitTransfusionSchema::class.java.getResourceAsStream("/application-$profile.properties")
				?.use { base.load(it) }
		}
		val url = base.getProperty("spring.datasource.url")
		val user = base.getProperty("spring.datasource.username")
		val password = base.getProperty("spring.datasource.password").orEmpty()
		val driver = base.getProperty("spring.datasource.driver-class-name")
		require(url.lowercase().startsWith("jdbc:mysql:")) { "仅支持 jdbc:mysql:，当前：$url" }
		Class.forName(driver)
		val sql = InitTransfusionSchema::class.java.getResource("/db/transfusion-schema-mysql.sql")!!
			.readText(Charsets.UTF_8)
		DriverManager.getConnection(url, user, password).use { conn ->
			conn.autoCommit = false
			try {
				conn.createStatement().use { stmt ->
					for (statement in splitSql(sql)) stmt.execute(statement)
				}
				conn.commit()
				println("transfusion schema initialized")
			} catch (ex: Exception) {
				conn.rollback()
				error("初始化输血表失败：${ex.message}")
			}
		}
	}
}
