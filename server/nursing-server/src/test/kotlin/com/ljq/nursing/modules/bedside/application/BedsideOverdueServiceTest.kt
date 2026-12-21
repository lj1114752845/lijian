package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class BedsideOverdueServiceTest {
	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var realtime: RealtimePublisher

	private fun service() = BedsideOverdueService(works, scope, flow, realtime)

	private val user = LoginUser(
		id = 1,
		empNo = "N001",
		name = "护士",
		reserved = false,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private val now = Instant.parse("2026-11-11T04:00:00Z")

	@Test
	fun `list counts overdue minutes by due time`() {
		val row = row("W1", dueTime = now.minusSeconds(30 * 60 + 20))
		whenever(scope.wardKeys("W1")).thenReturn(listOf("W1"))
		whenever(works.listOverdue(eq(listOf("W1")), any(), any())).thenReturn(listOf(row))
		whenever(flow.resolveCurrent(row)).thenReturn(step())
		val vo = service().list(user, "W1", now).single()
		assertEquals(31L, vo.overdueMinutes)
		assertEquals("W1", vo.id)
		assertEquals(BedsideWorkKinds.INFUSION, vo.category)
		assertEquals("START", vo.currentAction)
		assertEquals("输液开始", vo.currentActionName)
	}

	@Test
	fun `scan notifies once per work and stops after done`() {
		val row = row("W1", dueTime = now.minusSeconds(600))
		whenever(works.listOverdue(isNull(), any(), eq(500))).thenReturn(listOf(row))
		val svc = service()
		assertEquals(1, svc.scan(now))
		// 同一作业第二次扫描不再提醒
		assertEquals(0, svc.scan(now))
		verify(realtime, times(1))
			.taskChanged(eq("C1"), eq("BEDSIDE_OVERDUE"), anyOrNull(), anyOrNull(), eq("W1"), anyOrNull())
	}

	@Test
	fun `scan skips when no overdue works`() {
		whenever(works.listOverdue(anyOrNull(), any(), eq(500))).thenReturn(emptyList())
		assertEquals(0, service().scan(now))
		verify(realtime, never()).taskChanged(any(), any(), any(), any(), any(), any())
	}

	private fun step() = BedsideFlowStepRow(
		id = "S-START",
		category = BedsideWorkKinds.INFUSION,
		flowVersion = 1,
		action = "START",
		actionName = "输液开始",
		stepType = BedsideStepTypes.EXEC,
		isEntry = false,
		sortNo = 10,
		required = true,
		enabled = true,
		scanJson = "[]",
		uiOptions = null,
		hisWriteback = true,
		name = null,
		remark = null,
		createTime = null,
		updateTime = null,
	)

	private fun row(id: String, dueTime: Instant?) = BedsideWorkRow(
		id = id,
		category = BedsideWorkKinds.INFUSION,
		flowVersion = 1,
		status = BedsideWorkStatuses.PENDING,
		currentAction = "START",
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = null,
		wardCode = "W1",
		title = "输液",
		barcode = "B1",
		sourceType = BedsideSourceTypes.HIS_EXEC,
		sourceRefId = "C1:B1",
		payload = null,
		planTime = dueTime,
		dueTime = dueTime,
		startedAt = null,
		endedAt = null,
		createTime = dueTime,
		createBy = "HIS",
		createName = "HIS",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
