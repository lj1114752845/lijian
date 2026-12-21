package com.ljq.his.adapter.neusoftmock

import com.ljq.his.api.integration.BloodActions
import com.ljq.his.api.integration.CareOpActions
import com.ljq.his.api.integration.CareOpScanActions
import com.ljq.his.api.integration.InfusionActions
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.MedInjectActions
import com.ljq.his.api.integration.MedOralActions
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.SkinActions
import com.ljq.his.api.integration.SpecimenActions
import com.ljq.his.api.integration.VisitActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class NeusoftMockOutboundRoutesTest {

	@Test
	fun `routes order review by category and action`() {
		assertEquals(
			"/RegOrder/review",
			NeusoftMockOutboundRoutes.pathFor(IntegrationCategories.ORDER, OrderActions.REVIEW_SUBMITTED),
		)
		assertEquals(
			"regOrderOpenReview",
			NeusoftMockOutboundRoutes.actionFor(IntegrationCategories.ORDER, OrderActions.REVIEW_SUBMITTED),
		)
	}

	@Test
	fun `routes blood event to HIRP014 endpoint`() {
		assertEquals(
			"/BloodPoint/BloodEvent",
			NeusoftMockOutboundRoutes.pathFor(IntegrationCategories.BLOOD, BloodActions.START),
		)
		assertEquals(
			"createBloodEvent",
			NeusoftMockOutboundRoutes.actionFor(IntegrationCategories.BLOOD, BloodActions.START),
		)
	}

	@Test
	fun `routes all seven bedside categories to OrderExecuteEvent`() {
		val routes = listOf(
			IntegrationCategories.MED_ORAL to MedOralActions.EXEC,
			IntegrationCategories.MED_INJECT to MedInjectActions.EXEC,
			IntegrationCategories.INFUSION to InfusionActions.START,
			IntegrationCategories.SKIN to SkinActions.RESULT,
			IntegrationCategories.SPECIMEN to SpecimenActions.EXEC,
			IntegrationCategories.CARE_OP to CareOpActions.EXEC,
			IntegrationCategories.CARE_OP_SCAN to CareOpScanActions.EXEC,
		)
		for ((category, action) in routes) {
			assertEquals("/Order/OrderExecuteEvent", NeusoftMockOutboundRoutes.pathFor(category, action), category)
			assertEquals("createOrderExecuteEvent", NeusoftMockOutboundRoutes.actionFor(category, action), category)
		}
	}

	@Test
	fun `rejects categories without an outbound route`() {
		assertThrows(IllegalArgumentException::class.java) {
			NeusoftMockOutboundRoutes.pathFor(IntegrationCategories.VISIT, VisitActions.ADMITTED)
		}
		assertThrows(IllegalArgumentException::class.java) {
			NeusoftMockOutboundRoutes.actionFor(IntegrationCategories.VISIT, VisitActions.ADMITTED)
		}
	}

	@Test
	fun `translates internal blood codes to HIRP014`() {
		assertEquals("9", NeusoftBloodEventCodes.toVendor(BloodActions.RECEIVE))
		assertEquals("10", NeusoftBloodEventCodes.toVendor(BloodActions.START))
		assertEquals("14", NeusoftBloodEventCodes.toVendor(BloodActions.OBSERVE))
		assertEquals("15", NeusoftBloodEventCodes.toVendor(BloodActions.END))
		// 中止输血复用 END(15)：HIRP014 无独立中止事件
		assertEquals("15", NeusoftBloodEventCodes.toVendor(BloodActions.ABORT))
		assertEquals("16", NeusoftBloodEventCodes.toVendor(BloodActions.POST_OBSERVE))
		assertEquals("12", NeusoftBloodEventCodes.toVendor(BloodActions.RECYCLE))
		assertEquals("17", NeusoftBloodEventCodes.toVendor(BloodActions.RECORD))
		assertEquals("11", NeusoftBloodEventCodes.toVendor(BloodActions.TOUR))
		assertEquals("13", NeusoftBloodEventCodes.toVendor(BloodActions.DESTROY))
		// 文书节点使用 mock 扩展码；HIRP014 无输血反应编码，走独立的输血不良反应服务
		assertEquals("18", NeusoftBloodEventCodes.toVendor(BloodActions.PRE_ASSESS))
		assertEquals("19", NeusoftBloodEventCodes.toVendor(BloodActions.VITAL))
		assertEquals("20", NeusoftBloodEventCodes.toVendor(BloodActions.POST_ASSESS))
		assertEquals("21", NeusoftBloodEventCodes.toVendor(BloodActions.REACTION))
	}
}
