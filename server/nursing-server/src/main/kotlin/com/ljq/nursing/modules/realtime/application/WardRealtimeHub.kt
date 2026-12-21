package com.ljq.nursing.modules.realtime.application

import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 按病区扇出 SSE。同一病区可有多名订阅者（PC/移动端）。
 * [publishAll] 用于滚动等无法精确病区的场景。
 *
 * [connectionId] 为客户端 [RealtimeConnectionIds.HEADER]（每浏览器 tab / App 进程一份）；
 * 无头时不回退 access jti。发布排除用同一套 id，避免同账号多 tab 被 jti 一并踢掉。
 */
@Component
class WardRealtimeHub(
	private val objectMapper: ObjectMapper,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val byWard = ConcurrentHashMap<String, CopyOnWriteArrayList<Subscriber>>()

	fun subscribe(wardCode: String, emitter: SseEmitter, connectionId: String? = null) {
		val key = normalize(wardCode) ?: return
		val sub = Subscriber(emitter, normalizeConnectionId(connectionId))
		byWard.computeIfAbsent(key) { CopyOnWriteArrayList() }.add(sub)
		emitter.onCompletion { remove(key, sub) }
		emitter.onTimeout { remove(key, sub) }
		emitter.onError { remove(key, sub) }
	}

	fun publish(
		wardCode: String,
		payload: Map<String, Any?>,
		excludeConnectionId: String? = null,
	) {
		val key = normalize(wardCode) ?: return
		val list = byWard[key] ?: return
		if (list.isEmpty()) {
			byWard.remove(key, list)
			return
		}
		sendFanout(list, payload, excludeConnectionId)
		if (list.isEmpty()) byWard.remove(key, list)
	}

	fun publishAll(
		payload: Map<String, Any?>,
		excludeConnectionId: String? = null,
	) {
		val snapshot = byWard.values.toList()
		for (list in snapshot) {
			if (list.isNotEmpty()) sendFanout(list, payload, excludeConnectionId)
		}
	}

	fun heartbeat() {
		publishAll(
			mapOf(
				"v" to 1,
				"type" to RealtimeEventTypes.HEARTBEAT,
				"at" to java.time.OffsetDateTime.now(com.ljq.nursing.config.AppTimeZone.ZONE).toString(),
			),
		)
	}

	private fun sendFanout(
		list: CopyOnWriteArrayList<Subscriber>,
		payload: Map<String, Any?>,
		excludeConnectionId: String?,
	) {
		val exclude = normalizeConnectionId(excludeConnectionId)
		val json = try {
			objectMapper.writeValueAsString(payload)
		} catch (ex: Exception) {
			log.warn("实时事件序列化失败: {}", ex.message)
			return
		}
		val type = payload["type"]?.toString() ?: "message"
		val dead = ArrayList<Subscriber>()
		for (sub in list) {
			if (!shouldSend(sub.connectionId, exclude)) continue
			try {
				sub.emitter.send(
					SseEmitter.event()
						.name(type)
						.data(json),
				)
			} catch (ex: Exception) {
				if (ex is IOException || ex is AsyncRequestNotUsableException || isClientGone(ex)) {
					dead.add(sub)
				} else {
					log.debug("SSE 发送失败: {}", ex.message)
					dead.add(sub)
				}
			}
		}
		if (dead.isEmpty()) return
		dead.forEach { sub ->
			list.remove(sub)
			// 响应已不可用时勿再 complete，避免二次 AsyncRequestNotUsableException
		}
	}

	private fun isClientGone(ex: Throwable): Boolean {
		var current: Throwable? = ex
		while (current != null) {
			val name = current.javaClass.name
			if (name.endsWith("ClientAbortException") || name.endsWith("EofException")) return true
			val msg = current.message.orEmpty().lowercase()
			if ("broken pipe" in msg || "connection reset" in msg || "response not usable" in msg) return true
			current = current.cause
		}
		return false
	}

	private fun remove(wardKey: String, sub: Subscriber) {
		val list = byWard[wardKey] ?: return
		list.remove(sub)
		if (list.isEmpty()) byWard.remove(wardKey, list)
	}

	private fun normalize(wardCode: String?): String? =
		wardCode?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()

	private data class Subscriber(
		val emitter: SseEmitter,
		val connectionId: String?,
	)

	companion object {
		fun normalizeConnectionId(raw: String?): String? =
			raw?.trim()?.takeIf { it.isNotEmpty() }

		/** 无排除、或订阅端无 id → 照发；仅当两边都有且相等时跳过。 */
		fun shouldSend(connectionId: String?, excludeConnectionId: String?): Boolean {
			val exclude = normalizeConnectionId(excludeConnectionId) ?: return true
			val id = normalizeConnectionId(connectionId) ?: return true
			return id != exclude
		}
	}
}
