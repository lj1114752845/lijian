package com.ljq.nursing.modules.lab.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideStepCodes
import com.ljq.nursing.modules.bedside.application.BedsideStepTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

/**
 * 标本采集两步主链：EXEC 采集（ORDER_EXEC 回写）→ SEND 送检（本地交接，不回写 HIS）。
 * 参照 HIS 模拟器 HIRP011「013 样本采集 / 014 送检」语义，但送检在厂方为 LIS/物流读事件、无护理写 API，
 * 故 SEND 默认本地（his_writeback=false），院方如有交接写事件可经 adapter 配置出站。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LabStepHandlerTest {

	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var orderExec: OrderExecService

	private fun handler() = LabStepHandler(works, flow, orderExec)

	private val operator = LoginUser(
		id = 1, empNo = "N001", name = "护士甲", reserved = false, roles = emptyList(),
		permissions = emptyList(), dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
	private val actor = AuditActor.of(operator)

	private fun work() = BedsideWorkRow(
		id = "W1", category = BedsideWorkKinds.SPECIMEN,
		flowVersion = 1, status = BedsideWorkStatuses.PENDING, currentAction = "EXEC",
		groupId = null, cureNo = "C1", patientId = "P1", visitId = "V1",
		wardCode = "W1", title = "标本采集", barcode = "B1", sourceType = "HIS_EXEC",
		sourceRefId = "EP1", payload = null, planTime = null, dueTime = null,
		startedAt = null, endedAt = null, createTime = null, createBy = null, createName = null,
		updateTime = null, updateBy = null, updateName = null,
	)

	private fun step(code: String, hisWriteback: Boolean) = BedsideFlowStepRow(
		id = "S-$code", category = BedsideWorkKinds.SPECIMEN, flowVersion = 1,
		action = code, actionName = code, stepType = "EXEC", isEntry = false,
		sortNo = if (code == "EXEC") 10 else 20, required = code == "EXEC", enabled = true,
		scanJson = "[]", uiOptions = null, hisWriteback = hisWriteback, name = null, remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"), updateTime = null,
	)

	@Test
	fun `SEND 是标准步骤码`() {
		assertEquals("SEND", BedsideStepCodes.SEND)
	}

	@Test
	fun `采集 EXEC 有下一步 SEND 时只推进指针不 DONE`() {
		whenever(works.advanceStep(eq("W1"), eq("EXEC"), eq("SEND"), any())).thenReturn(1)
		val completed = handler().apply(work(), step("EXEC", true), operator, BedsideStepRequest(), actor, "SEND", null)
		assertFalse(completed)
		verify(works).advanceStep("W1", "EXEC", "SEND", actor)
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
	}

	@Test
	fun `采集 EXEC 按 hisWriteback 推送动态 action 并返回 ACK 结果`() {
		val work = work()
		val step = step("EXEC", true)
		val pushed = HisOutboundPushResult(
			status = HisOutboundStatus.DUPLICATE,
			category = BedsideWorkKinds.SPECIMEN,
			action = "EXEC",
			requestId = "BE-WORK:W1:EXEC",
		)
		whenever(flow.outboundEnabled(step)).thenReturn(true)
		whenever(orderExec.pushBedsideStep(work, "EXEC", "EXEC", 1, actor, emptyMap())).thenReturn(pushed)

		val outbound = handler().outbound(work, step, actor, BedsideStepRequest(), "SEND")

		assertEquals(pushed, outbound!!.push())
		verify(orderExec).pushBedsideStep(work, "EXEC", "EXEC", 1, actor, emptyMap())
	}

	@Test
	fun `送检 SEND 为末步时不出站且由执行器收尾`() {
		whenever(flow.outboundEnabled(any())).thenReturn(false)
		val h = handler()
		val outbound = h.outbound(work(), step("SEND", false), actor, BedsideStepRequest(), null)
		assertEquals(null, outbound)
		val completed = h.apply(work(), step("SEND", false), operator, BedsideStepRequest(), actor, null, null)
		assertTrue(completed)
		// 终态由 BedsideStepService 统一附加，handler 不再自己写
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
		verify(orderExec, never()).pushBedsideStep(any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `采集 EXEC 无送检步时标记完成（单步配置）`() {
		val completed = handler().apply(work(), step("EXEC", true), operator, BedsideStepRequest(), actor, null, null)
		assertTrue(completed)
		verify(works, never()).advanceStep(any(), anyOrNull(), anyOrNull(), any())
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
	}

	@Test
	fun `标本文书步骤转发抽数 details`() {
		val work = work()
		val step = step("EXEC", true).copy(stepType = BedsideStepTypes.RECORD)
		val extracted = mapOf("specimenNo" to "SP1")
		whenever(flow.outboundEnabled(step)).thenReturn(true)

		handler().outbound(
			work,
			step,
			actor,
			BedsideStepRequest(payload = mapOf("extract" to extracted)),
			null,
		)!!.push()

		verify(orderExec).pushBedsideStep(work, "EXEC", "EXEC", 1, actor, extracted)
	}
}
