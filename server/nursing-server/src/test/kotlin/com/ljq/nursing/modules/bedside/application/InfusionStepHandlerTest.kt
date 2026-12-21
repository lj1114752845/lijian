package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.infusion.application.InfusionStepHandler
import com.ljq.nursing.modules.orderexec.application.OrderExecService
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
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InfusionStepHandlerTest {

	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var scans: BedsideScanSupport
	@Mock lateinit var orderExec: OrderExecService

	private val operator = LoginUser(
		id = 1, empNo = "N001", name = "护士", reserved = false, roles = emptyList(),
		permissions = emptyList(), dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
	private val actor = AuditActor.of(operator)

	private fun handler() = InfusionStepHandler(works, flow, scans, orderExec, ObjectMapper())

	private fun work() = BedsideWorkRow(
		id = "W1", category = BedsideWorkKinds.INFUSION, flowVersion = 1,
		status = BedsideWorkStatuses.PENDING, currentAction = "CUSTOM", groupId = null,
		cureNo = "C1", patientId = "P1", visitId = "V1", wardCode = "W1", title = "输液",
		barcode = null, sourceType = "HIS_EXEC", sourceRefId = "EP1", payload = null,
		planTime = null, dueTime = null, startedAt = null, endedAt = null,
		createTime = null, createBy = null, createName = null, updateTime = null, updateBy = null, updateName = null,
	)

	private fun step() = BedsideFlowStepRow(
		id = "S1", category = BedsideWorkKinds.INFUSION, flowVersion = 1,
		action = "CUSTOM", actionName = "自定义末步", stepType = "TOUR", isEntry = false,
		sortNo = 30, required = true, enabled = true, scanJson = "[]", uiOptions = null,
		hisWriteback = false, name = null, remark = null, createTime = null, updateTime = null,
	)

	@Test
	fun `custom final step keeps pointer for unified completion CAS`() {
		whenever(works.advanceStep(any(), any(), any(), any())).thenReturn(1)

		val completed = handler().apply(work(), step(), operator, BedsideStepRequest(), actor, null, null)

		assertTrue(completed)
		verify(works).advanceStep("W1", "CUSTOM", "CUSTOM", actor)
		verify(works, never()).markDone(any(), any(), any(), any())
	}

	@Test
	fun `custom final step conflicts when pointer CAS misses`() {
		whenever(works.advanceStep(any(), any(), any(), any())).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			handler().apply(work(), step(), operator, BedsideStepRequest(), actor, null, null)
		}

		assertEquals("作业状态已变化", ex.message)
		verify(works, never()).markDone(any(), any(), any(), any())
	}

	@Test
	fun `输液文书步骤转发抽数 details`() {
		val step = step().copy(stepType = BedsideStepTypes.RECORD, hisWriteback = true)
		val extracted = mapOf("recordComplete" to "YES")
		whenever(flow.outboundEnabled(step)).thenReturn(true)

		handler().outbound(
			work(),
			step,
			actor,
			BedsideStepRequest(payload = mapOf("extract" to extracted)),
			null,
		)!!.push()

		verify(orderExec).pushBedsideStep(work(), "CUSTOM", "自定义末步", 2, actor, extracted)
	}
}
