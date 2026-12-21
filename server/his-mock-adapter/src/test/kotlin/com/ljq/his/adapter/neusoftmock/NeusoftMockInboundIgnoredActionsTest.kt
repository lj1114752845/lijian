package com.ljq.his.adapter.neusoftmock

import com.ljq.his.api.HisInboundBatchAck
import com.ljq.his.api.HisInboundCallback
import com.ljq.his.api.HisIntegrationAdapter
import com.ljq.his.api.integration.AdapterContext
import com.ljq.his.api.integration.DeliveryAck
import com.ljq.his.api.integration.DeliveryStatus
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationReceipt
import com.ljq.his.api.integration.ProcessingResult
import com.ljq.his.api.transport.InboundRawRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockHttpServletRequest
import java.nio.charset.StandardCharsets

/**
 * 收药/退药核对下线后：HIS 模拟器仍会推 OI0089 / OI0223。
 * adapter 必须确认收到且不抛「未支持 action」，否则整帧 400、HIS 反复重推。
 */
class NeusoftMockInboundIgnoredActionsTest {

	@Test
	fun `send medicine record is ignored`() {
		val body = """{"action":"regIpSendMedicineRecords","eventId":"E1","message":{"dispenseNo":"D1"}}"""
		assertEquals("regIpSendMedicineRecords", NeusoftMockInboundController.ignoredActionOf(body))
	}

	@Test
	fun `return medicine record is ignored`() {
		val body = """{"action":"deleteIpSendMedicineRecords","eventId":"E2","message":{}}"""
		assertEquals("deleteIpSendMedicineRecords", NeusoftMockInboundController.ignoredActionOf(body))
	}

	@Test
	fun `cancel lab and exam request are ignored`() {
		assertEquals(
			"deleteLabRequest",
			NeusoftMockInboundController.ignoredActionOf("""{"action":"deleteLabRequest","message":{"requestNo":"R1"}}"""),
		)
		assertEquals(
			"deleteExamRequest",
			NeusoftMockInboundController.ignoredActionOf("""{"action":"deleteExamRequest","message":{"requestNo":"R2"}}"""),
		)
	}

	@Test
	fun `other actions and non json bodies go through normal inbound`() {
		assertNull(NeusoftMockInboundController.ignoredActionOf("""{"action":"createOrder"}"""))
		assertNull(NeusoftMockInboundController.ignoredActionOf("""{"action":"createBloodIssue"}"""))
		assertNull(NeusoftMockInboundController.ignoredActionOf("<HL7/>"))
		assertNull(NeusoftMockInboundController.ignoredActionOf("""{"message":{}}"""))
		assertNull(NeusoftMockInboundController.ignoredActionOf(""))
	}

	@Test
	fun `ignored action is acked without adapter or nursing`() {
		val props = NeusoftMockAdapterProperties(inboundToken = "t")
		var adapted = false
		var accepted = false
		val adapter = object : HisIntegrationAdapter {
			override fun inbound(raw: InboundRawRequest): List<IntegrationMessage<IntegrationPayload>> {
				adapted = true
				return emptyList()
			}

			override fun deliver(
				message: IntegrationMessage<IntegrationPayload>,
				context: AdapterContext,
			): DeliveryAck<IntegrationReceipt> = DeliveryAck(
				messageId = message.messageId,
				status = DeliveryStatus.UNSUPPORTED,
			)
		}
		val callback = object : HisInboundCallback {
			override fun accept(
				events: List<IntegrationMessage<IntegrationPayload>>,
				requestId: String?,
			): HisInboundBatchAck {
				accepted = true
				return HisInboundBatchAck(
					events.map { ProcessingResult(messageId = it.messageId, status = InboundStatus.RECEIVED) },
				)
			}
		}
		val controller = NeusoftMockInboundController(props, adapter, callback)
		val body = """{"action":"regIpSendMedicineRecords","eventId":"E3","message":{"dispenseNo":"D1"}}"""
		val request = MockHttpServletRequest("POST", "/api/integration/his/events").apply {
			contentType = "application/json"
			setContent(body.toByteArray(StandardCharsets.UTF_8))
		}

		val resp = controller.events(request, "t", "R1", null, null)

		assertEquals(HttpStatus.OK, resp.statusCode)
		assertEquals("ignored", resp.body?.get("message"))
		@Suppress("UNCHECKED_CAST")
		val data = resp.body?.get("data") as Map<String, Any?>
		assertEquals("regIpSendMedicineRecords", data["action"])
		assertEquals(true, data["ignored"])
		assertFalse(adapted, "忽略的服务不应进入 mapper")
		assertFalse(accepted, "忽略的服务不应落护理入站流水")
	}
}
