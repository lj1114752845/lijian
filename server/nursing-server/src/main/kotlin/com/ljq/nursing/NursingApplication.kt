package com.ljq.nursing

import com.ljq.nursing.config.AppTimeZone
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.transaction.annotation.EnableTransactionManagement
import java.util.TimeZone

/**
 * 立健护理后台入口（Spring Boot）。
 *
 * HIS 厂家实现不打进可执行 jar：部署时把 **当前要用的那一个** adapter jar 放到同目录 `his-lib/`。
 * 可执行包用 PropertiesLauncher + `LOADER.properties` 的 `loader.path=his-lib/` 挂上 classpath；
 * 进 classpath 即启用该实现，主程序不选型。
 *
 * 排除 [UserDetailsServiceAutoConfiguration]：本系统只用 JWT，不需要 Boot 默认 user/password。
 */
@SpringBootApplication(
	scanBasePackages = ["com.ljq.nursing", "com.ljq.his.adapter"],
	exclude = [UserDetailsServiceAutoConfiguration::class],
)
@ConfigurationPropertiesScan("com.ljq.nursing.config", "com.ljq.his.adapter")
@EnableTransactionManagement
@EnableScheduling
class NursingApplication

fun main(args: Array<String>) {
	// 业务墙钟固定东八区，避免医院机 JVM 默认 UTC 导致 LocalDateTime.now() / JDBC 换算偏 8 小时
	TimeZone.setDefault(TimeZone.getTimeZone(AppTimeZone.ZONE))
	runApplication<NursingApplication>(*args)
}
