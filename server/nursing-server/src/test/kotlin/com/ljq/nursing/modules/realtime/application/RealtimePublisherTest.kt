package com.ljq.nursing.modules.realtime.application

import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.support.TransactionSynchronizationManager

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RealtimePublisherTest {

	@Mock
	lateinit var hub: WardRealtimeHub

	@Mock
	lateinit var visits: CoreVisitJdbcRepository

	@Mock
	lateinit var beds: BedJdbcRepository

	@BeforeEach
	fun setUp() {
		whenever(beds.findEnabledWards()).thenReturn(emptyList())
	}

	private fun publisher() = RealtimePublisher(hub, visits, beds)

	private fun stubHint(cureNo: String, hint: RealtimePublisher.VisitHint) {
		whenever(visits.findRealtimeVisitHint(cureNo)).thenReturn(
			CoreVisitJdbcRepository.RealtimeVisitHint(hint.wardCode, hint.bedNo, hint.patientName),
		)
	}

	@Test
	fun `taskChanged resolves ward patient and publishes`() {
		stubHint("C1", RealtimePublisher.VisitHint(wardCode = "NFK01", bedNo = "301-2", patientName = "张三"))
		publisher().taskChanged("C1", op = "CREATE")
		val captor = argumentCaptor<Map<String, Any?>>()
		verify(hub).publish(eq("NFK01"), captor.capture(), isNull())
		val payload = captor.firstValue
		assertEquals(RealtimeEventTypes.TASK_CHANGED, payload["type"])
		assertEquals("C1", payload["cureNo"])
		assertEquals("CREATE", payload["op"])
		assertEquals("NFK01", payload["wardCode"])
		assertEquals("张三", payload["patientName"])
		assertEquals("301-2", payload["bedNo"])
	}

	@Test
	fun `patientChanged fans out HIS ward code and nursing code`() {
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(
					id = 1,
					code = "NK1W",
					hisCode = "NFK01",
					name = "内科一病区",
					parentId = null,
					parentCode = null,
					parentName = null,
				),
			),
		)
		stubHint("C1", RealtimePublisher.VisitHint(wardCode = "NFK01", bedNo = "01", patientName = "李四"))
		publisher().patientChanged("C1", op = "ORDER")
		val wardCap = argumentCaptor<String>()
		val payloadCap = argumentCaptor<Map<String, Any?>>()
		verify(hub, times(2)).publish(wardCap.capture(), payloadCap.capture(), isNull())
		assertTrue(wardCap.allValues.contains("NK1W"))
		assertTrue(wardCap.allValues.contains("NFK01"))
		assertEquals("NK1W", payloadCap.firstValue["wardCode"])
		assertEquals("ORDER", payloadCap.firstValue["op"])
		assertEquals(RealtimeEventTypes.PATIENT_CHANGED, payloadCap.firstValue["type"])
		verify(beds, times(1)).findEnabledWards()
	}

	@Test
	fun `taskChanged skips when ward unknown`() {
		whenever(visits.findRealtimeVisitHint("X")).thenReturn(null)
		publisher().taskChanged("X", op = "CREATE")
		verify(hub, never()).publish(any(), any(), any())
	}

	@Test
	fun `taskChangedBroadcast fans out to all`() {
		publisher().taskChangedBroadcast(op = "ROLL")
		val captor = argumentCaptor<Map<String, Any?>>()
		verify(hub).publishAll(captor.capture(), isNull())
		assertTrue(captor.firstValue["type"] == RealtimeEventTypes.TASK_CHANGED)
		assertTrue(captor.firstValue["op"] == "ROLL")
	}

	@Test
	fun `taskChangedBroadcast waits for transaction commit`() {
		TransactionSynchronizationManager.initSynchronization()
		try {
			publisher().taskChangedBroadcast(op = "DISCHARGE_CLOSE")
			verifyNoInteractions(hub)

			TransactionSynchronizationManager.getSynchronizations().forEach { it.afterCommit() }

			val captor = argumentCaptor<Map<String, Any?>>()
			verify(hub).publishAll(captor.capture(), isNull())
			assertEquals("DISCHARGE_CLOSE", captor.firstValue["op"])
		} finally {
			TransactionSynchronizationManager.clearSynchronization()
		}
	}

	@Test
	fun `taskChanged forwards explicit excludeConnectionId`() {
		stubHint("C1", RealtimePublisher.VisitHint(wardCode = "NFK01", bedNo = null, patientName = "李四"))
		publisher().taskChanged("C1", op = "COMPLETE", excludeConnectionId = "jti-actor")
		verify(hub).publish(eq("NFK01"), any(), eq("jti-actor"))
	}
}
