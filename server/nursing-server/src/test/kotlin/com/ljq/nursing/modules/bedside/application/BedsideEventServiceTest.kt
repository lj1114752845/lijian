package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.infra.BedsideEventJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundResultCarrier
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.dao.DuplicateKeyException
import java.time.Instant

/**
 * 床旁事件落库并发幂等（审查报告 一.10）：
 * 双击/并发同步骤时 subject_key 唯一键冲突不得冒 500，应复用已存在事件行。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedsideEventServiceTest {
	@Mock lateinit var events: BedsideEventJdbcRepository

	private val mapper = jacksonObjectMapper()
	private val actor = AuditActor(empNo = "N1", name = "护士")

	private fun service() = BedsideEventService(events, mapper)

	@Test
	fun `null push result records LOCAL instead of SUCCESS`() {
		val key = "BE-WORK:W1:EXEC"
		val local = eventRow(id = "E1", subjectKey = key, status = BedsideEventStatuses.LOCAL)
		whenever(events.findBySubjectKey(key)).thenReturn(null)
		whenever(events.insert(any(), any())).thenReturn("E1")
		whenever(events.findById("E1")).thenReturn(local)

		val row = service().recordAndPush(
			work(),
			step(hisWriteback = true),
			actor,
			push = { null },
		)

		assertEquals(BedsideEventStatuses.LOCAL, row.outboundStatus)
		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(events).insert(cap.capture(), any())
		assertEquals(BedsideWorkKinds.MED_ORAL, cap.firstValue.category)
		assertEquals("EXEC", cap.firstValue.action)
		assertEquals("执行", cap.firstValue.actionName)
		assertEquals(BedsideEventStatuses.LOCAL, cap.firstValue.outboundStatus)
		assertEquals("BE-WORK:W1:EXEC", cap.firstValue.requestId)
		assertEquals(null, cap.firstValue.hisAck)
	}

	@Test
	fun `SUCCESS ACK records actual request id before local completion`() {
		val requestId = "BE-WORK:W1:EXEC"
		val success = eventRow(id = "E1", subjectKey = "BE-WORK:W1:EXEC", status = BedsideEventStatuses.SUCCESS)
		whenever(events.findBySubjectKey(any())).thenReturn(null)
		whenever(events.insert(any(), any())).thenReturn("E1")
		whenever(events.findById("E1")).thenReturn(success)

		service().recordAndPush(work(), step(), actor) {
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = requestId)
		}

		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(events).insert(cap.capture(), any())
		assertEquals(BedsideEventStatuses.SUCCESS, cap.firstValue.outboundStatus)
		assertEquals(requestId, cap.firstValue.requestId)
		assertEquals(HisOutboundStatus.SUCCESS, cap.firstValue.hisAck)
	}

	@Test
	fun `DUPLICATE ACK and carrier result are accepted with actual request id`() {
		val requestId = "BE-WORK:W1:RESULT:EP1"
		val result = HisOutboundPushResult(status = HisOutboundStatus.DUPLICATE, requestId = requestId)
		val carrier = object : HisOutboundResultCarrier {
			override val outboundResult = result
		}
		val success = eventRow(id = "E1", subjectKey = "BE-WORK:W1:EXEC", status = BedsideEventStatuses.SUCCESS)
		whenever(events.findBySubjectKey(any())).thenReturn(null)
		whenever(events.insert(any(), any())).thenReturn("E1")
		whenever(events.findById("E1")).thenReturn(success)

		service().recordAndPush(work(), step(), actor) { carrier }

		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(events).insert(cap.capture(), any())
		assertEquals(BedsideEventStatuses.SUCCESS, cap.firstValue.outboundStatus)
		assertEquals(requestId, cap.firstValue.requestId)
		assertEquals(HisOutboundStatus.DUPLICATE, cap.firstValue.hisAck)
	}

	@Test
	fun `non-ACK result throws BizException without inserting event`() {
		whenever(events.findBySubjectKey(any())).thenReturn(null)
		for (status in listOf(HisOutboundStatus.PENDING, HisOutboundStatus.FAILED, HisOutboundStatus.UNSUPPORTED)) {
			val ex = assertThrows(BizException::class.java) {
				service().recordAndPush(work(), step(), actor) {
					HisOutboundPushResult(status = status, requestId = "BE-WORK:W1:EXEC", errorMsg = "HIS 超时")
				}
			}
			assertTrue(ex.message!!.contains("HIS 超时"))
		}
		verify(events, never()).insert(any(), any())
	}

	@Test
	fun `concurrent insert duplicate key reuses existing event`() {
		val key = "BE-WORK:W1:EXEC"
		val existing = eventRow(id = "E1", subjectKey = key, status = BedsideEventStatuses.SUCCESS)
		whenever(events.findBySubjectKey(key)).thenReturn(null, existing)
		whenever(events.insert(any(), any())).thenThrow(DuplicateKeyException("uk_bedside_event_subject"))
		whenever(events.findById("E1")).thenReturn(existing)

		val row = service().recordAndPush(work(), step(), actor)

		assertEquals("E1", row.id)
		assertEquals(BedsideEventStatuses.SUCCESS, row.outboundStatus)
	}

	private fun work() = BedsideWorkRow(
		id = "W1",
		category = BedsideWorkKinds.MED_ORAL,
		flowVersion = 1,
		status = BedsideWorkStatuses.PENDING,
		currentAction = "EXEC",
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "给药",
		barcode = null,
		sourceType = "HIS_EXEC",
		sourceRefId = "EP1",
		payload = null,
		planTime = null,
		dueTime = null,
		startedAt = null,
		endedAt = null,
		createTime = null,
		createBy = null,
		createName = null,
		updateTime = null,
		updateBy = null,
		updateName = null,
	)

	private fun step(hisWriteback: Boolean = true) = BedsideFlowStepRow(
		id = "S1",
		category = BedsideWorkKinds.MED_ORAL,
		flowVersion = 1,
		action = "EXEC",
		actionName = "执行",
		stepType = "EXEC",
		isEntry = false,
		sortNo = 10,
		required = true,
		enabled = true,
		scanJson = null,
		uiOptions = null,
		hisWriteback = hisWriteback,
		name = null,
		remark = null,
		createTime = null,
		updateTime = null,
	)

	private fun eventRow(
		id: String,
		subjectKey: String,
		status: String,
	) = BedsideEventJdbcRepository.EventRow(
		id = id,
		workId = "W1",
		category = BedsideWorkKinds.MED_ORAL,
		action = "EXEC",
		actionName = "执行",
		subjectKey = subjectKey,
		eventAt = Instant.parse("2026-01-01T00:00:00Z"),
		operEmpNo = "N1",
		operName = "护士",
		otherEmpNo = null,
		otherName = null,
		payloadJson = null,
		outboundStatus = status,
		requestId = subjectKey,
		hisAck = if (status == BedsideEventStatuses.LOCAL) null else HisOutboundStatus.SUCCESS,
	)
}