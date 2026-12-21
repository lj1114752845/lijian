package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.Actor
import com.ljq.his.api.integration.AdapterContext
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.BloodActions
import com.ljq.his.api.integration.BloodEventReceipt
import com.ljq.his.api.integration.BloodEventReportData
import com.ljq.his.api.integration.CareOpActions
import com.ljq.his.api.integration.CareOpScanActions
import com.ljq.his.api.integration.DeliveryStatus
import com.ljq.his.api.integration.ExecutionReceipt
import com.ljq.his.api.integration.ExecutionReportData
import com.ljq.his.api.integration.InfusionActions
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.MedInjectActions
import com.ljq.his.api.integration.MedOralActions
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderReviewReceipt
import com.ljq.his.api.integration.OrderReviewSubmitData
import com.ljq.his.api.integration.ReviewResult
import com.ljq.his.api.integration.SkinActions
import com.ljq.his.api.integration.SkinTestResultData
import com.ljq.his.api.integration.SpecimenActions
import com.ljq.his.api.integration.SubjectRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

class NeusoftMockIntegrationAdapterTest {
	private val now = Instant.parse("2026-11-21T02:00:00Z")
	private val actor = Actor("N1", "护士")

	@Test
	fun `deliver maps standard order review to vendor request`() {
		val client = respondingClient("""{"code":"SUCCESS"}""")
		val adapter = adapterWith(client)
		val message = reviewMessage("OR-O1-APPROVED-g2", comboId = "C1")

		val ack = adapter.deliver(message, AdapterContext("neusoft-mock"))

		assertEquals(DeliveryStatus.ACCEPTED, ack.status)
		assertTrue(ack.receipt is OrderReviewReceipt)
		assertEquals("/RegOrder/review", ack.vendorPath)
		// 原始应答体原样透传，供出站流水与规则 Data.response 留证
		assertEquals("""{"code":"SUCCESS"}""", ack.rawResponse)
		verify(client).postJson(
			eq("/RegOrder/review"),
			check { body ->
				val root = body as Map<*, *>
				val refs = root["refs"] as Map<*, *>
				val outcome = root["outcome"] as Map<*, *>
				assertEquals(IntegrationCategories.ORDER, root["category"])
				assertEquals(OrderActions.REVIEW_SUBMITTED, root["action"])
				assertEquals("O1", refs["hisOrderId"])
				assertEquals("C1", refs["comboId"])
				assertEquals("APPROVED", outcome["statusCode"])
				assertFalse(root.containsKey("stepCode"))
				assertFalse(root.containsKey("eventCode"))
			},
			check { headers -> assertEquals("regOrderOpenReview", headers["X-HIP-Action"]) },
		)
	}

	@Test
	fun `deliver maps standard blood event to HIRP014 request`() {
		val client = respondingClient("""{"code":"SUCCESS"}""")
		val adapter = adapterWith(client)
		val message = IntegrationMessage(
			messageId = "BL-T1-START",
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.BLOOD,
			action = BloodActions.START,
			occurredAt = now,
			aggregate = AggregateRef(IntegrationCategories.BLOOD, "T1"),
			subject = SubjectRef("P1", "V1", "ZY1"),
			data = BloodEventReportData(
				transfusionId = "T1",
				bagId = "BAG-1",
				bagNo = "BAG1",
				actionName = "床旁输注",
				eventAt = now,
				operator = actor,
			),
		)

		val ack = adapter.deliver(message, AdapterContext("neusoft-mock"))

		assertEquals(DeliveryStatus.ACCEPTED, ack.status)
		assertTrue(ack.receipt is BloodEventReceipt)
		assertEquals("/BloodPoint/BloodEvent", ack.vendorPath)
		verify(client).postJson(
			eq("/BloodPoint/BloodEvent"),
			check { body ->
				val root = body as Map<*, *>
				val refs = root["refs"] as Map<*, *>
				val event = root["event"] as Map<*, *>
				assertEquals(IntegrationCategories.BLOOD, root["category"])
				assertEquals(BloodActions.START, root["action"])
				assertEquals("T1", refs["transfusionId"])
				assertEquals("BAG1", refs["bagNo"])
				assertEquals("10", event["eventCode"])
				assertEquals("床旁输注", event["eventName"])
				assertFalse(root.containsKey("stepCode"))
				assertFalse(root.containsKey("eventCode"))
			},
			check { headers -> assertEquals("createBloodEvent", headers["X-HIP-Action"]) },
		)
	}

	@Test
	fun `deliver accepts typed payloads for all seven bedside categories`() {
		for (case in bedsideCases()) {
			val client = respondingClient("""{"code":"SUCCESS"}""")
			val adapter = adapterWith(client)
			val message = bedsideMessage(case)

			val ack = adapter.deliver(message, AdapterContext("neusoft-mock"))

			assertEquals(DeliveryStatus.ACCEPTED, ack.status, "${case.category}/${case.action}")
			assertTrue(ack.receipt is ExecutionReceipt, "${case.category}/${case.action}")
			assertEquals("EP1", (ack.receipt as ExecutionReceipt).execPlanId)
			assertEquals("/Order/OrderExecuteEvent", ack.vendorPath)
			verify(client).postJson(
				eq("/Order/OrderExecuteEvent"),
				check { body ->
					val root = body as Map<*, *>
					val refs = root["refs"] as Map<*, *>
					val outcome = root["outcome"] as Map<*, *>
					assertEquals(case.category, root["category"])
					assertEquals(case.action, root["action"])
					assertEquals("O1", refs["hisOrderId"])
					assertEquals("EP1", refs["execPlanId"])
					assertEquals(case.actionName, outcome["statusName"])
					assertFalse(root.containsKey("stepCode"))
					assertFalse(root.containsKey("eventCode"))
					if (case.category == IntegrationCategories.SKIN) {
						assertEquals("NEGATIVE", outcome["result"])
						assertEquals("ST1", refs["recordId"])
					} else {
						assertEquals(1, outcome["execTimes"])
					}
				},
				check { headers -> assertEquals("createOrderExecuteEvent", headers["X-HIP-Action"]) },
			)
		}
	}

	@Test
	fun `deliver passes a custom action through an open bedside category`() {
		val client = respondingClient("""{"code":"SUCCESS"}""")
		val adapter = adapterWith(client)
		val case = BedsideCase(IntegrationCategories.INFUSION, "WARD_EXTRA_CHECK", "病区附加核对")
		val message = bedsideMessage(case)

		val ack = adapter.deliver(message, AdapterContext("neusoft-mock"))

		assertEquals(DeliveryStatus.ACCEPTED, ack.status)
		assertTrue(ack.receipt is ExecutionReceipt)
		verify(client).postJson(
			eq("/Order/OrderExecuteEvent"),
			check { body ->
				val root = body as Map<*, *>
				val outcome = root["outcome"] as Map<*, *>
				assertEquals(IntegrationCategories.INFUSION, root["category"])
				assertEquals("WARD_EXTRA_CHECK", root["action"])
				assertEquals("WARD_EXTRA_CHECK", outcome["statusCode"])
				assertEquals("病区附加核对", outcome["statusName"])
				assertFalse(root.containsKey("stepCode"))
				assertFalse(root.containsKey("eventCode"))
			},
			any(),
		)
	}

	// HTTP 2xx 但应答体不可信时不得判成功。
	@Test
	fun `2xx with empty body is retryable failure not success`() {
		val adapter = adapterResponding("")
		val ack = adapter.deliver(reviewMessage("OR-EMPTY"), AdapterContext("neusoft-mock"))
		assertEquals(DeliveryStatus.RETRYABLE_FAILURE, ack.status)
		assertTrue(ack.error!!.message.contains("应答体为空"), ack.error!!.message)
		assertNull(ack.receipt)
		// 证据保留原始空体，不冒充成功回执
		assertEquals("", ack.rawResponse)
	}

	@Test
	fun `2xx with non-JSON body is retryable failure not success`() {
		val adapter = adapterResponding("<html>ok</html>")
		val ack = adapter.deliver(reviewMessage("OR-HTML"), AdapterContext("neusoft-mock"))
		assertEquals(DeliveryStatus.RETRYABLE_FAILURE, ack.status)
		assertTrue(ack.error!!.message.contains("非 JSON"), ack.error!!.message)
		assertEquals("<html>ok</html>", ack.rawResponse)
	}

	@Test
	fun `2xx with JSON array body is retryable failure not success`() {
		val adapter = adapterResponding("[1,2]")
		val ack = adapter.deliver(reviewMessage("OR-ARR"), AdapterContext("neusoft-mock"))
		assertEquals(DeliveryStatus.RETRYABLE_FAILURE, ack.status)
		assertTrue(ack.error!!.message.contains("非 JSON 对象"), ack.error!!.message)
	}

	@Test
	fun `2xx with JSON lacking business ack structure is retryable failure`() {
		val adapter = adapterResponding("""{"data":1}""")
		val ack = adapter.deliver(reviewMessage("OR-NOSTRUCT"), AdapterContext("neusoft-mock"))
		assertEquals(DeliveryStatus.RETRYABLE_FAILURE, ack.status)
		assertTrue(ack.error!!.message.contains("缺少业务应答结构"), ack.error!!.message)
	}

	@Test
	fun `2xx with code FAIL keeps vendor failure message and raw evidence`() {
		val raw = """{"code":"FAIL","ackCode":"AE","message":"医嘱不存在"}"""
		val adapter = adapterResponding(raw)
		val ack = adapter.deliver(reviewMessage("OR-FAIL"), AdapterContext("neusoft-mock"))
		assertEquals(DeliveryStatus.RETRYABLE_FAILURE, ack.status)
		assertEquals("医嘱不存在", ack.error!!.message)
		assertEquals(raw, ack.rawResponse)
	}

	@Test
	fun `2xx duplicate acknowledgements are confirmations with receipts`() {
		val bodies = listOf(
			"""{"code":"DUPLICATE"}""",
			"""{"ackCode":"AD"}""",
			"""{"duplicate":true}""",
		)
		for ((index, body) in bodies.withIndex()) {
			val adapter = adapterResponding(body)
			val ack = adapter.deliver(reviewMessage("OR-DUP-$index"), AdapterContext("neusoft-mock"))
			assertEquals(DeliveryStatus.DUPLICATE, ack.status, body)
			assertTrue(ack.accepted, body)
			assertTrue(ack.receipt is OrderReviewReceipt, body)
			assertNull(ack.error, body)
			assertEquals(body, ack.rawResponse)
		}
	}

	private data class BedsideCase(
		val category: String,
		val action: String,
		val actionName: String,
	)

	private fun bedsideCases(): List<BedsideCase> = listOf(
		BedsideCase(IntegrationCategories.MED_ORAL, MedOralActions.EXEC, "口服执行"),
		BedsideCase(IntegrationCategories.MED_INJECT, MedInjectActions.EXEC, "注射执行"),
		BedsideCase(IntegrationCategories.INFUSION, InfusionActions.START, "开始输液"),
		BedsideCase(IntegrationCategories.SKIN, SkinActions.RESULT, "皮试结果"),
		BedsideCase(IntegrationCategories.SPECIMEN, SpecimenActions.EXEC, "标本采集"),
		BedsideCase(IntegrationCategories.CARE_OP, CareOpActions.EXEC, "护理操作"),
		BedsideCase(IntegrationCategories.CARE_OP_SCAN, CareOpScanActions.EXEC, "扫码护理操作"),
	)

	private fun bedsideMessage(case: BedsideCase): IntegrationMessage<IntegrationPayload> {
		val data: IntegrationPayload = if (case.category == IntegrationCategories.SKIN) {
			SkinTestResultData(
				execPlanId = "EP1",
				orderId = "O1",
				actionName = case.actionName,
				result = "NEGATIVE",
				recordId = "ST1",
				recorder = actor,
				recordedAt = now,
			)
		} else {
			ExecutionReportData(
				execPlanId = "EP1",
				orderId = "O1",
				actionName = case.actionName,
				execTimes = 1,
				executor = actor,
				occurredAt = now,
			)
		}
		return IntegrationMessage(
			messageId = "BED-${case.category}-${case.action}",
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = case.category,
			action = case.action,
			occurredAt = now,
			aggregate = AggregateRef(case.category, "EP1"),
			subject = SubjectRef("P1", "V1", "ZY1"),
			data = data,
		)
	}

	private fun reviewMessage(id: String, comboId: String? = null) = IntegrationMessage(
		messageId = id,
		direction = Direction.OUT,
		messageKind = MessageKind.EVENT,
		category = IntegrationCategories.ORDER,
		action = OrderActions.REVIEW_SUBMITTED,
		occurredAt = now,
		aggregate = AggregateRef("ORDER", "O1", 2),
		subject = SubjectRef("P1", "V1", "ZY1"),
		data = OrderReviewSubmitData(
			orderId = "O1",
			reviewGeneration = 2,
			result = ReviewResult.APPROVED,
			reviewer = actor,
			submittedAt = now,
			comboId = comboId,
		),
	)

	private fun respondingClient(bodyText: String?): NeusoftMockOutboundClient {
		val client = mock<NeusoftMockOutboundClient>()
		whenever(client.postJson(any(), any(), any())).thenReturn(
			NeusoftMockOutboundClient.HttpResult(200, bodyText),
		)
		return client
	}

	private fun adapterWith(client: NeusoftMockOutboundClient): NeusoftMockHisIntegrationAdapter =
		NeusoftMockHisIntegrationAdapter(
			NeusoftMockAdapterProperties(),
			jacksonObjectMapper().findAndRegisterModules(),
			client,
		)

	private fun adapterResponding(bodyText: String?): NeusoftMockHisIntegrationAdapter =
		adapterWith(respondingClient(bodyText))
}
