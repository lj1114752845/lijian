package com.ljq.nursing.modules.his.application.outbound

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.HisIntegrationAdapter
import com.ljq.his.api.integration.Actor
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.DeliveryAck
import com.ljq.his.api.integration.DeliveryStatus
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationError
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.SkinActions
import com.ljq.his.api.integration.SkinTestResultData
import com.ljq.his.api.integration.SubjectRef
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.his.infra.HisOutboundLogJdbcRepository
import com.ljq.nursing.modules.integration.infra.IntegrationMessageCodec
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HisOutboundGatewayTest {
	@Mock
	lateinit var adapter: HisIntegrationAdapter

	@Mock
	lateinit var logs: HisOutboundLogJdbcRepository

	@Mock
	lateinit var careRules: CareRuleEngine

	private lateinit var gateway: HisOutboundGateway
	private val now = Instant.parse("2026-11-26T02:00:00Z")

	@BeforeEach
	fun setUp() {
		val mapper = jacksonObjectMapper().registerModule(
			com.fasterxml.jackson.databind.module.SimpleModule().addSerializer(
				Instant::class.java,
				object : com.fasterxml.jackson.databind.JsonSerializer<Instant>() {
					override fun serialize(
						value: Instant,
						gen: com.fasterxml.jackson.core.JsonGenerator,
						serializers: com.fasterxml.jackson.databind.SerializerProvider,
					) = gen.writeString(value.toString())
				},
			),
		)
		gateway = HisOutboundGateway(adapter, logs, IntegrationMessageCodec(mapper), mapper, careRules)
	}

	@Test
	fun `blank message id is rejected before delivery`() {
		assertThrows(IllegalArgumentException::class.java) { skinMessage().copy(messageId = " ") }
		verify(adapter, never()).deliver(any(), any())
	}

	@Test
	fun `blank action is rejected by standard registry`() {
		assertThrows(IllegalArgumentException::class.java) { skinMessage().copy(action = " ") }
		verify(adapter, never()).deliver(any(), any())
	}

	@Test
	fun `accepted standard message is audited and rules wait for local commit`() {
		val message = skinMessage()
		val rawAck = """{"code":"SUCCESS","ackCode":"AA","id":"HIS-ACK-1"}"""
		stubPending()
		whenever(adapter.deliver(any(), any())).thenReturn(
			DeliveryAck(
				messageId = message.messageId,
				status = DeliveryStatus.ACCEPTED,
				rawResponse = rawAck,
				httpStatus = 200,
				vendorPath = "/Order/OrderExecuteEvent",
			),
		)

		val result = gateway.push(message)

		assertTrue(result.ok)
		assertEquals(HisOutboundStatus.SUCCESS, result.status)
		assertEquals(IntegrationCategories.SKIN, result.category)
		assertEquals(SkinActions.RESULT, result.action)
		verify(adapter).deliver(eq(message), any())
		val requestJson = argumentCaptor<String>()
		verify(logs).insertPending(eq("R1"), eq("SKIN"), eq("RESULT"), requestJson.capture(), any())
		assertTrue(requestJson.firstValue.contains("\"category\":\"SKIN\""))
		assertTrue(requestJson.firstValue.contains("\"action\":\"RESULT\""))
		assertFalse(requestJson.firstValue.contains("hisEcho"))
		verify(logs).updateResult(
			eq("R1"), eq("SKIN"), eq("RESULT"), eq(HisOutboundStatus.SUCCESS), eq(rawAck), eq(null), any(),
			eq("/Order/OrderExecuteEvent"),
		)
		verify(careRules, never()).publishHisOutbound(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(),
		)

		result.publishAfterCommit()

		verify(careRules).publishHisOutbound(
			eq(SkinActions.RESULT), eq("R1"), eq("P1"), eq("V1"), eq("ZY1"), any(), eq("SKIN"), any(), eq(now),
		)
	}

	@Test
	fun `cached success skips adapter delivery`() {
		val message = skinMessage()
		whenever(logs.findByRequest("R1", "SKIN", "RESULT")).thenReturn(
			HisOutboundLogJdbcRepository.LogRow(
				id = 1,
				requestId = "R1",
				category = "SKIN",
				action = "RESULT",
				status = HisOutboundStatus.SUCCESS,
				responseJson = "{}",
			),
		)

		val result = gateway.push(message)

		assertEquals(HisOutboundStatus.SUCCESS, result.status)
		verify(adapter, never()).deliver(any(), any())
		verify(careRules, never()).publishHisOutbound(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(),
		)
	}

	@Test
	fun `duplicate ack releases nursing business without another delivery`() {
		val message = skinMessage()
		stubPending()
		whenever(adapter.deliver(any(), any())).thenReturn(
			DeliveryAck(messageId = "R1", status = DeliveryStatus.DUPLICATE),
		)

		val result = gateway.push(message)

		assertEquals(HisOutboundStatus.DUPLICATE, result.status)
		assertDoesNotThrow { HisOutboundStatus.requireAck(result, "执行提交失败") }
		verify(logs).updateResult(
			eq("R1"), eq("SKIN"), eq("RESULT"), eq(HisOutboundStatus.DUPLICATE), eq(null), eq(null), any(), eq(null),
		)
	}

	@Test
	fun `permanent his failure does not release nursing business or trigger rules`() {
		val message = skinMessage()
		stubPending()
		whenever(adapter.deliver(any(), any())).thenReturn(
			DeliveryAck(
				messageId = "R1",
				status = DeliveryStatus.PERMANENT_FAILURE,
				error = IntegrationError("HIS_REJECTED", "down", false),
				vendorPath = "/p",
			),
		)

		val result = gateway.push(message)
		result.publishAfterCommit()

		assertFalse(result.ok)
		assertEquals(HisOutboundStatus.FAILED, result.status)
		assertEquals("down", result.errorMsg)
		val ex = assertThrows(BizException::class.java) { HisOutboundStatus.requireAck(result, "执行提交失败") }
		assertTrue(ex.message.orEmpty().contains("down"))
		verify(logs).updateResult(
			eq("R1"), eq("SKIN"), eq("RESULT"), eq(HisOutboundStatus.FAILED), eq(null), eq("down"), any(), eq("/p"),
		)
		verify(careRules, never()).publishHisOutbound(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(),
		)
	}

	@Test
	fun `unsupported action is not treated as accepted`() {
		val message = skinMessage()
		stubPending()
		whenever(adapter.deliver(any(), any())).thenReturn(
			DeliveryAck(messageId = "R1", status = DeliveryStatus.UNSUPPORTED),
		)

		val result = gateway.push(message)

		assertEquals(HisOutboundStatus.UNSUPPORTED, result.status)
		assertFalse(result.ok)
	}

	@Test
	fun `ack with different message id is rejected`() {
		val message = skinMessage()
		stubPending()
		whenever(adapter.deliver(any(), any())).thenReturn(
			DeliveryAck(messageId = "OTHER", status = DeliveryStatus.ACCEPTED, rawResponse = "{}"),
		)

		val result = gateway.push(message)

		assertFalse(result.ok)
		assertEquals("HIS 应答 messageId 与请求不一致", result.errorMsg)
		verify(logs).updateResult(
			eq("R1"), eq("SKIN"), eq("RESULT"), eq(HisOutboundStatus.FAILED), eq("{}"),
			eq("HIS 应答 messageId 与请求不一致"), any(), eq(null),
		)
	}

	@Test
	fun `adapter exception is a failed delivery without retry scheduling`() {
		val message = skinMessage()
		stubPending()
		whenever(adapter.deliver(any(), any())).thenThrow(IllegalStateException("offline"))

		val result = gateway.push(message)

		assertFalse(result.ok)
		assertEquals(HisOutboundStatus.FAILED, result.status)
		assertTrue(result.errorMsg.orEmpty().contains("offline"))
		verify(adapter).deliver(eq(message), any())
	}

	@Test
	fun `pending race does not deliver a second copy`() {
		val message = skinMessage()
		whenever(logs.findByRequest("R1", "SKIN", "RESULT")).thenReturn(null)
		whenever(logs.insertPending(any(), any(), any(), any(), any())).thenReturn(false)

		val result = gateway.push(message)

		assertFalse(result.ok)
		assertTrue(result.errorMsg.orEmpty().contains("正在处理"))
		verify(adapter, never()).deliver(any(), any())
	}

	@Test
	fun `all non acknowledged statuses are rejected`() {
		for (status in listOf(HisOutboundStatus.PENDING, HisOutboundStatus.FAILED, HisOutboundStatus.UNSUPPORTED, "INVALID")) {
			val result = HisOutboundPushResult(status = status, errorMsg = "not confirmed")
			assertThrows(BizException::class.java) { HisOutboundStatus.requireAck(result, "执行提交失败") }
		}
		assertNull(HisOutboundPushResult(status = HisOutboundStatus.SUCCESS).errorMsg)
	}

	private fun stubPending() {
		whenever(logs.findByRequest("R1", "SKIN", "RESULT")).thenReturn(null)
		whenever(logs.insertPending(any(), any(), any(), any(), any())).thenReturn(true)
	}

	private fun skinMessage(): IntegrationMessage<SkinTestResultData> = IntegrationMessage(
		messageId = "R1",
		direction = Direction.OUT,
		messageKind = MessageKind.EVENT,
		category = IntegrationCategories.SKIN,
		action = SkinActions.RESULT,
		occurredAt = now,
		aggregate = AggregateRef("EXEC_PLAN", "EP1", 1),
		subject = SubjectRef(patientId = "P1", visitId = "V1", visitNo = "ZY1"),
		data = SkinTestResultData(
			execPlanId = "EP1",
			orderId = "O1",
			actionName = "皮试结果",
			result = "NEGATIVE",
			recordId = "SR1",
			recorder = Actor("N1", "护士"),
			recordedAt = now,
		),
	)
}
