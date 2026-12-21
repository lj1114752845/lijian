package com.ljq.nursing.modules.realtime.application

import jakarta.servlet.http.HttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/**
 * 浏览器多 tab / 多端用独立连接 id（请求头 [HEADER]），
 * 勿再用 access JWT jti：同账号多 tab 共用同一 jti，排除会误伤其它页签。
 */
object RealtimeConnectionIds {
	const val HEADER = "X-Realtime-Connection-Id"

	fun fromRequest(request: HttpServletRequest?): String? =
		WardRealtimeHub.normalizeConnectionId(request?.getHeader(HEADER))

	fun fromCurrentRequest(): String? {
		val attrs = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes ?: return null
		return fromRequest(attrs.request)
	}
}
