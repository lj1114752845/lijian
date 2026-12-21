package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderData
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 厂家报文键归一：hisOrderId/hisIssueId/cureNo → 标准键，双键并存时不得静默覆盖。 */
class NeusoftIntegrationMessageFactoryTest {
	private val factory = NeusoftIntegrationMessageFactory(ObjectMapper())

	@Test
	fun `rejects hisOrderId and orderId when values conflict`() {
		val ex = assertThrows<IllegalArgumentException> {
			factory.create(
				eventId = "E-ALIAS-1",
				category = IntegrationCategories.ORDER,
				action = OrderActions.CREATED,
				hospitalCode = "H1",
				message = mapOf(
					"hisOrderId" to "ORD-A",
					"orderId" to "ORD-B",
					"cureNo" to "ZY1",
				),
			)
		}
		assertTrue(ex.message!!.contains("取值不同"), "实际: ${ex.message}")
	}

	@Test
	fun `accepts duplicate keys carrying the same value`() {
		val message = factory.create(
			eventId = "E-ALIAS-2",
			category = IntegrationCategories.ORDER,
			action = OrderActions.CREATED,
			hospitalCode = "H1",
			message = mapOf(
				"hisOrderId" to "ORD-SAME",
				"orderId" to "ORD-SAME",
				"cureNo" to "ZY1",
			),
		)
		assertEquals("ORD-SAME", message.aggregate.id)
		assertEquals("ORD-SAME", (message.data as OrderData).orderId)
	}

	@Test
	fun `normalizes legacy hisOrderId alone to orderId`() {
		val message = factory.create(
			eventId = "E-ALIAS-3",
			category = IntegrationCategories.ORDER,
			action = OrderActions.CREATED,
			hospitalCode = "H1",
			message = mapOf(
				"hisOrderId" to "ORD-ONLY",
				"cureNo" to "ZY1",
			),
		)
		assertEquals("ORD-ONLY", (message.data as OrderData).orderId)
		assertEquals("ZY1", message.subject?.visitNo)
	}
}
