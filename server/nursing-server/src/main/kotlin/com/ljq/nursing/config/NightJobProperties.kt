package com.ljq.nursing.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.NestedConfigurationProperty

/**
 * 夜间时段：同一 cron 触发下列已启用任务（见 application.properties `nursing.night`）。
 */
@ConfigurationProperties(prefix = "nursing.night")
data class NightJobProperties(
	var enabled: Boolean = true,
	/** Spring cron，默认每天 02:00 */
	var cron: String = "0 0 2 * * ?",
	var zone: String = "Asia/Shanghai",
	@NestedConfigurationProperty
	var logRetain: LogRetainTask = LogRetainTask(),
	@NestedConfigurationProperty
	var loginLog: LoginLogTask = LoginLogTask(),
	@NestedConfigurationProperty
	var refreshToken: RefreshTokenTask = RefreshTokenTask(),
) {
	/** HIS 入站/出站流水 */
	data class LogRetainTask(
		var enabled: Boolean = true,
		var retainDays: Int = 30,
	)

	/** 成功登录审计 */
	data class LoginLogTask(
		var enabled: Boolean = true,
		var retainDays: Int = 90,
	)

	/** 刷新令牌：过期或已注销超过天数即删；有效会话不删 */
	data class RefreshTokenTask(
		var enabled: Boolean = true,
		var retainDays: Int = 7,
	)
}
