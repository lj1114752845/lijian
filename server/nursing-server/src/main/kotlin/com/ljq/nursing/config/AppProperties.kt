package com.ljq.nursing.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** 对应 `application.properties` 里 `nursing.jwt.*`，签发/校验 Token 用。 */
@ConfigurationProperties(prefix = "nursing.jwt")
data class JwtProperties(
	var secret: String = "",
	var issuer: String = "lijian-nursing",
	var accessTokenTtl: Duration = Duration.ofHours(8),
	var refreshTokenTtl: Duration = Duration.ofDays(7),
)

@ConfigurationProperties(prefix = "nursing.cors")
data class CorsProperties(
	/** 允许的 origin 模式；空 = 不开放跨域（同源 / Vite 代理）。勿用 * 配 credentials */
	var originPatterns: List<String> = emptyList(),
)
