package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.CustomEventData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.OrgActions
import com.ljq.his.api.integration.PatientActions
import com.ljq.his.api.integration.PatientSnapshot
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.his.api.integration.SurgeryData
import com.ljq.his.api.integration.VisitActions
import com.ljq.his.api.integration.VisitEventData
import com.ljq.his.api.integration.StaffData
import com.ljq.his.api.integration.SubjectRef
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.his.infra.HisInboundJdbcRepository
import com.ljq.nursing.modules.integration.application.IntegrationInboundBindingRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HisInboundServiceTest {

	@Mock lateinit var repo: HisInboundJdbcRepository
	@Mock lateinit var audit: HisInboundAuditWriter
	@Mock lateinit var masterData: HisMasterDataSyncService
	@Mock lateinit var patientVisit: HisPatientVisitSyncService
	@Mock lateinit var clinical: HisClinicalSyncService
	@Mock lateinit var careRules: CareRuleEngine
	@Mock lateinit var visits: AllergyJdbcRepository
	@Mock lateinit var txManager: PlatformTransactionManager

	private val mapper: ObjectMapper = jacksonObjectMapper()
	private lateinit var service: HisInboundService

	@BeforeEach
	fun setUp() {
		whenever(txManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		whenever(repo.findByMessageId(any())).thenReturn(null)
		whenever(
			audit.insertReceived(
				any(), any(), any(), any(), any(), any(), any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(1L)
		val bindings = IntegrationInboundBindingRegistry(emptyList(), masterData, patientVisit, clinical, mapper)
		service = HisInboundService(
			repo, audit, mapper, careRules, HisInboundRuleOnlyFallback(visits, mapper), bindings, txManager,
		)
	}

	@Test
	fun `outbound direction is rejected before idempotency lookup`() {
		val message = message("M-OUT", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData(), Direction.OUT)

		val result = service.dispatch(message)

		assertEquals(InboundStatus.REJECTED, result.status)
		assertEquals("INVALID_MESSAGE", result.error?.code)
		verifyNoInteractions(repo, audit, masterData, patientVisit, clinical, careRules)
	}

	@Test
	fun `duplicate APPLIED returns DUPLICATE without insert or binding`() {
		whenever(repo.findByMessageId("M-DUP")).thenReturn(HisInboundJdbcRepository.InboundLogRow(1, "M-DUP", "APPLIED"))

		val result = service.dispatch(message("M-DUP", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))

		assertEquals(InboundStatus.DUPLICATE, result.status)
		assertTrue(result.duplicate)
		verify(audit, never()).insertReceived(
			any(), any(), any(), any(), any(), any(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verifyNoInteractions(masterData)
	}

	@Test
	fun `custom event uses standard action and flattened facts for rule only processing`() {
		val data = CustomEventData(
			sourceRefId = "REF-1",
			visitNo = "ZY1",
			patientId = "P1",
			planName = "康复计划",
			facts = mapOf("needRehab" to true),
		)
		val message = message(
			"M-CUSTOM", IntegrationCategories.CUSTOM, "CUSTOM_REHAB_NOTICE", data,
			subject = SubjectRef(patientId = "P1", visitNo = "ZY1"), aggregateId = "REF-1",
		)
		visitContext()

		val result = service.dispatch(message, "req-1")

		assertEquals(InboundStatus.RULE_ONLY, result.status)
		verify(audit).mark(eq(1L), eq("RULE_ONLY"), eq(null), any())
		verify(careRules).publishHisInbound(
			argThat<HisRuleTrigger> {
				eventCode == "CUSTOM_REHAB_NOTICE" && patientId == "P1" && visitId == "10" && cureNo == "ZY1" &&
					payload["needRehab"] == true && payload["sourceRefId"] == "REF-1"
			},
			eq("M-CUSTOM"),
			eq("CUSTOM"),
			argThat<Map<String, Any?>> { this["needRehab"] == true && this["visitNo"] == "ZY1" },
			eq(message.occurredAt),
		)
	}

	@Test
	fun `custom event can resolve visitNo from subject`() {
		val message = message(
			"M-SUBJECT", IntegrationCategories.CUSTOM, "CUSTOM_REHAB_NOTICE",
			CustomEventData(sourceRefId = "REF-2", facts = mapOf("needRehab" to true)),
			subject = SubjectRef(patientId = "P1", visitNo = "ZY1"), aggregateId = "REF-2",
		)
		visitContext()

		val result = service.dispatch(message)

		assertEquals(InboundStatus.RULE_ONLY, result.status)
		verify(careRules).publishHisInbound(any(), eq("M-SUBJECT"), eq("CUSTOM"), any(), any())
	}

	@Test
	fun `custom event missing visitNo is rejected and audited`() {
		val message = message(
			"M-NO-VISIT", IntegrationCategories.CUSTOM, "CUSTOM_REHAB_NOTICE",
			CustomEventData(sourceRefId = "REF-3"), aggregateId = "REF-3",
		)

		val result = service.dispatch(message)

		assertEquals(InboundStatus.REJECTED, result.status)
		assertTrue(result.error?.message?.contains("visitNo") == true)
		verify(audit).markRejected(eq(1L), any(), any())
		verifyNoInteractions(careRules)
	}

	@Test
	fun `custom event unknown visit is rejected and audited`() {
		val message = message(
			"M-UNKNOWN", IntegrationCategories.CUSTOM, "CUSTOM_REHAB_NOTICE",
			CustomEventData(sourceRefId = "REF-4", visitNo = "ZY-NOT-EXIST"), aggregateId = "REF-4",
		)
		whenever(visits.findVisitByCureNo("ZY-NOT-EXIST")).thenReturn(null)

		val result = service.dispatch(message)

		assertEquals(InboundStatus.REJECTED, result.status)
		verify(audit).markRejected(eq(1L), any(), any())
		verifyNoInteractions(careRules)
	}

	@Test
	fun `custom event foreign patient is rejected instead of cross patient task`() {
		val message = message(
			"M-FOREIGN", IntegrationCategories.CUSTOM, "CUSTOM_REHAB_NOTICE",
			CustomEventData(sourceRefId = "REF-5", visitNo = "ZY1", patientId = "P-OTHER"), aggregateId = "REF-5",
		)
		visitContext()

		val result = service.dispatch(message)

		assertEquals(InboundStatus.REJECTED, result.status)
		assertTrue(result.error?.message?.contains("patientId") == true)
		verifyNoInteractions(careRules)
	}

	@Test
	fun `standard staff action applies through category action binding`() {
		whenever(masterData.apply(eq(IntegrationCategories.ORG), eq(OrgActions.STAFF_REGISTERED), any()))
			.thenReturn(HisApplySummary(created = 2, updated = 1))

		val result = service.dispatch(message("M-STAFF", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))

		assertEquals(InboundStatus.APPLIED, result.status)
		assertEquals(2, result.receipt?.created)
		assertEquals(1, result.receipt?.updated)
		verify(audit).mark(eq(1L), eq("APPLIED"), eq(null), any())
		verifyNoInteractions(careRules)
	}

	@Test
	fun `inbound business transaction uses read committed isolation`() {
		whenever(masterData.apply(eq(IntegrationCategories.ORG), eq(OrgActions.STAFF_REGISTERED), any()))
			.thenReturn(HisApplySummary(created = 1))

		service.dispatch(message("M-RC", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))

		verify(txManager).getTransaction(
			argThat<TransactionDefinition> { isolationLevel == TransactionDefinition.ISOLATION_READ_COMMITTED },
		)
	}

	@Test
	fun `registered standard action without nursing binding is audited as skipped APPLIED`() {
		val data = PatientSnapshot(patientId = "P1", name = "张三")
		val result = service.dispatch(message("M-PATIENT", IntegrationCategories.PATIENT, PatientActions.REGISTERED, data))

		assertEquals(InboundStatus.APPLIED, result.status)
		assertEquals(1, result.receipt?.skipped)
		verifyNoInteractions(masterData, patientVisit, clinical, careRules)
	}

	@Test
	fun `invalid payload type is rejected and audited`() {
		val message = message("M-BAD-DATA", IntegrationCategories.ORDER, "ORDER_CREATED", staffData())

		val result = service.dispatch(message)

		assertEquals(InboundStatus.REJECTED, result.status)
		verify(audit).markRejected(eq(1L), any(), any())
		verifyNoInteractions(clinical)
	}

	@Test
	fun `apply failure returns FAILED and records retryable error`() {
		whenever(masterData.apply(eq(IntegrationCategories.ORG), eq(OrgActions.STAFF_REGISTERED), any()))
			.thenThrow(RuntimeException("boom"))

		val result = service.dispatch(message("M-FAIL", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))

		assertEquals(InboundStatus.FAILED, result.status)
		assertEquals("INTERNAL_ERROR", result.error?.code)
		assertTrue(result.error?.retryable == true)
		verify(audit).markFailed(eq(1L), eq("RuntimeException: boom"), any())
	}

	@Test
	fun `FAILED message can retry and become APPLIED`() {
		whenever(repo.findByMessageId("M-RETRY")).thenReturn(HisInboundJdbcRepository.InboundLogRow(5, "M-RETRY", "FAILED"))
		whenever(masterData.apply(eq(IntegrationCategories.ORG), eq(OrgActions.STAFF_REGISTERED), any()))
			.thenReturn(HisApplySummary(created = 1))

		val result = service.dispatch(message("M-RETRY", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))

		assertEquals(InboundStatus.APPLIED, result.status)
		verify(audit).markRetryReceived(eq(5L), any())
		verify(audit).mark(eq(5L), eq("APPLIED"), eq(null), any())
	}

	@Test
	fun `failed discharge side effect rolls back and replays with the same messageId`() {
		val message = message(
			"M-DISCHARGE-RETRY", IntegrationCategories.VISIT, VisitActions.DISCHARGED,
			VisitEventData(visitNo = "ZY1", patientId = "P1"),
		)
		whenever(repo.findByMessageId(message.messageId)).thenReturn(
			null,
			HisInboundJdbcRepository.InboundLogRow(7, message.messageId, "FAILED"),
		)
		whenever(patientVisit.apply(eq(IntegrationCategories.VISIT), eq(VisitActions.DISCHARGED), any()))
			.thenThrow(RuntimeException("护理关闭失败"))
			.thenReturn(HisApplySummary(updated = 1))

		val failed = service.dispatch(message)
		val replayed = service.dispatch(message)

		assertEquals(InboundStatus.FAILED, failed.status)
		assertEquals(InboundStatus.APPLIED, replayed.status)
		verify(txManager).rollback(any())
		verify(txManager).commit(any())
		verify(audit).markRetryReceived(eq(7L), any())
		verify(audit).mark(eq(7L), eq("APPLIED"), eq(null), any())
		verifyNoInteractions(careRules)
	}

	@Test
	fun `different messageIds for same aggregate both apply`() {
		whenever(masterData.apply(eq(IntegrationCategories.ORG), eq(OrgActions.STAFF_REGISTERED), any()))
			.thenReturn(HisApplySummary(updated = 1))

		val first = service.dispatch(message("M-A", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))
		val second = service.dispatch(message("M-B", IntegrationCategories.ORG, OrgActions.STAFF_REGISTERED, staffData()))

		assertEquals(InboundStatus.APPLIED, first.status)
		assertEquals(InboundStatus.APPLIED, second.status)
		assertFalse(first.duplicate)
		assertFalse(second.duplicate)
		verify(masterData, times(2)).apply(eq(IntegrationCategories.ORG), eq(OrgActions.STAFF_REGISTERED), any())
	}

	@Test
	fun `rule publish failure keeps APPLIED and does not mark FAILED`() {
		val trigger = HisRuleTrigger("SURGERY_SCHEDULED", "P1", "10", "ZY1")
		whenever(clinical.apply(eq(IntegrationCategories.SURGERY), eq(SurgeryActions.SCHEDULED), any()))
			.thenReturn(HisApplySummary(created = 1, ruleTrigger = trigger))
		whenever(careRules.publishHisInbound(any(), any(), any(), any(), any()))
			.thenThrow(RuntimeException("规则引擎故障"))
		val data = SurgeryData(surgeryId = "S1", visitNo = "ZY1", surgeryName = "手术")

		val result = service.dispatch(message("M-RULE-FAIL", IntegrationCategories.SURGERY, SurgeryActions.SCHEDULED, data))

		assertEquals(InboundStatus.APPLIED, result.status)
		verify(audit).mark(eq(1L), eq("APPLIED"), eq(null), any())
		verify(audit, never()).markFailed(any(), any(), any())
	}

	@Test
	fun `rule publish failure does not block remaining triggers`() {
		val first = HisRuleTrigger("SURGERY_SCHEDULED", "P1", "10", "ZY1")
		val second = HisRuleTrigger("SURGERY_SCHEDULED", "P2", "20", "ZY2")
		whenever(clinical.apply(eq(IntegrationCategories.SURGERY), eq(SurgeryActions.SCHEDULED), any()))
			.thenReturn(HisApplySummary(created = 2).withTriggers(listOf(first, second)))
		whenever(careRules.publishHisInbound(eq(first), any(), any(), any(), any()))
			.thenThrow(RuntimeException("第一个触发失败"))
		val data = SurgeryData(surgeryId = "S1", visitNo = "ZY1", surgeryName = "手术")

		val result = service.dispatch(message("M-RULES", IntegrationCategories.SURGERY, SurgeryActions.SCHEDULED, data))

		assertEquals(InboundStatus.APPLIED, result.status)
		verify(careRules).publishHisInbound(eq(second), any(), any(), any(), any())
		verify(audit, never()).markFailed(any(), any(), any())
	}

	@Test
	fun `rules are published only after business transaction commits`() {
		val committed = AtomicBoolean(false)
		val trigger = HisRuleTrigger("SURGERY_SCHEDULED", "P1", "10", "ZY1")
		whenever(clinical.apply(eq(IntegrationCategories.SURGERY), eq(SurgeryActions.SCHEDULED), any()))
			.thenReturn(HisApplySummary(created = 1, ruleTrigger = trigger))
		doAnswer { committed.set(true); null }.whenever(txManager).commit(any())
		doAnswer { assertTrue(committed.get()); null }.whenever(careRules)
			.publishHisInbound(any(), any(), any(), any(), any())

		val result = service.dispatch(
			message(
				"M-AFTER-COMMIT", IntegrationCategories.SURGERY, SurgeryActions.SCHEDULED,
				SurgeryData(surgeryId = "S1", visitNo = "ZY1", surgeryName = "手术"),
			),
		)

		assertEquals(InboundStatus.APPLIED, result.status)
		verify(txManager).commit(any())
		verify(careRules).publishHisInbound(eq(trigger), any(), any(), any(), any())
	}

	@Test
	fun `rules are not published when business transaction rolls back`() {
		val trigger = HisRuleTrigger("SURGERY_SCHEDULED", "P1", "10", "ZY1")
		whenever(clinical.apply(eq(IntegrationCategories.SURGERY), eq(SurgeryActions.SCHEDULED), any()))
			.thenReturn(HisApplySummary(created = 1, ruleTrigger = trigger))
		doThrow(RuntimeException("审计失败")).whenever(audit).mark(any(), any(), anyOrNull(), any())

		val result = service.dispatch(
			message(
				"M-ROLLBACK", IntegrationCategories.SURGERY, SurgeryActions.SCHEDULED,
				SurgeryData(surgeryId = "S1", visitNo = "ZY1", surgeryName = "手术"),
			),
		)

		assertEquals(InboundStatus.FAILED, result.status)
		verify(txManager).rollback(any())
		verifyNoInteractions(careRules)
	}

	@Test
	fun `success mark joins main tx while failure marks stay independent`() {
		val mark = HisInboundAuditWriter::class.java.getMethod(
			"mark", java.lang.Long.TYPE, String::class.java, String::class.java, Instant::class.java,
		)
		assertEquals(
			org.springframework.transaction.annotation.Propagation.REQUIRED,
			mark.getAnnotation(org.springframework.transaction.annotation.Transactional::class.java).propagation,
		)
		val failed = HisInboundAuditWriter::class.java.getMethod(
			"markFailed", java.lang.Long.TYPE, String::class.java, Instant::class.java,
		)
		assertEquals(
			org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
			failed.getAnnotation(org.springframework.transaction.annotation.Transactional::class.java).propagation,
		)
		val retry = HisInboundAuditWriter::class.java.getMethod(
			"markRetryReceived", java.lang.Long.TYPE, Instant::class.java,
		)
		assertEquals(
			org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
			retry.getAnnotation(org.springframework.transaction.annotation.Transactional::class.java).propagation,
		)
	}

	private fun visitContext() {
		whenever(visits.findVisitByCureNo("ZY1")).thenReturn(
			AllergyJdbcRepository.VisitContext(
				visitId = 10L, patientId = "P1", medicalRecordNo = "MR1", cureNo = "ZY1", wardCode = "W01",
			),
		)
	}

	private fun staffData() = StaffData(staffId = "D1", staffName = "王医生", staffType = "DOCTOR")

	private fun <P : IntegrationPayload> message(
		id: String,
		category: String,
		action: String,
		data: P,
		direction: Direction = Direction.IN,
		subject: SubjectRef? = null,
		aggregateId: String = id,
	) = IntegrationMessage(
		messageId = id,
		direction = direction,
		messageKind = MessageKind.EVENT,
		category = category,
		action = action,
		occurredAt = Instant.parse("2026-11-21T02:00:00Z"),
		aggregate = AggregateRef(category, aggregateId),
		subject = subject,
		data = data,
	)
}
