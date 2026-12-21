package com.ljq.nursing.modules.auth.api.dto

import java.time.Instant

/** 登录成功审计一行（只读）。 */
data class LoginLogRowVo(
	val id: Long,
	val userId: Long,
	val empNo: String,
	val userName: String,
	val loginTime: Instant,
	val clientIp: String?,
	val clientChannel: String,
	val deviceType: String,
	val osName: String?,
	val browserName: String?,
	val deviceName: String?,
	val userAgent: String?,
)
