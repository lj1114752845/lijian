package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class BedsideMatchServiceTest {
	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var flow: BedsideFlowConfigService

	private fun service() = BedsideMatchService(works, scope, flow)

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

	@Test
	fun `unique match returns work`() {
		val w1 = row("W1")
		whenever(works.listOpenByCureNoAndBarcode(eq("C1"), eq("B1"))).thenReturn(listOf(w1))
		whenever(flow.resolveCurrent(w1)).thenReturn(step())
		val vo = service().matchByBarcode(user, "C1", "B1")
		assertEquals("W1", vo.id)
		assertEquals(BedsideWorkKinds.INFUSION, vo.category)
		assertEquals("START", vo.currentAction)
		assertEquals("输液开始", vo.currentActionName)
	}

	@Test
	fun `no match fails`() {
		whenever(works.listOpenByCureNoAndBarcode(any(), any())).thenReturn(emptyList())
		val ex = assertThrows(BizException::class.java) {
			service().matchByBarcode(user, "C1", "X")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `multi match returns candidates when no rule converges`() {
		whenever(works.listOpenByCureNoAndBarcode(eq("C1"), eq("B1")))
			.thenReturn(listOf(row("W1"), row("W2")))
		val vo = service().matchByBarcode(user, "C1", "B1")
		assertEquals("", vo.id)
		assertEquals(2, vo.candidates.size)
		assertTrue(vo.ambiguous)
		assertEquals(listOf("W1", "W2"), vo.candidates.map { it.id })
		assertTrue(vo.candidates.all { it.category == BedsideWorkKinds.INFUSION })
		assertTrue(vo.candidates.all { it.currentAction == "START" })
	}

	@Test
	fun `multi match converges to the only executable`() {
		val w1 = row("W1")
		val w2 = row("W2")
		whenever(works.listOpenByCureNoAndBarcode(eq("C1"), eq("B1"))).thenReturn(listOf(w1, w2))
		whenever(flow.resolveCurrent(w1)).thenReturn(null)
		whenever(flow.resolveCurrent(w2)).thenReturn(step())
		val vo = service().matchByBarcode(user, "C1", "B1")
		assertEquals("W2", vo.id)
		assertTrue(vo.candidates.isEmpty())
	}

	@Test
	fun `multi match converges to the only started`() {
		// 两条都还能执行，只有一条已开工（startedAt 有值，如输注中）→ 取已开工的那条
		val open = row("W1")
		val infusing = row("W2").copy(startedAt = java.time.Instant.parse("2026-01-01T00:00:00Z"))
		whenever(works.listOpenByCureNoAndBarcode(eq("C1"), eq("B1"))).thenReturn(listOf(open, infusing))
		whenever(flow.resolveCurrent(any<BedsideWorkRow>())).thenReturn(step())
		val vo = service().matchByBarcode(user, "C1", "B1")
		assertEquals("W2", vo.id)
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
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		updateTime = null,
	)

	private fun row(id: String) = BedsideWorkRow(
		id = id,
		category = BedsideWorkKinds.INFUSION,
		status = BedsideWorkStatuses.PENDING,
		flowVersion = 1,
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
		planTime = Instant.parse("2026-01-01T00:00:00Z"),
		dueTime = null,
		startedAt = null,
		endedAt = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "HIS",
		createName = "HIS",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
