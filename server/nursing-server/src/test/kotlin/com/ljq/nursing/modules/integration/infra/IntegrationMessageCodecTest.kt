package com.ljq.nursing.modules.integration.infra
import com.ljq.nursing.modules.integration.infra.IntegrationMessageCodec
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.Actor
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.ExecutionReportData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.OrderReviewSubmitData
import com.ljq.his.api.integration.ReviewResult
import com.ljq.his.api.integration.SubjectRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

class IntegrationMessageCodecTest {
	private val codec = IntegrationMessageCodec(jacksonObjectMapper().findAndRegisterModules())

	@Test
	fun `roundtrip restores registered payload type`() {
		val now = Instant.parse("2026-11-21T02:00:00Z")
		val original = IntegrationMessage(
			messageId = "OR-1",
			direction = Direction.OUT,
			messageKind = MessageKind.COMMAND,
			category = IntegrationCategories.ORDER,
			action = OrderActions.REVIEW_SUBMITTED,
			occurredAt = now,
			aggregate = AggregateRef("ORDER", "O1", 3),
			subject = SubjectRef(patientId = "P1", visitId = "V1", visitNo = "ZY1"),
			data = OrderReviewSubmitData("O1", 3, ReviewResult.APPROVED, Actor("N1", "护士"), now),
		)

		val restored = codec.decode(codec.encode(original))

		assertEquals(original.aggregate, restored.aggregate)
		assertEquals(original.subject, restored.subject)
		assertEquals(original.data, restored.data)
		assertEquals(original.occurredAt, restored.occurredAt)
		assertEquals(original.direction, restored.direction)
		assertEquals(original.messageKind, restored.messageKind)
		assertEquals(original.category, restored.category)
		assertEquals(original.action, restored.action)
		assertEquals(original.contractVersion, restored.contractVersion)
		assertEquals(original.correlationId, restored.correlationId)
		assertEquals(original.messageId, restored.messageId)
		assertEquals(original, restored)
	}

	@Test
	fun `roundtrip resolves hospital custom action through open category`() {
		val now = Instant.parse("2026-11-21T02:00:00Z")
		val original = IntegrationMessage(
			messageId = "INF-W01-CUSTOM-1",
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.INFUSION,
			action = "WARD_EXTRA_CHECK",
			occurredAt = now,
			aggregate = AggregateRef("BEDSIDE_WORK", "BW1"),
			data = ExecutionReportData(
				execPlanId = "EP1",
				orderId = "O1",
				actionName = "病区自定义核对",
				executor = Actor("N1", "护士"),
				occurredAt = now,
			),
		)

		val restored = codec.decode(codec.encode(original))

		assertEquals(original, restored)
	}
}
