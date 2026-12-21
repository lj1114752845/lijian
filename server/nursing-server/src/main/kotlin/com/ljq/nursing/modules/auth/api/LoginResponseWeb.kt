package com.ljq.nursing.modules.auth.api

import com.ljq.nursing.modules.auth.api.dto.LoginResponse
import com.ljq.nursing.security.web.AuthCookies
import jakarta.servlet.http.HttpServletRequest

/**
 * 登录 / 续期响应整形：Cookie 客户端（PC）不在响应体里回 Token，Token 只在 HttpOnly Cookie 里；
 * 移动端（JSON Token）原样返回。
 */
fun hideTokensForWeb(request: HttpServletRequest, session: LoginResponse): LoginResponse {
	if (!AuthCookies.isCookieClient(request)) return session
	return session.copy(accessToken = "", refreshToken = "")
}
