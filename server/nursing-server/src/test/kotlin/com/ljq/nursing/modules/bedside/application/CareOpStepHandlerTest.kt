package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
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
 * 护理治疗两类（CARE_OP / CARE_OP_SCAN）：类别由 adapter 入站定，护理只认标准码。
 * 扫码内容完全由流程配置驱动，处理器不硬编码；单步 EXEC，ORDER_EXEC 回写 + 本地 DONE。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CareOpStepHandlerTest {

	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var orderExec: OrderExecService

	private val operator = LoginUser(
		id = 1, empNo = "N001", name = "护士甲", reserved = false, roles = emptyList(),
		permissions = emptyList(), dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
	private val actor = AuditActor.of(operator)

	private fun work(kind: String) = BedsideWorkRow(
		id = "W1", category = kind, flowVersion = 1,
		status = BedsideWorkStatuses.PENDING, currentAction = "EXEC", groupId = null,
		cureNo = "C1", patientId = "P1", visitId = "V1", wardCode = "W1", title = "翻身拍背",
		barcode = null, sourceType = "HIS_EXEC", sourceRefId = "EP1", payload = null,
		planTime = null, dueTime = null, startedAt = null, endedAt = null,
		createTime = null, createBy = null, createName = null, updateTime = null, updateBy = null, updateName = null,
	)

	private fun step(kind: String) = BedsideFlowStepRow(
		id = "S1", category = kind, flowVersion = 1, action = "EXEC", actionName = "护理治疗执行",
		stepType = "EXEC", isEntry = false, sortNo = 10, required = true, enabled = true,
		scanJson = "[]", uiOptions = null, hisWriteback = true, name = null, remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"), updateTime = null,
	)

	@Test
	fun `两类标准码进入床旁类别白名单`() {
		assertEquals("CARE_OP", BedsideWorkKinds.CARE_OP)
		assertEquals("CARE_OP_SCAN", BedsideWorkKinds.CARE_OP_SCAN)
		assertTrue(BedsideWorkKinds.CARE_OP in BedsideWorkKinds.ALL)
		assertTrue(BedsideWorkKinds.CARE_OP_SCAN in BedsideWorkKinds.ALL)
		assertEquals("CARE_OP", BedsideWorkKinds.normalize("care_op"))
	}

	@Test
	fun `入站标准码分流到两类床旁领域`() {
		assertEquals(BedsideOrderKinds.CARE_OP, BedsideOrderKinds.classify("CARE_OP", false))
		assertEquals(BedsideOrderKinds.CARE_OP_SCAN, BedsideOrderKinds.classify("CARE_OP_SCAN", false))
	}

	@Test
	fun `处理器覆盖两类且末步交由执行器收尾`() {
		val h = CareOpStepHandler(works, flow, orderExec)
		assertTrue(h.categories.containsAll(setOf(BedsideWorkKinds.CARE_OP, BedsideWorkKinds.CARE_OP_SCAN)))
		val completed = h.apply(work(BedsideWorkKinds.CARE_OP), step(BedsideWorkKinds.CARE_OP), operator, BedsideStepRequest(), actor, null, null)
		assertTrue(completed)
		// 终态由 BedsideStepService 统一附加，handler 不再自己写
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
	}

	@Test
	fun `出站按 hisWriteback 配置推送动态 action`() {
		val h = CareOpStepHandler(works, flow, orderExec)
		val work = work(BedsideWorkKinds.CARE_OP_SCAN)
		val step = step(BedsideWorkKinds.CARE_OP_SCAN)
		val pushed = HisOutboundPushResult(
			status = HisOutboundStatus.SUCCESS,
			category = work.category,
			action = step.action,
			requestId = "BE-WORK:W1:EXEC",
		)
		whenever(flow.outboundEnabled(step)).thenReturn(true)
		whenever(orderExec.pushBedsideStep(work, "EXEC", "护理治疗执行", 1, actor, emptyMap())).thenReturn(pushed)

		val ob = h.outbound(work, step, actor, BedsideStepRequest(), null)

		assertEquals(pushed, ob!!.push())
		verify(orderExec).pushBedsideStep(work, "EXEC", "护理治疗执行", 1, actor, emptyMap())
	}

	@Test
	fun `文书步骤只把抽数结果放入出站 details`() {
		val work = work(BedsideWorkKinds.CARE_OP)
		val step = step(BedsideWorkKinds.CARE_OP).copy(stepType = BedsideStepTypes.RECORD)
		val extracted = mapOf("temperature" to "36.5")
		val req = BedsideStepRequest(
			payload = mapOf("recordId" to "R1", "sheetCode" to "CARE_SHEET", "extract" to extracted),
		)
		whenever(flow.outboundEnabled(step)).thenReturn(true)

		CareOpStepHandler(works, flow, orderExec).outbound(work, step, actor, req, null)!!.push()

		verify(orderExec).pushBedsideStep(work, "EXEC", "护理治疗执行", 1, actor, extracted)
	}
}
