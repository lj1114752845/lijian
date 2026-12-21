package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.care.application.CareEvidenceReqs
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.nursetask.api.dto.CompleteProofDto
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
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
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Instant
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NurseTaskServiceTest {

	@Mock
	lateinit var tasks: NurseTaskJdbcRepository

	@Mock
	lateinit var beds: BedJdbcRepository

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var careRules: CareRuleEngine

	@Mock
	lateinit var sysConfig: SysConfigService

	@Mock
	lateinit var sheets: SheetJdbcRepository

	@Mock
	lateinit var uploads: UploadResourceJdbcRepository

	@Mock
	lateinit var transactionManager: PlatformTransactionManager

	@Mock
	lateinit var qcRiskTaskSync: com.ljq.nursing.modules.qc.application.QcRiskTaskSync

	@Mock
	lateinit var qcRiskMeasures: com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository

	@Mock
	lateinit var qcRiskCases: com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository

	lateinit var service: NurseTaskService

	private val mapper = jacksonObjectMapper()

	@BeforeEach
	fun setUp() {
		whenever(transactionManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		whenever(sysConfig.getBool(any(), any(), any())).thenReturn(false)
		service = NurseTaskService(
			tasks, WardScope(beds), realtime, careRules, sysConfig, sheets, mapper, uploads,
			PcTaskCompleteGuard(),
			qcRiskTaskSync,
			qcRiskMeasures,
			qcRiskCases,
			transactionManager,
		)
		whenever(sysConfig.getString(any(), any(), any())).thenReturn("")
		whenever(sysConfig.getInt(any(), any(), any())).thenReturn(60)
	}

	@Test
	fun `list rejects blank cureNo and wardCode`() {
		val ex = assertThrows(BizException::class.java) { service.list(admin(), " ", null) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `list by cureNo`() {
		whenever(tasks.findByCureNo("C1", null, null, null, "Admin", 100)).thenReturn(listOf(taskRow(status = NurseTaskStatus.PENDING)))
		val list = service.list(admin(), cureNo = "C1")
		assertEquals(1, list.size)
		assertEquals("T1", list[0].id)
		assertEquals("CARE_RULE", list[0].sourceType)
		verify(tasks).findByCureNo("C1", null, null, null, "Admin", 100)
		verify(tasks, never()).findByWardKeys(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `list batches patient values for scan steps instead of N+1`() {
		val scanPayload =
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"}]}"""
		val a = taskRow(status = NurseTaskStatus.PENDING).copy(id = "T1", cureNo = "C1", payload = scanPayload)
		val b = taskRow(status = NurseTaskStatus.PENDING).copy(id = "T2", cureNo = "C2", patientId = "P2", payload = scanPayload)
		whenever(tasks.findByCureNo("C1", null, null, null, "Admin", 100)).thenReturn(listOf(a, b))
		whenever(tasks.findPatientValuesByCureNos(any())).thenReturn(
			mapOf(
				"C1" to mapOf("bedNo" to "01", "cureNo" to "C1"),
				"C2" to mapOf("bedNo" to "02", "cureNo" to "C2"),
			),
		)

		val list = service.list(admin(), cureNo = "C1")
		assertEquals(2, list.size)
		assertEquals("01", list[0].beforeComplete.firstOrNull()?.expectedValue)
		assertEquals("02", list[1].beforeComplete.firstOrNull()?.expectedValue)
		verify(tasks).findPatientValuesByCureNos(org.mockito.kotlin.argThat { cureNos ->
			cureNos.toSet() == setOf("C1", "C2")
		})
		verify(tasks, never()).findPatientValues(any())
	}

	@Test
	fun `list keeps pending status for past-due tasks and lets client derive overdue`() {
		val due = Instant.parse("2020-01-01T00:00:00Z")
		whenever(tasks.findByCureNo("C1", null, null, null, "Admin", 100)).thenReturn(
			listOf(taskRow(status = NurseTaskStatus.PENDING).copy(dueTime = due)),
		)
		val list = service.list(admin(), cureNo = "C1")
		assertEquals(1, list.size)
		// 逾期不是状态码：列表原样返回 -1，客户端按 dueTime 判「已超时」
		assertEquals(NurseTaskStatus.PENDING, list[0].status)
		assertEquals(due, list[0].dueTime)
	}

	@Test
	fun `list sheet task content uses sheet name not code`() {
		whenever(tasks.findByCureNo("C1", null, null, null, "Admin", 100)).thenReturn(
			listOf(
				taskRow(status = NurseTaskStatus.PENDING).copy(
					taskType = NurseTaskTypes.SHEET,
					sourceType = NurseTaskSourceTypes.SHEET,
					title = "文书填写",
					content = "请填写文书 RISK_FALL",
					sheetCode = "RISK_FALL",
				),
			),
		)
		whenever(sheets.findSheet("RISK_FALL")).thenReturn(
			SheetJdbcRepository.SheetRow(
				code = "RISK_FALL",
				name = "跌倒风险评估",
				category = null,
				enabled = 1,
				sortOrder = 0,
				tags = null,
				extProperties = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
		val list = service.list(admin(), cureNo = "C1")
		assertEquals("请填写文书《跌倒风险评估》", list[0].content)
	}

	@Test
	fun `list filters by sourceType`() {
		whenever(tasks.findByCureNo("C1", null, "HIS_EXEC", null, "Admin", 100)).thenReturn(
			listOf(taskRow(status = NurseTaskStatus.PENDING).copy(sourceType = "HIS_EXEC", sourceRefId = "EP1")),
		)
		val list = service.list(admin(), cureNo = "C1", sourceType = "HIS_EXEC")
		assertEquals(1, list.size)
		assertEquals("HIS_EXEC", list[0].sourceType)
	}

	@Test
	fun `list by wardCode in scope`() {
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(
					id = 1,
					code = "NK1W",
					hisCode = "NK1W",
					name = "内科一病区",
					parentId = null,
					parentCode = null,
					parentName = null,
				),
			),
		)
		whenever(tasks.findByWardKeys(listOf("NK1W"), null, null, null, null, "Admin", false, 100)).thenReturn(
			listOf(taskRow(status = NurseTaskStatus.PENDING).copy(bedNo = "01", patientName = "张三")),
		)
		val list = service.list(admin(), wardCode = "NK1W")
		assertEquals(1, list.size)
		assertEquals("01", list[0].bedNo)
		assertEquals("张三", list[0].patientName)
		verify(tasks).findByWardKeys(listOf("NK1W"), null, null, null, null, "Admin", false, 100)
	}

	@Test
	fun `list by wardCode passes viewer empNo for duty-nurse filter`() {
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(
					id = 1,
					code = "NK1W",
					hisCode = "NK1W",
					name = "内科一病区",
					parentId = null,
					parentCode = null,
					parentName = null,
				),
			),
		)
		whenever(tasks.findByWardKeys(listOf("NK1W"), null, null, null, null, "NNK1W1", false, 100)).thenReturn(emptyList())
		val nurse = LoginUser(
			id = 2,
			empNo = "NNK1W1",
			name = "护士",
			reserved = false,
			roles = listOf("NURSE"),
			permissions = listOf("clinical:tasks"),
			dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
			defaultDeptId = null,
			defaultDeptName = null,
		)
		service.list(nurse, wardCode = "NK1W")
		verify(tasks).findByWardKeys(listOf("NK1W"), null, null, null, null, "NNK1W1", false, 100)
	}

	@Test
	fun `list by wardCode out of scope returns empty`() {
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(
					id = 1,
					code = "NK1W",
					hisCode = "NK1W",
					name = "内科一病区",
					parentId = null,
					parentCode = null,
					parentName = null,
				),
			),
		)
		val nurse = LoginUser(
			id = 2,
			empNo = "NNK1W1",
			name = "护士",
			reserved = false,
			roles = listOf("NURSE"),
			permissions = listOf("clinical:tasks"),
			dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
			defaultDeptId = null,
			defaultDeptName = null,
		)
		val list = service.list(nurse, wardCode = "WK1W")
		assertTrue(list.isEmpty())
		verify(tasks, never()).findByWardKeys(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `complete pending succeeds and publishes rule event`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val id = service.complete("T1", admin())
		assertEquals("T1", id.id)
		verify(tasks).complete(eq("T1"), any(), anyOrNull())
		verify(careRules).publishTaskCompleted(any(), any(), any())
		verify(transactionManager, times(2)).getTransaction(
			org.mockito.kotlin.argThat<org.springframework.transaction.TransactionDefinition> {
				isolationLevel == TransactionDefinition.ISOLATION_READ_COMMITTED
			},
		)
	}

	@Test
	fun `complete rejects discharged visit before writing evidence or task`() {
		val row = taskRow(status = NurseTaskStatus.PENDING).copy(payload = careEvidencePayload())
		whenever(tasks.findById("T1")).thenReturn(row)
		whenever(qcRiskCases.lockVisitStatus("C1")).thenReturn(VisitStatuses.OUT)

		val ex = assertThrows(BizException::class.java) {
			service.complete(
				"T1",
				admin(),
				evidenceKey = "1",
				evidenceData = mapOf("details" to mapOf("NOTE" to mapOf("value" to "已宣教", "text" to "已宣教"))),
			)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("就诊已出院，不能完成任务", ex.message)
		verify(qcRiskCases).lockVisitStatus("C1")
		verify(tasks, never()).updatePayloadIfUnchanged(any(), any(), any(), any())
		verify(tasks, never()).complete(any(), any(), anyOrNull())
		verify(careRules, never()).publishTaskCompleted(any(), any(), any())
	}

	@Test
	fun `complete rechecks assignee after visit lock rejects reassigned task`() {
		val nurse = admin().copy(empNo = "N01", reserved = false)
		val assigned = taskRow(status = NurseTaskStatus.PENDING).copy(assigneeEmpNo = "N01")
		val reassigned = assigned.copy(assigneeEmpNo = "N02")
		whenever(tasks.findById("T1")).thenReturn(assigned, reassigned)

		val ex = assertThrows(BizException::class.java) { service.complete("T1", nurse) }

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("该任务已指派给他人，仅责任人可完成", ex.message)
		verify(qcRiskCases).lockVisitStatus("C1")
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `complete rejects cancelled ward admission`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(qcRiskCases.lockVisitStatus("C1")).thenReturn(VisitStatuses.CANCEL_WARD_IN)

		val ex = assertThrows(BizException::class.java) { service.complete("T1", admin()) }

		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `complete high risk task locks visit case and measure before task`() {
		val row = taskRow(status = NurseTaskStatus.PENDING).copy(
			sourceType = NurseTaskSourceTypes.RISK_MEASURE,
			sourceRefId = "8",
		)
		whenever(tasks.findById("T1")).thenReturn(row)
		whenever(qcRiskMeasures.findById(8L)).thenReturn(riskMeasure(8L, 11L))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		service.complete("T1", admin())

		val order = inOrder(qcRiskCases, qcRiskMeasures, tasks)
		order.verify(qcRiskCases, times(2)).lockVisitStatus("C1")
		order.verify(qcRiskCases).lockById(11L)
		order.verify(qcRiskMeasures).findByIdForUpdate(8L)
		order.verify(tasks).complete(eq("T1"), any(), anyOrNull())
	}

	@Test
	fun `complete lost race after HIS still conflicts`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING), taskRow(status = NurseTaskStatus.DONE))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(0)
		val ex = assertThrows(BizException::class.java) { service.complete("T1", admin()) }
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("任务状态已变化，当前为：已完成", ex.message)
		verify(careRules, never()).publishTaskCompleted(any(), any(), any())
	}

	@Test
	fun `complete verifies ordered proofs then finishes`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(sysConfig.getString(eq("TASK"), eq("patrol"), any())).thenReturn(
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo"},{"op":"scan","label":"腕带号","expect":"pat.cureNo"}]}""",
		)
		whenever(tasks.findPatientValues("C1")).thenReturn(mapOf("bedNo" to "03", "cureNo" to "C1"))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val id = service.complete(
			"T1",
			admin(),
			listOf(
				CompleteProofDto(expect = "pat.bedNo", value = "03"),
				CompleteProofDto(expect = "pat.cureNo", value = "C1"),
			),
		)
		assertEquals("T1", id.id)
		verify(tasks).complete(eq("T1"), any(), anyOrNull())
	}

	@Test
	fun `complete rejects mismatched proof and does not finish`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(sysConfig.getString(eq("TASK"), eq("patrol"), any())).thenReturn(
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo"}]}""",
		)
		whenever(tasks.findPatientValues("C1")).thenReturn(mapOf("bedNo" to "03"))
		val ex = assertThrows(BizException::class.java) {
			service.complete("T1", admin(), listOf(CompleteProofDto(expect = "pat.bedNo", value = "99")))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("床号未校验无法执行", ex.message)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `complete rejects broken exec config and does not finish`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(sysConfig.getString(eq("TASK"), eq("patrol"), any())).thenReturn(
			"""{"beforeComplete":[{"op":"scan","label":"药码","expect":"task.drugCode"}]}""",
		)
		val ex = assertThrows(BizException::class.java) { service.complete("T1", admin()) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("执行校验配置无效", ex.message)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
		verify(tasks, never()).findPatientValues(any())
	}

	@Test
	fun `complete his_surgery is rejected as retired type`() {
		// his_surgery 已退役：术前动作由规则 PRE_OP_CARE 护理包派生，旧类型完成拒绝
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(
				taskType = "his_surgery",
				sourceType = "SURGERY",
			),
		)
		val ex = org.junit.jupiter.api.Assertions.assertThrows(com.ljq.nursing.common.exception.BizException::class.java) {
			service.complete("T1", admin())
		}
		assertTrue(ex.message!!.contains("迁出"), ex.message)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `complete prefers payload beforeComplete over type config`() {
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(
				payload =
					"""{"beforeComplete":[{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"}]}""",
			),
		)
		// 类型配置若被误用会要求床号；快照只有腕带
		whenever(sysConfig.getString(eq("TASK"), eq("patrol"), any())).thenReturn(
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"}]}""",
		)
		whenever(tasks.findPatientValues("C1")).thenReturn(mapOf("cureNo" to "C1", "bedNo" to "03"))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val id = service.complete(
			"T1",
			admin(),
			listOf(CompleteProofDto(expect = "pat.cureNo", value = "C1")),
		)
		assertEquals("T1", id.id)
		verify(tasks).complete(eq("T1"), any(), anyOrNull())
		verify(sysConfig, never()).getString(eq("TASK"), eq("patrol"), any())
	}

	@Test
	fun `complete with empty payload beforeComplete skips type scan`() {
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(payload = """{"beforeComplete":[]}"""),
		)
		whenever(sysConfig.getString(eq("TASK"), eq("patrol"), any())).thenReturn(
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo"}]}""",
		)
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val id = service.complete("T1", admin())
		assertEquals("T1", id.id)
		verify(tasks).complete(eq("T1"), any(), anyOrNull())
		verify(tasks, never()).findPatientValues(any())
	}

	@Test
	fun `complete past-due pending succeeds`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val id = service.complete("T1", admin())
		assertEquals("T1", id.id)
		verify(tasks).complete(eq("T1"), any(), anyOrNull())
	}

	@Test
	fun `complete rejects non-pending`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.DONE))
		val ex = assertThrows(BizException::class.java) { service.complete("T1", admin()) }
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("任务状态已变化，当前为：已完成", ex.message)
	}

	@Test
	fun `complete rejects obsolete bedside task types`() {
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(taskType = "his_med_admin", sourceType = "HIS_EXEC"),
		)
		val ex = assertThrows(BizException::class.java) { service.complete("T1", admin()) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("床旁") || ex.message!!.contains("质控"))
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `batch complete reports per-item success and failure`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		whenever(tasks.findById("T2")).thenReturn(taskRow(status = NurseTaskStatus.DONE).copy(id = "T2"))
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val result = service.batchComplete(
			admin(),
			listOf(
				com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteItemDto(id = "T1"),
				com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteItemDto(id = "T2"),
			),
		)
		assertEquals(listOf("T1"), result.ok)
		assertEquals(1, result.failed.size)
		assertEquals("T2", result.failed[0].id)
	}

	@Test
	fun `list exposes payload map`() {
		whenever(tasks.findByCureNo("C1", null, null, null, "Admin", 100)).thenReturn(
			listOf(
				taskRow(status = NurseTaskStatus.PENDING).copy(
					sourceType = "SHEET",
					sheetCode = "SKIN_TEST",
					payload = """{"hisOrderId":"O1","execPlanId":"EP1","itemName":"青霉素"}""",
				),
			),
		)
		val list = service.list(admin(), cureNo = "C1")
		assertEquals(1, list.size)
		assertEquals("O1", list[0].payload?.get("hisOrderId"))
		assertEquals("EP1", list[0].payload?.get("execPlanId"))
		assertEquals("青霉素", list[0].payload?.get("itemName"))
	}

	@Test
	fun `list payload null when blank or bad json`() {
		whenever(tasks.findByCureNo("C1", null, null, null, "Admin", 100)).thenReturn(
			listOf(
				taskRow(status = NurseTaskStatus.PENDING).copy(payload = null),
				taskRow(status = NurseTaskStatus.PENDING).copy(id = "T2", payload = "not-json"),
			),
		)
		val list = service.list(admin(), cureNo = "C1")
		assertEquals(2, list.size)
		assertEquals(null, list[0].payload)
		assertEquals(null, list[1].payload)
	}

	@Test
	fun `completeSheetFillTask rejects non SHEET`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		val ex = assertThrows(BizException::class.java) {
			service.completeSheetFillTask("T1", admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("仅文书填写任务可随归档完成", ex.message)
	}

	@Test
	fun `completeSheetFillTask completes SHEET task`() {
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(sourceType = "SHEET", sheetCode = "SKIN_TEST"),
		)
		whenever(tasks.complete(eq("T1"), any(), eq("R9"))).thenReturn(1)
		val id = service.completeSheetFillTask("T1", admin(), "R9")
		assertEquals("T1", id.id)
		verify(tasks).complete(eq("T1"), any(), eq("R9"))
		verify(transactionManager).getTransaction(
			org.mockito.kotlin.argThat<org.springframework.transaction.TransactionDefinition> {
				isolationLevel == TransactionDefinition.ISOLATION_READ_COMMITTED
			},
		)
	}

	@Test
	fun `completeSheetFillTask rechecks assignee after visit lock`() {
		val nurse = admin().copy(empNo = "N01", reserved = false)
		val assigned = taskRow(status = NurseTaskStatus.PENDING).copy(
			sourceType = "SHEET",
			sheetCode = "SKIN_TEST",
			assigneeEmpNo = "N01",
		)
		whenever(tasks.findById("T1")).thenReturn(assigned, assigned.copy(assigneeEmpNo = "N02"))

		val ex = assertThrows(BizException::class.java) {
			service.completeSheetFillTask("T1", nurse, "R9")
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `completeSheetFillTask rejects discharged visit`() {
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(sourceType = "SHEET", sheetCode = "SKIN_TEST"),
		)
		whenever(qcRiskCases.lockVisitStatus("C1")).thenReturn(VisitStatuses.OUT)

		val ex = assertThrows(BizException::class.java) {
			service.completeSheetFillTask("T1", admin(), "R9")
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("就诊已出院，不能完成任务", ex.message)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
		verify(careRules, never()).publishTaskCompleted(any(), any(), any())
	}

	@Test
	fun `completeSheetFillTask lost race after HIS still conflicts`() {
		whenever(tasks.findById("T1")).thenReturn(
			taskRow(status = NurseTaskStatus.PENDING).copy(sourceType = "SHEET", sheetCode = "SKIN_TEST"),
			taskRow(status = NurseTaskStatus.DONE).copy(sourceType = "SHEET", sheetCode = "SKIN_TEST"),
		)
		whenever(tasks.complete(eq("T1"), any(), eq("R9"))).thenReturn(0)
		val ex = assertThrows(BizException::class.java) {
			service.completeSheetFillTask("T1", admin(), "R9")
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("任务状态已变化，当前为：已完成", ex.message)

	}

	@Test
	fun `list filters by taskType`() {
		whenever(tasks.findByCureNo("C1", null, null, "his_task", "Admin", 100)).thenReturn(
			listOf(taskRow(status = NurseTaskStatus.PENDING).copy(taskType = "his_task", sourceType = "HIS_TASK")),
		)
		val list = service.list(admin(), cureNo = "C1", taskType = "his_task")
		assertEquals(1, list.size)
		assertEquals("his_task", list[0].taskType)
	}

	@Test
	fun `complete care evidence task rejects missing evidence`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING).copy(payload = careEvidencePayload()))
		val ex = assertThrows(BizException::class.java) { service.complete("T1", admin()) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("该措施须提交完成证据", ex.message)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
		verify(tasks, never()).updatePayload(any(), any(), any())
	}

	@Test
	fun `complete care evidence task with note finishes`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING).copy(payload = careEvidencePayload()))
		whenever(tasks.updatePayloadIfUnchanged(eq("T1"), any(), any(), any())).thenReturn(1)
		whenever(tasks.complete(eq("T1"), any(), anyOrNull())).thenReturn(1)

		val data = mapOf(
			"details" to mapOf("NOTE" to mapOf("value" to "已宣教", "text" to "已宣教")),
		)
		val id = service.complete("T1", admin(), evidenceKey = "1", evidenceData = data)
		assertEquals("T1", id.id)
		assertTrue(id.completed)
		verify(tasks).updatePayloadIfUnchanged(eq("T1"), any(), any(), any())
		verify(tasks).complete(eq("T1"), any(), anyOrNull())
		verify(careRules).publishTaskCompleted(any(), any(), any())
	}

	@Test
	fun `complete care evidence partial leaves task open`() {
		val formsJson = EvidenceForms.encode(
			listOf(
				EvidenceForms.Input(name = "说明", reqs = AdverseEvidenceForm.Reqs(note = true)),
				EvidenceForms.Input(name = "拍照", reqs = AdverseEvidenceForm.Reqs(photo = true)),
			),
			mapper,
		)!!
		val payload = mapper.writeValueAsString(
			mapOf(CareEvidenceReqs.PAYLOAD_FORMS_KEY to mapper.readTree(formsJson)),
		)
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING).copy(payload = payload))
		whenever(tasks.updatePayloadIfUnchanged(eq("T1"), any(), any(), any())).thenReturn(1)

		val data = mapOf(
			"details" to mapOf("NOTE" to mapOf("value" to "已说明", "text" to "已说明")),
		)
		val vo = service.complete("T1", admin(), evidenceKey = "1", evidenceData = data)
		assertEquals("T1", vo.id)
		assertFalse(vo.completed)
		verify(tasks).updatePayloadIfUnchanged(eq("T1"), any(), any(), any())
		verify(tasks, never()).complete(any(), any(), anyOrNull())
		verify(careRules, never()).publishTaskCompleted(any(), any(), any())
	}

	@Test
	fun `batchComplete rejects oversized batch`() {
		val items = (1..NurseTaskService.MAX_BATCH_SIZE + 1).map {
			com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteItemDto(id = "T$it")
		}
		val ex = assertThrows(BizException::class.java) { service.batchComplete(admin(), items) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(tasks, never()).findById(any())
	}

	@Test
	fun `complete care evidence conflicts when payload changed concurrently`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING).copy(payload = careEvidencePayload()))
		whenever(tasks.updatePayloadIfUnchanged(eq("T1"), any(), any(), any())).thenReturn(0)

		val data = mapOf(
			"details" to mapOf("NOTE" to mapOf("value" to "已宣教", "text" to "已宣教")),
		)
		val ex = assertThrows(BizException::class.java) {
			service.complete("T1", admin(), evidenceKey = "1", evidenceData = data)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	@Test
	fun `complete rejects evidenceData when task has no evidence forms`() {
		whenever(tasks.findById("T1")).thenReturn(taskRow(status = NurseTaskStatus.PENDING))
		val data = mapOf(
			"details" to mapOf("NOTE" to mapOf("value" to "x", "text" to "x")),
		)
		val ex = assertThrows(BizException::class.java) {
			service.complete("T1", admin(), evidenceKey = "1", evidenceData = data)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("本任务无需填写证据", ex.message)
		verify(tasks, never()).complete(any(), any(), anyOrNull())
	}

	private fun riskMeasure(id: Long, caseId: Long) = QcRiskMeasureJdbcRepository.Row(
		id = id,
		caseId = caseId,
		content = "床栏防护",
		source = "CUSTOM",
		tplCode = null,
		itemCode = null,
		freq = null,
		ownerEmpNo = null,
		ownerName = null,
		dueDate = LocalDate.parse("2026-10-17"),
		status = WorkStatus.PENDING,
		doneNote = null,
		evidenceForms = null,
		doneAt = null,
		doneBy = null,
		doneName = null,
		sortOrder = 0,
		createTime = Instant.parse("2026-10-16T08:00:00Z"),
		updateTime = null,
	)

	private fun careEvidencePayload(): String {
		val formsJson = EvidenceForms.encode(
			listOf(
				EvidenceForms.Input(
					name = "完成证据",
					reqs = AdverseEvidenceForm.Reqs(note = true),
				),
			),
			mapper,
		)!!
		return mapper.writeValueAsString(
			mapOf(CareEvidenceReqs.PAYLOAD_FORMS_KEY to mapper.readTree(formsJson)),
		)
	}

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun stubWard() {
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(
					id = 1, code = "W1", hisCode = "H-W1", name = "一病区",
					parentId = null, parentCode = null, parentName = null,
				),
			),
		)
	}

	// ---------- 时间轴 ----------

	@Test
	fun `timeline keeps null planTime for unscheduled items`() {
		stubWard()
		val scheduled = taskRow(status = NurseTaskStatus.PENDING).copy(
			id = "T-S",
			planTime = Instant.parse("2026-11-23T08:00:00Z"),
			bedNo = "01",
			patientName = "张三",
		)
		val unscheduled = taskRow(status = NurseTaskStatus.PENDING).copy(id = "T-U", planTime = null)
		whenever(tasks.findTimelineByWardKeys(any(), any(), any(), any(), any(), any()))
			.thenReturn(listOf(scheduled, unscheduled))

		val vo = service.timeline(admin(), "W1", listOf("C1"))

		assertEquals(0, vo.startTime.atZone(java.time.ZoneId.systemDefault()).minute)
		assertEquals(listOf("T-S", "T-U"), vo.items.map { it.id })
		assertNull(vo.items[1].planTime)
		assertEquals("patrol", vo.items[1].category)
		assertEquals("01", vo.items[0].bedNo)
		assertEquals("张三", vo.items[0].patientName)
	}

	@Test
	fun `timeline marks overdue only for pending tasks`() {
		stubWard()
		val past = Instant.now().minusSeconds(3600)
		val pending = taskRow(status = NurseTaskStatus.PENDING, dueTime = past).copy(id = "T-P")
		val done = taskRow(status = NurseTaskStatus.DONE, dueTime = past).copy(id = "T-D")
		whenever(tasks.findTimelineByWardKeys(any(), any(), any(), any(), any(), any()))
			.thenReturn(listOf(pending, done))

		val vo = service.timeline(admin(), "W1", listOf("C1"))

		assertTrue(vo.items[0].overdue)
		assertFalse(vo.items[1].overdue)
	}

	private fun taskRow(status: Int, dueTime: Instant? = null) = NurseTaskJdbcRepository.TaskRow(
		id = "T1",
		careItemId = "PLAN1",
		taskType = "patrol",
		title = "跌倒巡视",
		content = "跌倒中高危床旁巡视",
		usageText = "床旁巡视",
		freq = "q2h",
		status = status,
		patientId = "P1",
		visitId = "101",
		cureNo = "C1",
		planTime = Instant.parse("2026-01-01T00:00:00Z"),
		dueTime = dueTime,
		executorEmpNo = null,
		executorName = null,
		sourceType = "CARE_RULE",
		sourceRefId = null,
		sourceEvent = "SHEET_ARCHIVED",
		sourceRecordId = "R1",
		sourceSubCode = "FALL_PATROL",
		sheetCode = "RISK_FALL",
		payload = null,
		completeTime = null,
		completeBy = null,
		completeName = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "超管",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}


