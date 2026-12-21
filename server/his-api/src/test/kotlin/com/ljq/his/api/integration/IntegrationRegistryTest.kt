package com.ljq.his.api.integration

import com.ljq.his.api.Direction
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * IntegrationRegistry 契约测试。
 *
 * 覆盖四类核心不变式：按 direction + category + action 精确路由、同名 action 跨类别隔离、
 * 开放出站类别接受医院自定义 action、以及载荷类型/方向/类别/契约版本校验与 ACK 确认语义。
 */
class IntegrationRegistryTest {
	/** 固定的业务发生时间，避免用例之间因时钟产生差异。 */
	private val now = Instant.parse("2026-11-21T02:00:00Z")

	/** 固定动作必须按其 category + action + direction 解析出正确的载荷、回执与 ACK 策略。 */
	@Test
	fun `standard action resolves by category action and direction`() {
		val action = IntegrationRegistry.require(
			IntegrationCategories.ORDER,
			OrderActions.REVIEW_SUBMITTED,
			Direction.OUT,
		)

		assertEquals(IntegrationCategories.ORDER, action.category)
		assertEquals(OrderReviewSubmitData::class, action.payloadType)
		assertEquals(OrderReviewReceipt::class, action.receiptType)
		assertEquals(DeliveryPolicy.ACK_FIRST, action.deliveryPolicy)
	}

	/** 同名 action（START）在 INFUSION 与 BLOOD 类别下应解析为不同的载荷类型。 */
	@Test
	fun `same action code resolves independently across categories`() {
		val infusion = IntegrationRegistry.require(IntegrationCategories.INFUSION, InfusionActions.START, Direction.OUT)
		val blood = IntegrationRegistry.require(IntegrationCategories.BLOOD, BloodActions.START, Direction.OUT)

		assertEquals(ExecutionReportData::class, infusion.payloadType)
		assertEquals(BloodEventReportData::class, blood.payloadType)
	}

	/** 开放出站类别应接受医院自定义 action，回填实际 code 并沿用该类别的载荷与 ACK 策略。 */
	@Test
	fun `open outbound category accepts hospital custom action`() {
		val action = IntegrationRegistry.require(IntegrationCategories.INFUSION, "WARD_EXTRA_CHECK", Direction.OUT)

		assertTrue(action.openAction)
		assertEquals("WARD_EXTRA_CHECK", action.code)
		assertEquals(ExecutionReportData::class, action.payloadType)
		assertEquals(DeliveryPolicy.ACK_FIRST, action.deliveryPolicy)
	}

	/** 载荷与注册契约一致的合法消息应通过 validate，不抛异常。 */
	@Test
	fun `valid message passes registry validation`() {
		val message = IntegrationMessage(
			messageId = "M1",
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.VISIT,
			action = VisitActions.TRANSFERRED,
			occurredAt = now,
			aggregate = AggregateRef("VISIT", "V1", 2),
			subject = SubjectRef(patientId = "P1", visitNo = "V1"),
			data = VisitTransferData(
				from = LocationSnapshot(wardCode = "W01"),
				to = LocationSnapshot(wardCode = "W02"),
				transferredAt = now,
			),
		)

		IntegrationRegistry.validate(message)
	}

	/** action 注册的 payloadType 与实际 data 不符时，validate 应抛异常并给出期望类型名。 */
	@Test
	fun `payload type must match resolved category action`() {
		val message = IntegrationMessage(
			messageId = "M2",
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.VISIT,
			action = VisitActions.ADMITTED,
			occurredAt = now,
			aggregate = AggregateRef("VISIT", "V1"),
			data = VisitTransferData(LocationSnapshot(), LocationSnapshot(), now),
		)

		val ex = assertFailsWith<IllegalArgumentException> {
			IntegrationRegistry.validate(message)
		}
		assertTrue(ex.message.orEmpty().contains("VisitEventData"))
	}

	/** direction、category 与 contractVersion 任一不符都应被 validate 拒绝。 */
	@Test
	fun `direction category and contract version are validated`() {
		val directionMessage = IntegrationMessage(
			messageId = "M3",
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.VISIT,
			action = VisitActions.TRANSFERRED,
			occurredAt = now,
			aggregate = AggregateRef("VISIT", "V1"),
			data = VisitTransferData(LocationSnapshot(), LocationSnapshot(), now),
		)
		assertFailsWith<IllegalArgumentException> { IntegrationRegistry.validate(directionMessage) }

		val categoryMessage = IntegrationMessage(
			messageId = "M3b",
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.ORDER,
			action = VisitActions.TRANSFERRED,
			occurredAt = now,
			aggregate = AggregateRef("VISIT", "V1"),
			data = VisitTransferData(LocationSnapshot(), LocationSnapshot(), now),
		)
		assertFailsWith<IllegalArgumentException> { IntegrationRegistry.validate(categoryMessage) }

		val versionMessage = IntegrationMessage(
			messageId = "M4",
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.VISIT,
			action = VisitActions.TRANSFERRED,
			contractVersion = 2,
			occurredAt = now,
			aggregate = AggregateRef("VISIT", "V1"),
			data = VisitTransferData(LocationSnapshot(), LocationSnapshot(), now),
		)
		assertFailsWith<IllegalArgumentException> { IntegrationRegistry.validate(versionMessage) }
	}

	/** 只有 ACCEPTED 与 DUPLICATE 的 DeliveryAck 才算业务确认，技术失败不算。 */
	@Test
	fun `only accepted and duplicate delivery ack are confirmations`() {
		val accepted = DeliveryAck<EmptyReceipt>("M5", DeliveryStatus.ACCEPTED)
		val duplicate = DeliveryAck<EmptyReceipt>("M6", DeliveryStatus.DUPLICATE)
		val failed = DeliveryAck<EmptyReceipt>("M7", DeliveryStatus.RETRYABLE_FAILURE)

		assertTrue(accepted.accepted)
		assertTrue(duplicate.accepted)
		assertFalse(failed.accepted)
	}
}
