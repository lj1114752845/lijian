package com.ljq.nursing.modules.lab.application

import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideStepUi
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

/** 列表每行只解析一次当前步骤，UI 字段用共享纯解析（P2）。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LabWorkServiceTest {

	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var stepUi: BedsideStepUi

	private val mapper = ObjectMapper()
	private val flowRepo = org.mockito.kotlin.mock<com.ljq.nursing.modules.bedside.infra.BedsideFlowStepJdbcRepository>()
	private val flow = BedsideFlowConfigService(
		flowRepo,
		mapper,
		org.mockito.kotlin.mock(),
	)

	private fun row(id: String) = BedsideWorkRow(
		id = id,
		category = "SPECIMEN",
		flowVersion = 1,
		status = BedsideWorkStatuses.PENDING,
		currentAction = null,
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "抽血",
		barcode = "B1",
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

	private fun step() = BedsideFlowStepRow(
		id = "S1",
		category = "SPECIMEN",
		flowVersion = 1,
		action = "DRAW",
		actionName = "采集",
		stepType = "EXEC",
		isEntry = false,
		sortNo = 1,
		required = true,
		enabled = true,
		scanJson = null,
		uiOptions = """{"sheetCode":"LAB_SHEET","requireSecondCheck":true}""",
		hisWriteback = false,
		name = null,
		remark = null,
		createTime = null,
		updateTime = null,
	)

	@Test
	fun `listByWard resolves current step once per row`() {
		val service = LabWorkService(works, scope, com.ljq.nursing.modules.bedside.application.BedsideWorkVoMapper(stepUi, flow, mapper))
		whenever(scope.wardKeys("W1")).thenReturn(listOf("W1"))
		whenever(works.listByWard(any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any())).thenReturn(listOf(row("W1"), row("W2")))
		whenever(stepUi.currentActionRow(any())).thenReturn(step())
		whenever(flowRepo.list(any(), any())).thenReturn(emptyList())

		val vos = service.listByWard(user(), "W1", null)

		assertEquals(2, vos.size)
		assertEquals("DRAW", vos[0].currentAction)
		assertEquals("采集", vos[0].nextActionName)
		assertEquals("LAB_SHEET", vos[0].nextSheetCode)
		assertEquals(true, vos[0].requireSecondCheck)
		verify(stepUi, times(2)).currentActionRow(any())
		verify(stepUi, never()).currentAction(any())
		verify(stepUi, never()).currentActionName(any())
		verify(stepUi, never()).currentSheetCode(any())
		verify(stepUi, never()).beforeCompleteSteps(any())
		verify(stepUi, never()).requireSecondCheck(any())
	}

	private fun user() = LoginUser(
		id = 1, empNo = "Admin", name = "超管", reserved = true, roles = listOf("ADMIN"),
		permissions = emptyList(), dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
}
