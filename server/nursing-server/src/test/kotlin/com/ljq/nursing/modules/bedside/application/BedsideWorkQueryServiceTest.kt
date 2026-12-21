package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideEventVo
import com.ljq.nursing.modules.bedside.api.dto.BedsideFlowStepVo
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

/**
 * 床旁详情读路径：flowSteps=建单版本线性主链全量步骤（对齐输血详情），
 * 供 PDA 流程时间轴渲染；独立入口不进 flowSteps（走 entries）。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedsideWorkQueryServiceTest {
	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var events: BedsideEventService

	private val mapper = jacksonObjectMapper()

	private fun service() = BedsideWorkQueryService(works, scope, BedsideStepUi(flow), flow, events, mapper)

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

	@BeforeEach
	fun setUp() {
		whenever(works.findById("W1")).thenReturn(work())
		whenever(flow.resolveCurrent(any())).thenReturn(step("START", 10))
		whenever(flow.allSteps(any(), any())).thenReturn(emptyList())
		whenever(flow.toVo(any())).thenAnswer { inv ->
			val row = inv.getArgument<BedsideFlowStepRow>(0)
			BedsideFlowStepVo(
				id = row.id,
				category = row.category,
				flowVersion = row.flowVersion,
				action = row.action,
				actionName = row.actionName,
				stepType = row.stepType,
				isEntry = row.isEntry,
				sortNo = row.sortNo,
				required = row.required,
				enabled = row.enabled,
				hisWriteback = row.hisWriteback,
			)
		}
		whenever(flow.scanSteps(any())).thenReturn(emptyList())
		whenever(flow.secondCheck(any(), any())).thenReturn(false)
		whenever(events.listByWork("W1")).thenReturn(emptyList())
	}

	@Test
	fun `detail carries frozen-version linear flowSteps for timeline`() {
		whenever(flow.allSteps(BedsideWorkKinds.INFUSION, 1)).thenReturn(
			listOf(step("START", 10), step("TOUR", 20, type = BedsideStepTypes.TOUR), step("END", 30)),
		)

		val vo = service().get(operator, "W1")

		assertEquals(BedsideWorkKinds.INFUSION, vo.category)
		assertEquals("START", vo.currentAction)
		assertEquals("START", vo.nextAction)
		assertEquals("START", vo.nextActionName)
		assertEquals(listOf("START", "TOUR", "END"), vo.flowSteps.map { it.action })
		assertEquals(listOf("START", "TOUR", "END"), vo.flowSteps.map { it.actionName })
		assertEquals(listOf(10, 20, 30), vo.flowSteps.map { it.sortNo })
		assertTrue(vo.flowSteps.all { it.flowVersion == 1 }, "须按建单冻结版本取步骤")
		assertTrue(vo.flowSteps.none { it.isEntry }, "独立入口不进线性流程")
		assertTrue(vo.flowSteps.all { it.category == BedsideWorkKinds.INFUSION })
		assertTrue(vo.flowSteps.all { it.hisWriteback }, "执行步骤保留 HIS 强确认配置")
		assertEquals("TOUR", vo.flowSteps[1].stepType)
	}

	@Test
	fun `detail keeps disabled steps and entries only when executed`() {
		whenever(flow.allSteps(BedsideWorkKinds.INFUSION, 1)).thenReturn(
			listOf(
				step("START", 10),
				step("TOUR", 20, type = BedsideStepTypes.TOUR, enabled = false),
				step("END", 30, enabled = false),
				step("ASSESS", 40, type = BedsideStepTypes.RECORD, isEntry = true, enabled = false),
				step("NOTE", 50, type = BedsideStepTypes.RECORD, isEntry = true, enabled = false),
			),
		)
		whenever(events.listByWork("W1")).thenReturn(listOf(event("TOUR"), event("ASSESS")))

		val vo = service().get(operator, "W1")

		assertEquals(listOf("START", "TOUR"), vo.flowSteps.map { it.action })
		assertFalse(vo.flowSteps.first { it.action == "TOUR" }.enabled)
		assertEquals(listOf("ASSESS"), vo.entries.map { it.action })
		assertFalse(vo.entries.single().enabled)
	}

	@Test
	fun `timeline maps rows with patient info and overdue flag`() {
		whenever(scope.wardKeys("W1")).thenReturn(listOf("W1"))
		val past = Instant.now().minusSeconds(600)
		whenever(works.listTimelineByWard(any(), any(), any(), anyOrNull(), any(), any(), any())).thenReturn(
			listOf(
				BedsideWorkJdbcRepository.TimelineRow(
					id = "W1",
					category = BedsideWorkKinds.INFUSION,
					status = BedsideWorkStatuses.PENDING,
					title = "0.9%氯化钠 100ml",
					cureNo = "C1",
					bedNo = "02",
					patientName = "李四",
					planTime = Instant.parse("2026-11-23T02:00:00Z"),
					dueTime = past,
				),
				BedsideWorkJdbcRepository.TimelineRow(
					id = "W2",
					category = BedsideWorkKinds.SPECIMEN,
					status = BedsideWorkStatuses.DONE,
					title = "血常规",
					cureNo = "C1",
					bedNo = "02",
					patientName = "李四",
					planTime = null,
					dueTime = past,
				),
			),
		)

		val vo = service().timeline(operator, "W1", listOf("C1"))

		assertEquals(0, vo.startTime.atZone(java.time.ZoneId.systemDefault()).minute)
		assertEquals(2, vo.items.size)
		assertEquals("INFUSION", vo.items[0].category)
		assertEquals("02", vo.items[0].bedNo)
		assertTrue(vo.items[0].overdue)
		assertNull(vo.items[1].planTime)
		assertFalse(vo.items[1].overdue)
	}

	@Test
	fun `timeline rejects unknown kind`() {
		whenever(scope.wardKeys("W1")).thenReturn(listOf("W1"))
		val ex = assertThrows(BizException::class.java) {
			service().timeline(operator, "W1", listOf("C1"), kinds = listOf("BAD"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun step(
		code: String,
		sortNo: Int,
		type: String = BedsideStepTypes.EXEC,
		isEntry: Boolean = false,
		enabled: Boolean = true,
	) = BedsideFlowStepRow(
		id = "S-$code",
		category = BedsideWorkKinds.INFUSION,
		flowVersion = 1,
		action = code,
		actionName = code,
		stepType = type,
		isEntry = isEntry,
		sortNo = sortNo,
		required = code == "START",
		enabled = enabled,
		scanJson = "[]",
		uiOptions = null,
		hisWriteback = !isEntry,
		name = null,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		updateTime = null,
	)

	private fun event(action: String) = BedsideEventVo(
		id = "E-$action",
		category = BedsideWorkKinds.INFUSION,
		action = action,
		actionName = action,
		eventAt = Instant.parse("2026-01-01T00:00:00Z"),
		outboundStatus = "LOCAL",
	)

	private fun work() = BedsideWorkRow(
		id = "W1",
		category = BedsideWorkKinds.INFUSION,
		flowVersion = 1,
		status = BedsideWorkStatuses.PENDING,
		currentAction = "START",
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "输液",
		barcode = "B1",
		sourceType = BedsideSourceTypes.HIS_EXEC,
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
}