package com.ljq.nursing.modules.realtime.api

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.config.AppTimeZone
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimeConnectionIds
import com.ljq.nursing.modules.realtime.application.RealtimeEventTypes
import com.ljq.nursing.modules.realtime.application.WardRealtimeHub
import jakarta.servlet.http.HttpServletRequest
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.http.MediaType
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.OffsetDateTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/events")
class RealtimeController(
	private val hub: WardRealtimeHub,
	private val beds: BedJdbcRepository,
) {
	init {
		// 进程内心跳，避免代理掐断空闲长连接
		HEARTBEAT.scheduleAtFixedRate({
			try {
				hub.heartbeat()
			} catch (_: Exception) {
			}
		}, 20, 25, TimeUnit.SECONDS)
	}

	/**
	 * SSE 订阅：须登录且具备床位/临床模块/交班/护理质控台账/标签/质控入口任一；只能订数据范围内的病区。
	 * 客户端用 fetch + 会话 Cookie（或 Authorization）订阅；EventSource 无法自定义头。
	 */
	@GetMapping(path = ["/stream"], produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
	@PreAuthorize("@authz.canSubscribeRealtime()")
	fun stream(
		@RequestParam(required = false) wardCode: String?,
		/** 多病区单连接：逗号分隔；与 wardCode 二选一或合并，上限 [MAX_WARDS_PER_STREAM] */
		@RequestParam(required = false) wardCodes: String?,
		request: HttpServletRequest,
	): SseEmitter {
		val user = SecurityUsers.require()
		val wards = resolveStreamWards(wardCode, wardCodes)
		if (wards.isEmpty()) throw BizException.badRequest("病区不能为空")
		val enabledWards = beds.findEnabledWards()
		for (ward in wards) {
			if (!canAccessWard(user, ward, enabledWards)) {
				throw BizException.forbidden("不在数据范围内：$ward")
			}
		}

		val emitter = SseEmitter(0L) // 不超时，靠心跳与客户端重连
		// 每 tab / App 进程独立 id；无头时不回退 access jti，避免误排除同账号其它连接。
		val connectionId = RealtimeConnectionIds.fromRequest(request)
		for (ward in wards) {
			for (key in wardSubscribeKeys(ward, enabledWards)) {
				hub.subscribe(key, emitter, connectionId = connectionId)
			}
		}
		val hbWard = wards.first()
		try {
			emitter.send(
				SseEmitter.event()
					.name(RealtimeEventTypes.HEARTBEAT)
					.data(
						"""{"v":1,"type":"${RealtimeEventTypes.HEARTBEAT}","wardCode":"$hbWard","at":"${OffsetDateTime.now(AppTimeZone.ZONE)}"}""",
					),
			)
		} catch (_: Exception) {
			emitter.complete()
		}
		return emitter
	}

	private fun resolveStreamWards(wardCode: String?, wardCodes: String?): List<String> {
		val out = ArrayList<String>()
		val seen = HashSet<String>()
		fun add(raw: String?) {
			val w = raw?.trim().orEmpty()
			if (w.isEmpty()) return
			val key = w.uppercase()
			if (!seen.add(key)) return
			if (out.size >= MAX_WARDS_PER_STREAM) return
			out += w
		}
		wardCodes?.split(',')?.forEach { add(it) }
		add(wardCode)
		return out
	}

	private fun canAccessWard(user: LoginUser, wardCode: String, all: List<BedJdbcRepository.WardRow>): Boolean {
		if (user.dataScope.all) return true
		val wardCodes = user.dataScope.wards.map { it.uppercase() }.toSet()
		val deptCodes = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wardCodes.isEmpty() && deptCodes.isEmpty()) return false
		val key = wardCode.uppercase()
		val hit = all.find {
			it.code.equals(wardCode, ignoreCase = true) ||
				it.hisCode.equals(wardCode, ignoreCase = true)
		} ?: return key in wardCodes
		return hit.code.uppercase() in wardCodes ||
			key in wardCodes ||
			(hit.parentCode != null && hit.parentCode.uppercase() in deptCodes) ||
			(hit.hisCode != null && hit.hisCode.uppercase() in wardCodes)
	}

	private fun wardSubscribeKeys(wardCode: String, all: List<BedJdbcRepository.WardRow>): List<String> {
		val hit = all.find {
			it.code.equals(wardCode, ignoreCase = true) ||
				it.hisCode.equals(wardCode, ignoreCase = true)
		}
		return listOfNotNull(hit?.code, hit?.hisCode, wardCode)
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinctBy { it.uppercase() }
	}

	companion object {
		/** 单条 SSE 可订病区上限（质控多病区合并为一路，避免占满浏览器连接数） */
		private const val MAX_WARDS_PER_STREAM = 32

		private val HEARTBEAT = Executors.newSingleThreadScheduledExecutor { r ->
			Thread(r, "sse-heartbeat").apply { isDaemon = true }
		}
	}
}
