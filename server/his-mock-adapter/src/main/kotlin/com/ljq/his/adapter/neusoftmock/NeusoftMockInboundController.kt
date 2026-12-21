package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.HisInboundCallback
import com.ljq.his.api.HisIntegrationAdapter
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.transport.InboundRawRequest
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.util.StreamUtils
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.nio.charset.StandardCharsets
import java.util.LinkedHashMap

/**
 * 联调包入站 HTTP：HIS/neusoft_mock → 本 Controller → 标准事件 → [HisInboundCallback]。
 * 路径保持 `/api/integration/his/events`，与模拟器默认 webhook 一致；鉴权与配置均在本包。
 */
@RestController
@RequestMapping("/api/integration/his")
class NeusoftMockInboundController(
	private val props: NeusoftMockAdapterProperties,
	private val adapter: HisIntegrationAdapter,
	private val callback: HisInboundCallback,
) {
	private val log = LoggerFactory.getLogger(NeusoftMockInboundController::class.java)

	@PostMapping("/events")
	fun events(
		request: HttpServletRequest,
		@RequestHeader(value = "X-HIS-Token", required = false) token: String?,
		@RequestHeader(value = "X-Request-Id", required = false) requestId: String?,
		@RequestHeader(value = "X-Hospital-Code", required = false) hospitalCode: String?,
		@RequestHeader(value = "X-Forwarded-For", required = false) forwardedFor: String?,
	): ResponseEntity<Map<String, Any?>> {
		assertToken(token)
		assertClientIp(clientIp(request, forwardedFor))
		val bodyText = StreamUtils.copyToString(request.inputStream, StandardCharsets.UTF_8)
		val headers = LinkedHashMap<String, String>()
		request.headerNames?.toList()?.forEach { name ->
			val v = request.getHeader(name)
			if (!v.isNullOrBlank()) headers[name] = v
		}
		if (!hospitalCode.isNullOrBlank() && headers.keys.none { it.equals("X-Hospital-Code", true) }) {
			headers["X-Hospital-Code"] = hospitalCode.trim()
		}
		// 护理侧已下线的服务：确认收到但不产生标准事件，避免 HIS 因 400 整帧重推。
		val ignored = ignoredActionOf(bodyText)
		if (ignored != null) {
			log.info("HIS 入站已忽略（护理不消费）action={} requestId={}", ignored, requestId)
			return ResponseEntity.ok(
				mapOf(
					"code" to 1,
					"message" to "ignored",
					"data" to mapOf("action" to ignored, "ignored" to true),
				),
			)
		}
		val raw = InboundRawRequest(
			headers = headers,
			contentType = request.contentType,
			bodyText = bodyText,
		)
		val events = try {
			adapter.inbound(raw)
		} catch (ex: IllegalArgumentException) {
			throw ResponseStatusException(HttpStatus.BAD_REQUEST, ex.message ?: "入站转换失败")
		} catch (ex: Exception) {
			throw ResponseStatusException(HttpStatus.BAD_REQUEST, "入站转换失败: ${ex.message}")
		}
		if (events.isEmpty()) {
			throw ResponseStatusException(HttpStatus.BAD_REQUEST, "adapter 未产生标准事件")
		}
		val ack = callback.accept(events, requestId)
		val eventRows = ack.events.map { ev ->
			mapOf(
				"eventId" to ev.messageId,
				"processStatus" to ev.status.name,
				"duplicate" to ev.duplicate,
				"errorMsg" to ev.error?.message,
			)
		}
		val data = mapOf("events" to eventRows)
		val failed = ack.events.any { it.status == InboundStatus.FAILED || it.status == InboundStatus.REJECTED }
		// 与护理 ApiResult 外壳对齐；任一 FAILED → 非 2xx，避免 HIS/mock 把落库失败当成功
		if (failed) {
			val tip = ack.events.firstOrNull { it.status == InboundStatus.FAILED || it.status == InboundStatus.REJECTED }?.error?.message
				?: "入站落库失败"
			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
				mapOf("code" to 400, "message" to tip, "data" to data),
			)
		}
		return ResponseEntity.ok(mapOf("code" to 1, "message" to "ok", "data" to data))
	}

	fun assertToken(token: String?) {
		val expected = props.inboundToken.trim()
		if (expected.isEmpty()) {
			throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "HIS 入站未配置 token")
		}
		if (token.isNullOrBlank() || token.trim() != expected) {
			throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "HIS 入站鉴权失败")
		}
	}

	fun assertClientIp(remoteAddr: String?) {
		val allowed = props.allowedIpSet()
		if (allowed.isEmpty()) return
		val ip = remoteAddr?.trim().orEmpty()
		if (ip.isEmpty() || ip !in allowed) {
			throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "HIS 入站来源 IP 不在白名单")
		}
	}

	companion object {
		private val objectMapper = ObjectMapper()

		/**
		 * HIS 会推、但护理侧不消费的厂家服务：确认收到，不产生标准事件。
		 * - 发药/退药（OI0089 / OI0223）：收药核对模块已下线；
		 * - 作废检验/检查申请单（LD0028 / CD0050）：护理不按申请单作废，申请单对应的作业与待办
		 *   由「作废医嘱」带申请单号一并关闭（见 HisClinicalSyncService.applyOrder）。
		 * 不加这一层，adapter 会抛「未支持 action」→ 400，HIS 整帧重推。
		 */
		private val IGNORED_ACTIONS = setOf(
			"regIpSendMedicineRecords",
			"deleteIpSendMedicineRecords",
			"deleteLabRequest",
			"deleteExamRequest",
		)

		/**
		 * 只读报文 action 判断是否在忽略清单；非 JSON、无 action 或未命中返回 null（走正常入站）。
		 * 不做任何报文语义解析——字段翻译仍归 [NeusoftMockInboundMapper]。
		 */
		fun ignoredActionOf(bodyText: String): String? {
			val action = runCatching {
				objectMapper.readTree(bodyText).path("action").asText("").trim()
			}.getOrNull().orEmpty()
			return action.takeIf { it.isNotEmpty() && it in IGNORED_ACTIONS }
		}

		fun clientIp(request: HttpServletRequest, forwardedFor: String?): String {
			val xff = forwardedFor?.trim().orEmpty()
			if (xff.isNotEmpty()) {
				return xff.split(',').first().trim()
			}
			return request.remoteAddr?.trim().orEmpty()
		}
	}
}
