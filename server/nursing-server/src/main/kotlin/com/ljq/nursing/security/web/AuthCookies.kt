package com.ljq.nursing.security.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import java.time.Duration

/**
 * PC 会话 Cookie：不设 Max-Age，浏览器进程结束即丢（Chrome「恢复页面」可能仍带回）。
 * 同主机多前端（护理 / 质控 / 系统平台 / 大屏）用 [X-Client-Channel] 拆 Cookie 名，避免互相覆盖。
 * APP 继续用 JSON Token，不写 Cookie。
 */
object AuthCookies {
	const val ACCESS = "nursing_at"
	const val REFRESH = "nursing_rt"
	const val ACCESS_QC = "qc_at"
	const val REFRESH_QC = "qc_rt"
	const val ACCESS_PLAT = "plat_at"
	const val REFRESH_PLAT = "plat_rt"
	const val ACCESS_DASH = "dash_at"
	const val REFRESH_DASH = "dash_rt"
	const val CHANNEL_HEADER = "X-Client-Channel"

	data class CookieNames(val access: String, val refresh: String)

	/** 护理 WEB、质控 QC PC、平台 PLAT、大屏 DASH 写 Cookie；移动端（护理 APP / 质控 QC_APP）用 JSON Token。 */
	fun isCookieClient(request: HttpServletRequest): Boolean {
		val v = request.getHeader(CHANNEL_HEADER)?.trim()?.uppercase().orEmpty()
		return when (v) {
			"APP", "MOBILE", "PDA", "QC_APP" -> false
			else -> true
		}
	}

	fun cookieNames(request: HttpServletRequest): CookieNames {
		val v = request.getHeader(CHANNEL_HEADER)?.trim()?.uppercase().orEmpty()
		return when (v) {
			"QC" -> CookieNames(ACCESS_QC, REFRESH_QC)
			"PLAT" -> CookieNames(ACCESS_PLAT, REFRESH_PLAT)
			"DASH" -> CookieNames(ACCESS_DASH, REFRESH_DASH)
			else -> CookieNames(ACCESS, REFRESH)
		}
	}

	fun accessToken(request: HttpServletRequest): String? {
		val header = request.getHeader(HttpHeaders.AUTHORIZATION)
		if (!header.isNullOrBlank() && header.startsWith("Bearer ", ignoreCase = true)) {
			val token = header.substring("Bearer ".length).trim()
			if (token.isNotEmpty()) return token
		}
		return cookieValue(request, cookieNames(request).access)
	}

	fun refreshToken(request: HttpServletRequest, bodyToken: String?): String? {
		val fromBody = bodyToken?.trim()?.ifBlank { null }
		if (fromBody != null) return fromBody
		return cookieValue(request, cookieNames(request).refresh)
	}

	fun write(request: HttpServletRequest, response: HttpServletResponse, accessToken: String, refreshToken: String) {
		if (!isCookieClient(request)) return
		val names = cookieNames(request)
		add(response, accessCookie(request, names.access, accessToken, clear = false))
		add(response, refreshCookie(request, names.refresh, refreshToken, clear = false))
	}

	fun clear(request: HttpServletRequest, response: HttpServletResponse) {
		val names = cookieNames(request)
		add(response, accessCookie(request, names.access, "", clear = true))
		add(response, refreshCookie(request, names.refresh, "", clear = true))
	}

	internal fun cookieValue(request: HttpServletRequest, name: String): String? {
		val cookies = request.cookies ?: return null
		return cookies.firstOrNull { it.name == name }?.value?.trim()?.ifBlank { null }
	}

	internal fun isHttps(request: HttpServletRequest): Boolean {
		if (request.isSecure) return true
		val proto = request.getHeader("X-Forwarded-Proto")?.trim()?.lowercase().orEmpty()
		return proto == "https"
	}

	private fun accessCookie(
		request: HttpServletRequest,
		name: String,
		value: String,
		clear: Boolean,
	): ResponseCookie = base(request, name, value, "/", clear)

	private fun refreshCookie(
		request: HttpServletRequest,
		name: String,
		value: String,
		clear: Boolean,
	): ResponseCookie = base(request, name, value, "/api/auth", clear)

	private fun base(
		request: HttpServletRequest,
		name: String,
		value: String,
		path: String,
		clear: Boolean,
	): ResponseCookie {
		val b = ResponseCookie.from(name, value)
			.httpOnly(true)
			.secure(isHttps(request))
			.path(path)
			.sameSite("Lax")
		if (clear) b.maxAge(Duration.ZERO)
		return b.build()
	}

	private fun add(response: HttpServletResponse, cookie: ResponseCookie) {
		response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString())
	}
}
