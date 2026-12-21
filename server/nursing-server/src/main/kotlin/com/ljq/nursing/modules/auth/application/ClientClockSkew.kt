package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.exception.BizException
import java.time.Duration
import java.time.Instant

/**
 * 登录时钟校验：客户端上报本机 UTC 时刻，与服务器偏差超过容差则拒登，避免脏业务时点。
 */
object ClientClockSkew {
	const val HEADER = "X-Client-Time"

	/** 允许的最大偏差（含边界）。 */
	val MAX_SKEW: Duration = Duration.ofMinutes(5)

	const val MESSAGE_SKEW = "本机时间与服务器相差过大，请校准系统时间后再登录"
	const val MESSAGE_MISSING = "缺少本机时间，无法校验；请更新客户端后重试"
	const val MESSAGE_INVALID = "本机时间格式无效，请更新客户端后重试"

	fun requireValid(headerValue: String?, now: Instant = Instant.now()) {
		val raw = headerValue?.trim().orEmpty()
		if (raw.isEmpty()) {
			throw BizException.badRequest(MESSAGE_MISSING)
		}
		val client = parse(raw) ?: throw BizException.badRequest(MESSAGE_INVALID)
		val skewMs = kotlin.math.abs(Duration.between(client, now).toMillis())
		if (skewMs > MAX_SKEW.toMillis()) {
			throw BizException.badRequest(MESSAGE_SKEW)
		}
	}

	/** 支持 epoch 毫秒，或 ISO-8601（含 Z / 偏移）。 */
	fun parse(raw: String): Instant? {
		val s = raw.trim()
		if (s.isEmpty()) return null
		if (s.all { it.isDigit() }) {
			return runCatching { Instant.ofEpochMilli(s.toLong()) }.getOrNull()
		}
		return runCatching { Instant.parse(s) }.getOrNull()
	}
}
