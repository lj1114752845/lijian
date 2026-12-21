package com.ljq.nursing.modules.skin.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.modules.orderexec.application.outbound.SkinTestPushResult
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentDetailsCodec
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.math.BigDecimal
import java.time.Instant

/**
 * 皮试 RESULT 步按 recordId 回读归档文书时，必须校验文书归属本作业就诊，
 * 且只认已归档文书；防止把他人文书数据回写 HIS（审查报告 一.25）。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SkinStepHandlerTest {
	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var orderExec: OrderExecService
	@Mock lateinit var sheetRecords: SheetAssessmentJdbcRepository

	private val mapper = jacksonObjectMapper()
	private val detailsCodec = SheetAssessmentDetailsCodec(mapper)

	private fun handler() = SkinStepHandler(works, flow, orderExec, sheetRecords, detailsCodec, mapper)

	private val operator = LoginUser(
		id = 1,
		empNo = "N001",
		name = "护士甲",
		reserved = false,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	@Test
	fun `result step rejects archived record of another visit`() {
		whenever(flow.isResultStep(any())).thenReturn(true)
		whenever(flow.outboundEnabled(any())).thenReturn(true)
		whenever(sheetRecords.findById("R-OTHER")).thenReturn(recordRow(id = "R-OTHER", cureNo = "C2", status = 2))

		val ex = assertThrows(BizException::class.java) {
			handler().eventPayload(work("C1"), resultStep(), BedsideStepRequest(sheetRecordId = "R-OTHER"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `result step rejects draft record by id`() {
		whenever(flow.isResultStep(any())).thenReturn(true)
		whenever(flow.outboundEnabled(any())).thenReturn(true)
		whenever(sheetRecords.findById("R-DRAFT")).thenReturn(recordRow(id = "R-DRAFT", cureNo = "C1", status = 1))

		val ex = assertThrows(BizException::class.java) {
			handler().eventPayload(work("C1"), resultStep(), BedsideStepRequest(sheetRecordId = "R-DRAFT"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `result outbound forwards dynamic action and ACK carrier`() {
		val work = work("C1")
		val step = resultStep().copy(action = "CUSTOM_RESULT")
		val actor = AuditActor.of(operator)
		val pushed = mock<SkinTestPushResult>()
		val ack = HisOutboundPushResult(
			status = HisOutboundStatus.DUPLICATE,
			category = BedsideWorkKinds.SKIN,
			action = "CUSTOM_RESULT",
			requestId = "BE-WORK:W1:CUSTOM_RESULT",
		)
		whenever(pushed.outboundResult).thenReturn(ack)
		whenever(flow.isResultStep(step)).thenReturn(true)
		whenever(flow.outboundEnabled(step)).thenReturn(true)
		val extracted = mapOf("result" to "NEG", "hisOrderId" to "O1")
		whenever(orderExec.pushSkinTestResultForBedside(work, actor, extracted, "R1", "CUSTOM_RESULT"))
			.thenReturn(pushed)

		val outbound = handler().outbound(
			work,
			step,
			actor,
			BedsideStepRequest(payload = mapOf("recordId" to "R1", "extract" to extracted)),
			null,
		)

		assertEquals(pushed, outbound!!.push())
		assertEquals(HisOutboundStatus.DUPLICATE, pushed.outboundResult.status)
		verify(orderExec).pushSkinTestResultForBedside(work, actor, extracted, "R1", "CUSTOM_RESULT")
	}

	@Test
	fun `result step without outbound completes locally`() {
		val step = resultStep()
		whenever(flow.isResultStep(step)).thenReturn(true)
		whenever(flow.outboundEnabled(step)).thenReturn(false)
		val req = BedsideStepRequest(
			details = mapOf("RESULT" to SheetFillCell(value = "NEG", text = "阴性")),
		)
		val actor = AuditActor.of(operator)

		val payload = handler().eventPayload(work("C1"), step, req)
		assertTrue(payload["result"] is Map<*, *>, "纯护理皮试也要把结果记进事件")
		assertEquals(null, handler().outbound(work("C1"), step, actor, req, null))
		assertTrue(handler().apply(work("C1"), step, operator, req, actor, null, null))
		verify(orderExec, never()).applySkinTestMirror(any(), any())
	}

	@Test
	fun `non result step never pushes even with writeback on`() {
		val step = resultStep()
		whenever(flow.isResultStep(step)).thenReturn(false)
		whenever(flow.outboundEnabled(step)).thenReturn(true)

		assertEquals(
			null,
			handler().outbound(work("C1"), step, AuditActor.of(operator), BedsideStepRequest(), null),
		)
	}

	private fun work(cureNo: String) = BedsideWorkRow(
		id = "W1",
		category = BedsideWorkKinds.SKIN,
		flowVersion = 1,
		status = BedsideWorkStatuses.PENDING,
		currentAction = "RESULT",
		groupId = null,
		cureNo = cureNo,
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "皮试",
		barcode = null,
		sourceType = "ORDER",
		sourceRefId = "O1",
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

	private fun resultStep() = BedsideFlowStepRow(
		id = "S-RESULT",
		category = "SKIN",
		flowVersion = 1,
		action = "RESULT",
		actionName = "皮试结果",
		stepType = "RECORD",
		isEntry = false,
		sortNo = 20,
		required = true,
		enabled = true,
		scanJson = null,
		uiOptions = null,
		hisWriteback = true,
		name = null,
		remark = null,
		createTime = null,
		updateTime = null,
	)

	private fun recordRow(id: String, cureNo: String, status: Int) = SheetAssessmentJdbcRepository.RecordRow(
		id = id,
		sheetCode = "SKIN_TEST",
		patientId = "P1",
		visitId = "V1",
		cureNo = cureNo,
		recordTime = null,
		submitTime = null,
		score = BigDecimal.ZERO,
		status = status,
		signerId = null,
		signerName = null,
		signTime = null,
		detailsJson = """{"RESULT":{"value":"NEG","text":"阴性"}}""",
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "N001",
		createName = "护士甲",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}