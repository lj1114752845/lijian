package com.ljq.nursing.modules.orderexec.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HisOrderReviewPolicyTest {

	private fun existing(
		status: String,
		itemCode: String = "YP_QMS",
		itemName: String = "青霉素皮试",
		dose: String = "0.1",
	) = HisOrderReviewPolicy.Existing(
		reviewStatus = status,
		reviewChanged = false,
		reviewPriorItem = null,
		reviewTime = null,
		reviewerId = "N1",
		reviewerName = "赵护士",
		reviewRemark = "剂量可疑",
		reviewOutboundRequestId = "OR-1-REJECTED",
		itemCode = itemCode,
		itemName = itemName,
		dose = dose,
		doseUnit = "ml",
		freqCode = "ONCE",
		routeCode = "ID",
		orderControl = "NW",
		startTimeKey = null,
		stopTimeKey = null,
		skinTestRequired = true,
	)

	private fun incoming(
		itemCode: String = "YP_QMS",
		itemName: String = "青霉素皮试",
		dose: String = "0.1",
		orderStatus: String? = "NEW",
		skinTestRequired: Boolean? = true,
	) = HisOrderReviewPolicy.Incoming(
		itemCode = itemCode,
		itemName = itemName,
		dose = dose,
		doseUnit = "ml",
		freqCode = "ONCE",
		routeCode = "ID",
		orderControl = "NW",
		startTimeKey = null,
		stopTimeKey = null,
		skinTestRequired = skinTestRequired,
		orderStatus = orderStatus,
	)

	@Test
	fun `rejected then doctor update always reopens pending`() {
		// 内容完全一样也要重开：退回后医生再推就是请护士再审
		val d = HisOrderReviewPolicy.decide(existing(OrderReviewStatuses.REJECTED), incoming())
		assertEquals(OrderReviewStatuses.PENDING, d.reviewStatus)
		assertTrue(d.reviewChanged)
		assertTrue(d.clearReviewMeta)
		assertEquals("青霉素皮试", d.reviewPriorItem)
	}

	@Test
	fun `rejected then content change reopens with prior item`() {
		val d = HisOrderReviewPolicy.decide(
			existing(OrderReviewStatuses.REJECTED),
			incoming(itemCode = "YP_NS", itemName = "0.9%氯化钠注射液", dose = "100", skinTestRequired = false),
		)
		assertEquals(OrderReviewStatuses.PENDING, d.reviewStatus)
		assertTrue(d.reviewChanged)
		assertEquals("青霉素皮试", d.reviewPriorItem)
	}

	@Test
	fun `approved same content keeps approved`() {
		val d = HisOrderReviewPolicy.decide(existing(OrderReviewStatuses.APPROVED), incoming())
		assertEquals(OrderReviewStatuses.APPROVED, d.reviewStatus)
		assertFalse(d.reviewChanged)
		assertFalse(d.clearReviewMeta)
	}

	@Test
	fun `approved content change reopens`() {
		val d = HisOrderReviewPolicy.decide(
			existing(OrderReviewStatuses.APPROVED),
			incoming(itemCode = "YP_NS", itemName = "0.9%氯化钠注射液", dose = "100", skinTestRequired = false),
		)
		assertEquals(OrderReviewStatuses.PENDING, d.reviewStatus)
		assertTrue(d.reviewChanged)
		assertTrue(d.clearReviewMeta)
		assertEquals("青霉素皮试", d.reviewPriorItem)
	}

	@Test
	fun `cancelled does not reopen review`() {
		val d = HisOrderReviewPolicy.decide(
			existing(OrderReviewStatuses.REJECTED),
			incoming(orderStatus = "CANCELLED"),
		)
		assertEquals(OrderReviewStatuses.REJECTED, d.reviewStatus)
		assertFalse(d.clearReviewMeta)
	}
}
