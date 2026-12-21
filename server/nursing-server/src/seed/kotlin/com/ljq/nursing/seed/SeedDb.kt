package com.ljq.nursing.seed

import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties

/** seed 工具共用的数据源加载与连接。 */
internal object SeedDb {
	fun loadProperties(owner: Class<*>): Properties {
		val base = Properties()
		owner.getResourceAsStream("/application.properties")!!.use { base.load(it) }
		val profile = base.getProperty("spring.profiles.active")?.trim().orEmpty()
		if (profile.isNotEmpty()) {
			val overlay = "/application-$profile.properties"
			val stream = owner.getResourceAsStream(overlay)
				?: error("找不到 $overlay")
			stream.use { base.load(it) }
		}
		return base
	}

	fun open(owner: Class<*>): Connection {
		val props = loadProperties(owner)
		val url = props.getProperty("spring.datasource.url")
		val user = props.getProperty("spring.datasource.username")
		val password = props.getProperty("spring.datasource.password").orEmpty()
		val driver = props.getProperty("spring.datasource.driver-class-name")
		Class.forName(driver)
		return DriverManager.getConnection(url, user, password)
	}
}
