package com.ljq.nursing.modules.his.application

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.OrgActions
import com.ljq.his.api.integration.ProcessingResult
import com.ljq.his.api.integration.StaffData
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class NursingInboundCallbackTest {

	@Mock lateinit var inbound: HisInboundService

	@Test
	fun `maps each standard message and keeps going when one fails`() {
		val applied = message("E1")
		val failed = message("E2")
		val duplicate = message("E3")
		whenever(inbound.dispatch(any(), anyOrNull())).thenAnswer { inv ->
			when (inv.getArgument<IntegrationMessage<*>>(0).messageId) {
				"E1" -> ProcessingResult("E1", InboundStatus.APPLIED)
				"E3" -> ProcessingResult("E3", InboundStatus.DUPLICATE, duplicate = true)
				else -> throw BizException.badRequest("入站落库失败")
			}
		}

		val ack = NursingInboundCallback(inbound).accept(listOf(applied, failed, duplicate), "req-1")

		assertEquals(3, ack.events.size)
		assertEquals(InboundStatus.APPLIED, ack.events[0].status)
		assertNull(ack.events[0].error)
		assertEquals(InboundStatus.REJECTED, ack.events[1].status)
		assertEquals("E2", ack.events[1].messageId)
		assertTrue(ack.events[1].error?.message?.contains("入站落库失败") == true)
		assertEquals(InboundStatus.DUPLICATE, ack.events[2].status)
		assertTrue(ack.events[2].duplicate)
	}

	private fun message(id: String) = IntegrationMessage(
		messageId = id,
		direction = Direction.IN,
		messageKind = MessageKind.EVENT,
		category = IntegrationCategories.ORG,
		action = OrgActions.STAFF_REGISTERED,
		occurredAt = Instant.parse("2026-11-21T02:00:00Z"),
		aggregate = AggregateRef(IntegrationCategories.ORG, "D1"),
		data = StaffData(staffId = "D1", staffName = "王医生", staffType = "DOCTOR"),
	)
}
