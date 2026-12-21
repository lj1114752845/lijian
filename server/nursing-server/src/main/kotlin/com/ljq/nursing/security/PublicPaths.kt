package com.ljq.nursing.security

/**
 * 免登录路径的唯一真源：[com.ljq.nursing.config.SecurityConfig] 的放行规则与
 * [com.ljq.nursing.security.jwt.JwtAuthFilter] 的跳过解析都从这里取，避免两处各抄一份、改一边漏一边（= 401）。
 *
 * 新增匿名接口：优先放 `modules/publicapi`（`/api/public/` 前缀下，仅 GET）即可零配置；
 * 要新增前缀或精确路径，只改这里。规则见 `.rule/10-服务器.md`「特殊访问级别接口」。
 */
object PublicPaths {
	/** 登录 / 续期（POST） */
	const val AUTH_LOGIN = "/api/auth/login"
	const val AUTH_REFRESH = "/api/auth/refresh"

	/** 登录前置：密码公钥 / 验证码（GET） */
	const val AUTH_PASSWORD_KEY = "/api/auth/password-key"
	const val AUTH_CAPTCHA = "/api/auth/captcha"

	/** 公共只读接口前缀（仅 GET）；实现在 modules/publicapi */
	const val PUBLIC_PREFIX = "/api/public/"

	/** HIS 入站机器通道前缀（POST）：免护理 JWT，adapter 包内 `inboundToken` 鉴权；不属业务免登录接口 */
	const val HIS_INBOUND_PREFIX = "/api/integration/his/"

	/** 探活（GET）；仅放行，不经本对象跳过 JWT 解析 */
	const val HEALTH = "/"

	private val exact: Set<String> = setOf(AUTH_LOGIN, AUTH_REFRESH, AUTH_PASSWORD_KEY, AUTH_CAPTCHA)

	/** JWT 过滤器是否跳过解析（按路径，不区分方法；与 SecurityConfig 白名单同口径）。 */
	fun skipJwt(path: String): Boolean =
		path in exact || path.startsWith(PUBLIC_PREFIX) || path.startsWith(HIS_INBOUND_PREFIX)
}
