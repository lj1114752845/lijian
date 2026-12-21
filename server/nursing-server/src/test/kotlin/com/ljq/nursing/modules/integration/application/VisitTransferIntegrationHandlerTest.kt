package com.ljq.nursing.modules.integration.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.LocationSnapshot
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.SubjectRef
import com.ljq.his.api.integration.VisitActions
import com.ljq.his.api.integration.VisitSnapshot
import com.ljq.his.api.integration.VisitTransferData
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisClinicalSyncService
import com.ljq.nursing.modules.his.application.HisMasterDataSyncService
import com.ljq.nursing.modules.his.application.HisPatientVisitSyncService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

class VisitTransferIntegrationHandlerTest {
	private val now = Instant.parse("2026-11-21T02:00:00Z")

	@Test
	fun `typed transfer message binds to standard visit action`() {
		val visits = mock<HisPatientVisitSyncService>()
		whenever(visits.apply(any(), any(), any())).thenReturn(HisApplySummary(updated = 1))
		val registry = IntegrationInboundBindingRegistry(
			listOf(VisitTransferIntegrationHandler(visits)),
			mock<HisMasterDataSyncService>(),
			visits,
			mock<HisClinicalSyncService>(),
			jacksonObjectMapper().registerModule(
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
			),
		)
		val message = IntegrationMessage(
			messageId = "M-TRANSFER-1",
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.VISIT,
			action = VisitActions.TRANSFERRED,
			occurredAt = now,
			aggregate = AggregateRef("VISIT", "ZY1", 3),
			subject = SubjectRef(patientId = "P1", visitNo = "ZY1"),
			data = VisitTransferData(
				from = LocationSnapshot(wardCode = "W01", bedNo = "01"),
				to = LocationSnapshot(wardCode = "W02", bedNo = "08"),
				transferredAt = now,
				visitNo = "ZY1",
				patientId = "P1",
				status = "TRANSFER",
				wardCode = "W02",
				visit = VisitSnapshot(visitNo = "ZY1", wardCode = "W02", bedNo = "08"),
			),
		)

		val result = registry.dispatch(message)!!

		assertEquals(1, result.summary.updated)
		verify(visits).apply(
			eq(IntegrationCategories.VISIT),
			eq(VisitActions.TRANSFERRED),
			argThat<JsonNode> { path("visit").path("wardCode").asText() == "W02" && path("to").path("wardCode").asText() == "W02" },
		)
	}
}
