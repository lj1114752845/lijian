package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.bedside.api.dto.BedsideFlowStepUpsertRequest
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

/**
 * 床旁流程配置：线性推进、ENTRY 不进主链、活配置回退、步骤可停用/删除/改码。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedsideFlowConfigServiceTest {
	@Mock lateinit var repo: BedsideFlowStepJdbcRepository
	@Mock lateinit var jsonata: JsonataEval

	private val mapper = jacksonObjectMapper()

	private fun service() = BedsideFlowConfigService(repo, mapper, jsonata)

	@Test
	fun `first step ignores entry flag and disabled`() {
		stubSteps(
			step("ENTRY", 5, isEntry = true),
			step("OFF", 8, enabled = false),
			step("START", 10),
			step("END", 20),
		)
		assertEquals("START", service().firstStep("INFUSION", 1)?.action)
	}

	@Test
	fun `nextAfter returns following linear step then null`() {
		stubSteps(step("START", 10), step("TOUR", 15, type = BedsideStepTypes.TOUR), step("END", 20))
		val svc = service()
		assertEquals("TOUR", svc.nextAfter("INFUSION", 1, "START")?.action)
		assertEquals("END", svc.nextAfter("INFUSION", 1, "TOUR")?.action)
		assertNull(svc.nextAfter("INFUSION", 1, "END"))
	}

	@Test
	fun `resolveCurrent skips disabled pointer to next enabled step`() {
		stubSteps(step("START", 10), step("MID", 15, enabled = false), step("END", 20))
		val work = work(status = BedsideWorkStatuses.PENDING, currentAction = "MID")
		assertEquals("END", service().resolveCurrent(work)?.action)
	}

	@Test
	fun `resolveCurrent falls back to first step when pointer empty`() {
		stubSteps(step("START", 10), step("END", 20))
		val work = work(status = BedsideWorkStatuses.PENDING, currentAction = null)
		assertEquals("START", service().resolveCurrent(work)?.action)
	}

	@Test
	fun `resolveCurrent empty when work already done`() {
		stubSteps(step("START", 10))
		assertNull(service().resolveCurrent(work(status = BedsideWorkStatuses.DONE, currentAction = "START")))
	}

	@Test
	fun `scanSteps drops staff proofs`() {
		val row = step("START", 10).copy(
			scanJson = """[{"op":"scan","label":"床号","expect":"pat.bedNo"},{"op":"scan","label":"复核人","expect":"staff.empNo"}]""",
		)
		val list = service().scanSteps(row)
		assertEquals(1, list.size)
		assertEquals("pat.bedNo", list[0]["expect"])
	}

	@Test
	fun `any step can be disabled`() {
		whenever(repo.upsert(any(), any())).thenReturn("S1")
		whenever(repo.findById("S1")).thenReturn(
			step("START", 10).copy(id = "S1", category = "INFUSION", enabled = false),
		)
		val vo = service().upsert(
			BedsideFlowStepUpsertRequest(
				category = "INFUSION",
				action = "START",
				actionName = "输液开始",
				stepType = BedsideStepTypes.EXEC,
				sortNo = 10,
				enabled = false,
			),
			com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
		)
		assertFalse(vo.enabled)
	}

	@Test
	fun `delete removes any step`() {
		whenever(repo.findById("S1")).thenReturn(step("EXEC", 10).copy(id = "S1", category = "MED_ORAL"))
		service().delete("S1")
		verify(repo).delete("S1")
	}

	@Test
	fun `rename action updates row by id`() {
		val current = step("EXEC", 10).copy(id = "S1", category = "MED_ORAL")
		whenever(repo.findById("S1")).thenReturn(current)
		whenever(repo.findByAction("MED_ORAL", 1, "EXEC_DONE")).thenReturn(null)
		whenever(repo.upsert(any(), any())).thenReturn("S1")
		service().upsert(
			BedsideFlowStepUpsertRequest(
				id = "S1",
				category = "MED_ORAL",
				action = "exec_done",
				actionName = "完成",
				stepType = BedsideStepTypes.EXEC,
				sortNo = 10,
			),
			com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
		)
		val cap = argumentCaptor<BedsideFlowStepJdbcRepository.Upsert>()
		verify(repo).upsert(cap.capture(), any())
		assertEquals("S1", cap.firstValue.id)
		assertEquals("EXEC_DONE", cap.firstValue.action)
	}

	@Test
	fun `rename rejects action already used by another row`() {
		whenever(repo.findById("S1")).thenReturn(step("EXEC", 10).copy(id = "S1", category = "MED_ORAL"))
		whenever(repo.findByAction("MED_ORAL", 1, "TOUR")).thenReturn(
			step("TOUR", 20).copy(id = "S2", category = "MED_ORAL"),
		)
		val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service().upsert(
				BedsideFlowStepUpsertRequest(
					id = "S1",
					category = "MED_ORAL",
					action = "TOUR",
					actionName = "巡视",
					stepType = BedsideStepTypes.TOUR,
					sortNo = 20,
				),
				com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
			)
		}
		assertTrue(ex.message!!.contains("动作编码已存在"))
	}

	@Test
	fun `edit rejects changing flow category`() {
		whenever(repo.findById("S1")).thenReturn(step("EXEC", 10).copy(id = "S1", category = "INFUSION"))
		val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service().upsert(
				BedsideFlowStepUpsertRequest(
					id = "S1",
					category = "MED_ORAL",
					action = "EXEC",
					actionName = "执行",
					stepType = BedsideStepTypes.EXEC,
					sortNo = 10,
				),
				com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
			)
		}
		assertTrue(ex.message!!.contains("流程不可修改"))
	}

	@Test
	fun `upsert normalizes unknown ui keys away`() {
		whenever(repo.upsert(any(), any())).thenReturn("S9")
		whenever(repo.findById("S9")).thenReturn(
			step("TOUR", 30).copy(id = "S9", category = "SKIN", stepType = BedsideStepTypes.TOUR, hisWriteback = true),
		)
		val vo = service().upsert(
			BedsideFlowStepUpsertRequest(
				category = "SKIN",
				action = "TOUR",
				actionName = "皮试巡视",
				stepType = BedsideStepTypes.TOUR,
				sortNo = 30,
				hisWriteback = true,
				uiOptions = mapOf("intervalMinutes" to 30, "requireSecondCheck" to true, "junk" to "x"),
			),
			com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
		)
		val cap = org.mockito.kotlin.argumentCaptor<BedsideFlowStepJdbcRepository.Upsert>()
		org.mockito.kotlin.verify(repo).upsert(cap.capture(), any())
		val ui = cap.firstValue.uiOptions.orEmpty()
		assertTrue(ui.contains("intervalMinutes"))
		assertTrue(ui.contains("requireSecondCheck"))
		assertFalse(ui.contains("junk"))
		assertEquals("SKIN", cap.firstValue.category)
		assertEquals("TOUR", cap.firstValue.action)
		assertEquals("皮试巡视", cap.firstValue.actionName)
		assertTrue(cap.firstValue.hisWriteback)
		assertTrue(vo.hisWriteback)
	}

	@Test
	fun `upsert keeps result step flag`() {
		whenever(repo.upsert(any(), any())).thenReturn("S11")
		whenever(repo.findById("S11")).thenReturn(
			step("RESULT", 20, type = BedsideStepTypes.RECORD).copy(
				id = "S11",
				category = "SKIN",
				uiOptions = """{"sheetCode":"SKIN_TEST","resultStep":true}""",
			),
		)

		service().upsert(
			BedsideFlowStepUpsertRequest(
				category = "SKIN",
				action = "RESULT",
				actionName = "皮试结果",
				stepType = BedsideStepTypes.RECORD,
				sortNo = 20,
				uiOptions = mapOf("sheetCode" to "SKIN_TEST", "resultStep" to true),
			),
			com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
		)

		val cap = argumentCaptor<BedsideFlowStepJdbcRepository.Upsert>()
		verify(repo).upsert(cap.capture(), any())
		assertTrue(cap.firstValue.uiOptions.orEmpty().contains("resultStep"))
	}

	@Test
	fun `upsert maps hisWriteback without legacy outbound intent`() {
		whenever(repo.upsert(any(), any())).thenReturn("S10")
		whenever(repo.findById("S10")).thenReturn(
			step("EXTRA", 40).copy(
				id = "S10",
				category = "MED_ORAL",
				actionName = "额外步骤",
				hisWriteback = true,
			),
		)

		val vo = service().upsert(
			BedsideFlowStepUpsertRequest(
				category = "MED_ORAL",
				action = "EXTRA",
				actionName = "额外步骤",
				stepType = BedsideStepTypes.EXEC,
				sortNo = 40,
				hisWriteback = true,
			),
			com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
		)

		val cap = argumentCaptor<BedsideFlowStepJdbcRepository.Upsert>()
		verify(repo).upsert(cap.capture(), any())
		assertEquals("MED_ORAL", cap.firstValue.category)
		assertEquals("EXTRA", cap.firstValue.action)
		assertTrue(cap.firstValue.hisWriteback)
		assertEquals("MED_ORAL", vo.category)
		assertEquals("EXTRA", vo.action)
		assertEquals("额外步骤", vo.actionName)
		assertTrue(vo.hisWriteback)
	}

	@Test
	fun `outboundEnabled follows step writeback flag only`() {
		val step = step("START", 10)
		assertTrue(service().outboundEnabled(step))
		assertFalse(service().outboundEnabled(step.copy(hisWriteback = false)))
		assertFalse(service().outboundEnabled(null))
	}

	@Test
	fun `record step without sheetCode is rejected`() {
		val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service().upsert(
				BedsideFlowStepUpsertRequest(
					category = "SKIN",
					action = "RESULT",
					actionName = "皮试结果",
					stepType = BedsideStepTypes.RECORD,
					sortNo = 20,
				),
				com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
			)
		}
		assertTrue(ex.message!!.contains("sheetCode"))
	}

	@Test
	fun `non record step with sheetCode is rejected`() {
		listOf(BedsideStepTypes.EXEC, BedsideStepTypes.TOUR).forEach { stepType ->
			val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
				service().upsert(
					BedsideFlowStepUpsertRequest(
						category = "SKIN",
						action = "RESULT",
						actionName = "皮试结果",
						stepType = stepType,
						sortNo = 20,
						uiOptions = mapOf("sheetCode" to "SKIN_TEST"),
					),
					com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
				)
			}
			assertTrue(ex.message!!.contains("仅文书步骤"))
		}
	}

	@Test
	fun `non record step with extraction expression is rejected`() {
		val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service().upsert(
				BedsideFlowStepUpsertRequest(
					category = "SKIN",
					action = "VERIFY",
					actionName = "皮试核对",
					stepType = BedsideStepTypes.EXEC,
					sortNo = 10,
					uiOptions = mapOf("extractJsonata" to "{result: Item.RESULT.Value}"),
				),
				com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
			)
		}
		assertTrue(ex.message!!.contains("仅文书步骤"))
	}

	@Test
	fun `result step flag only applies to skin record steps`() {
		listOf(
			BedsideFlowStepUpsertRequest(
				category = "INFUSION",
				action = "RESULT",
				actionName = "输液结果",
				stepType = BedsideStepTypes.RECORD,
				sortNo = 20,
				uiOptions = mapOf("sheetCode" to "INFUSION_NOTE", "resultStep" to true),
			),
			BedsideFlowStepUpsertRequest(
				category = "SKIN",
				action = "RESULT",
				actionName = "皮试结果",
				stepType = BedsideStepTypes.EXEC,
				sortNo = 20,
				uiOptions = mapOf("resultStep" to true),
			),
		).forEach { req ->
			val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
				service().upsert(req, com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"))
			}
			assertTrue(ex.message!!.contains("皮试结果步仅适用于"))
		}
	}

	@Test
	fun `skin result step with HIS writeback requires extraction expression`() {
		val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service().upsert(
				BedsideFlowStepUpsertRequest(
					category = "SKIN",
					action = "RESULT",
					actionName = "皮试结果",
					stepType = BedsideStepTypes.RECORD,
					sortNo = 20,
					hisWriteback = true,
					uiOptions = mapOf("sheetCode" to "SKIN_TEST", "resultStep" to true),
				),
				com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
			)
		}
		assertTrue(ex.message!!.contains("必须配置抽数 JSONata"))
	}

	@Test
	fun `action longer than 128 is rejected`() {
		val ex = assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service().upsert(
				BedsideFlowStepUpsertRequest(
					category = "INFUSION",
					action = "A".repeat(129),
					actionName = "超长动作",
					stepType = BedsideStepTypes.EXEC,
					sortNo = 10,
				),
				com.ljq.nursing.common.audit.AuditActor(empNo = "N1", name = "护士"),
			)
		}
		assertTrue(ex.message!!.contains("128"))
	}

	private fun stubSteps(vararg rows: BedsideFlowStepRow) {
		whenever(repo.list(any(), eq(1))).thenReturn(rows.toList())
	}

	private fun step(
		code: String,
		sortNo: Int,
		type: String = BedsideStepTypes.EXEC,
		enabled: Boolean = true,
		isEntry: Boolean = false,
	) = BedsideFlowStepRow(
		id = "S-$code",
		category = "INFUSION",
		flowVersion = 1,
		action = code,
		actionName = code,
		stepType = type,
		isEntry = isEntry,
		sortNo = sortNo,
		required = false,
		enabled = enabled,
		scanJson = "[]",
		uiOptions = null,
		hisWriteback = true,
		name = null,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		updateTime = null,
	)

	private fun work(status: Int, currentAction: String?) = com.ljq.nursing.modules.bedside.infra.BedsideWorkRow(
		id = "W-1",
		category = "INFUSION",
		flowVersion = 1,
		status = status,
		currentAction = currentAction,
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
