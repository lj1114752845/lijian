package com.ljq.nursing.seed

import java.sql.DriverManager
import java.util.Properties

/**
 * 仅创建/重建危急值独立表 lmn_critical_value，不动其它表。
 * 运行：gradlew initCriticalSchema
 * 注意：脚本含 DROP TABLE，已有危急值会被清空。
 */
object InitCriticalSchema {
	@JvmStatic
	fun main(args: Array<String>) {
		val base = Properties()
		InitCriticalSchema::class.java.getResourceAsStream("/application.properties")!!.use { base.load(it) }
		val profile = base.getProperty("spring.profiles.active")?.trim().orEmpty()
		if (profile.isNotEmpty()) {
			InitCriticalSchema::class.java.getResourceAsStream("/application-$profile.properties")
				?.use { base.load(it) }
		}
		val url = base.getProperty("spring.datasource.url")
		val user = base.getProperty("spring.datasource.username")
		val password = base.getProperty("spring.datasource.password").orEmpty()
		val driver = base.getProperty("spring.datasource.driver-class-name")
		require(url.lowercase().startsWith("jdbc:mysql:")) { "仅支持 jdbc:mysql:，当前：$url" }
		Class.forName(driver)
		val sql = InitCriticalSchema::class.java.getResource("/db/critical-schema-mysql.sql")!!
			.readText(Charsets.UTF_8)
		DriverManager.getConnection(url, user, password).use { conn ->
			conn.autoCommit = false
			try {
				conn.createStatement().use { stmt ->
					for (statement in splitSql(sql)) stmt.execute(statement)
				}
				conn.commit()
				println("critical schema initialized")
			} catch (ex: Exception) {
				conn.rollback()
				error("初始化危急值表失败：${ex.message}")
			}
		}
	}
}
