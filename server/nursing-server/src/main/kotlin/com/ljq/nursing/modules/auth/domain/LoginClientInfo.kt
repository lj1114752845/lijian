package com.ljq.nursing.modules.auth.domain

import jakarta.servlet.http.HttpServletRequest

/** 登录成功时写入审计的客户端快照。 */
data class LoginClientInfo(
	val clientIp: String? = null,
	val forwardedFor: String? = null,
	val userAgent: String? = null,
	val deviceType: String = "UNKNOWN",
	val clientChannel: String = "UNKNOWN",
	val osName: String? = null,
	val browserName: String? = null,
	val deviceName: String? = null,
) {
	companion object {
		val EMPTY = LoginClientInfo()

		fun from(request: HttpServletRequest): LoginClientInfo {
			val forwarded = header(request, "X-Forwarded-For")
			val realIp = header(request, "X-Real-IP")
			val ua = header(request, "User-Agent")
			val channelHint = header(request, "X-Client-Channel")
			val platformHint = header(request, "X-Client-Platform")
			val ip = firstForwardedIp(forwarded) ?: realIp ?: request.remoteAddr?.trim()?.ifBlank { null }
			val parsed = parseUserAgent(ua)
			val channel = normalizeChannel(channelHint) ?: parsed.channel
			val platform = normalizePlatform(platformHint)
			val deviceType = if (platform != null) {
				platformToDevice(platform, parsed.deviceType)
			} else {
				parsed.deviceType
			}
			return LoginClientInfo(
				clientIp = ip?.take(64),
				forwardedFor = forwarded?.take(512),
				userAgent = ua?.take(512),
				deviceType = deviceType,
				clientChannel = channel,
				osName = parsed.osName ?: platformToOs(normalizePlatform(platformHint)),
				browserName = parsed.browserName,
				deviceName = parsed.deviceName,
			)
		}

		internal fun firstForwardedIp(forwardedFor: String?): String? {
			val first = forwardedFor?.split(',')?.firstOrNull()?.trim().orEmpty()
			return first.ifBlank { null }
		}

		internal fun parseUserAgent(uaRaw: String?): ParsedUa {
			val ua = uaRaw.orEmpty()
			if (ua.isBlank()) return ParsedUa()
			val lower = ua.lowercase()
			val channel = when {
				headerLooksApp(lower) -> "APP"
				looksBrowser(lower) -> "WEB"
				else -> "UNKNOWN"
			}
			val tablet = lower.contains("ipad") ||
				(lower.contains("android") && !lower.contains("mobile")) ||
				lower.contains("tablet")
			val deviceType = when {
				tablet -> "TABLET"
				lower.contains("iphone") || lower.contains("ios") && channel == "APP" -> "IOS"
				lower.contains("android") -> "ANDROID"
				looksBrowser(lower) -> "WEB"
				headerLooksApp(lower) && lower.contains("iphone") -> "IOS"
				else -> "UNKNOWN"
			}
			val os = when {
				lower.contains("android") -> "Android"
				lower.contains("iphone") || lower.contains("ipad") || lower.contains("ios") -> "iOS"
				lower.contains("windows") -> "Windows"
				lower.contains("mac os") || lower.contains("macintosh") -> "macOS"
				lower.contains("linux") -> "Linux"
				else -> null
			}
			val browser = when {
				lower.contains("edg/") -> "Edge"
				lower.contains("chrome/") && !lower.contains("edg/") -> "Chrome"
				lower.contains("firefox/") -> "Firefox"
				lower.contains("safari/") && !lower.contains("chrome") -> "Safari"
				lower.contains("dart/") || lower.contains("flutter") -> "Flutter"
				lower.contains("okhttp") -> "OkHttp"
				else -> null
			}
			val deviceName = when {
				Regex("iPhone\\s?(\\d+)", RegexOption.IGNORE_CASE).find(ua) != null ->
					Regex("iPhone\\s?\\d+", RegexOption.IGNORE_CASE).find(ua)?.value
				lower.contains("ipad") -> "iPad"
				else -> null
			}
			return ParsedUa(
				deviceType = deviceType,
				channel = channel,
				osName = os,
				browserName = browser,
				deviceName = deviceName,
			)
		}

		internal data class ParsedUa(
			val deviceType: String = "UNKNOWN",
			val channel: String = "UNKNOWN",
			val osName: String? = null,
			val browserName: String? = null,
			val deviceName: String? = null,
		)

		private fun header(request: HttpServletRequest, name: String): String? =
			request.getHeader(name)?.trim()?.ifBlank { null }

		private fun normalizeChannel(raw: String?): String? {
			val v = raw?.trim()?.uppercase().orEmpty()
			return when (v) {
				"WEB", "PC" -> "WEB"
				"QC" -> "QC"
				"QC_APP" -> "QC_APP"
				"PLAT" -> "PLAT"
				"DASH" -> "DASH"
				"APP", "MOBILE", "PDA" -> "APP"
				else -> null
			}
		}

		private fun normalizePlatform(raw: String?): String? {
			val v = raw?.trim()?.lowercase().orEmpty()
			return when (v) {
				"android" -> "android"
				"ios", "iphone", "ipad" -> "ios"
				"web", "windows", "macos", "linux" -> "web"
				else -> null
			}
		}

		private fun platformToDevice(platform: String, fallback: String): String = when (platform) {
			"android" -> if (fallback == "TABLET") "TABLET" else "ANDROID"
			"ios" -> if (fallback == "TABLET") "TABLET" else "IOS"
			"web" -> "WEB"
			else -> fallback
		}

		private fun platformToOs(platform: String?): String? = when (platform) {
			"android" -> "Android"
			"ios" -> "iOS"
			else -> null
		}

		private fun headerLooksApp(lower: String): Boolean =
			lower.contains("dart/") || lower.contains("flutter") || lower.contains("okhttp")

		private fun looksBrowser(lower: String): Boolean =
			lower.contains("mozilla/") || lower.contains("chrome/") || lower.contains("safari/")
	}
}
