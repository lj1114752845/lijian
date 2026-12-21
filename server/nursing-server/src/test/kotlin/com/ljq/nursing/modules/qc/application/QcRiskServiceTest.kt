package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareRiskTagCatalog
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.application.measure.CareClinicalMeasureService
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.ClearQcRiskCaseRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import com.ljq.nursing.modules.qc.application.risk.QcRiskCaseService
import com.ljq.nursing.modules.qc.application.risk.QcRiskLifecycleService
import com.ljq.nursing.modules.qc.application.risk.QcRiskMeasureService
import com.ljq.nursing.modules.qc.application.risk.QcRiskVoMapper
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import com.ljq.nursing.modules.user.application.UserService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcRiskServiceTest {

	@Mock
	lateinit var caseRepo: QcRiskCaseJdbcRepository

	@Mock
	lateinit var measureRepo: QcRiskMeasureJdbcRepository

	@Mock
	lateinit var taskSync: QcRiskTaskSync

	@Mock
	lateinit var userService: UserService

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var careRules: CareRuleJdbcRepository

	@Mock
	lateinit var careMeasures: CareMeasureSelectionService

	@Mock
	lateinit var careClinical: CareClinicalMeasureService

	@Mock
	lateinit var visitRiskRepo: PatVisitRiskJdbcRepository

	@Mock
	lateinit var riskTagCatalog: CareRiskTagCatalog

	@Mock
	lateinit var uploads: UploadResourceJdbcRepository

	lateinit var service: QcRiskService

	private val user = LoginUser(
		id = 1L,
		empNo = "QC1",
		name = "质控",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = listOf("qc:risk:view"),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	@BeforeEach
	fun setUp() {
		val objectMapper = ObjectMapper()
		val voMapper = QcRiskVoMapper(visitRiskRepo, riskTagCatalog, objectMapper)
		val cases = QcRiskCaseService(caseRepo, measureRepo, taskSync, realtime, careRules, voMapper)
		val measures = QcRiskMeasureService(
			caseRepo, measureRepo, taskSync, userService, realtime, careRules, careClinical,
			careMeasures, cases, voMapper, objectMapper, uploads,
		)
		val lifecycle = QcRiskLifecycleService(caseRepo, measureRepo, taskSync, riskTagCatalog, cases)
		service = QcRiskService(cases, measures, lifecycle)
		whenever(caseRepo.lockById(any())).thenReturn(true)
		whenever(caseRepo.lockVisitStatus(any())).thenReturn(VisitStatuses.IN)
		whenever(careRules.lockVisitStatus(any())).thenReturn(VisitStatuses.IN)
		whenever(measureRepo.findByIdForUpdate(any())).thenAnswer { inv ->
			measureRepo.findById(inv.getArgument(0))
		}
		whenever(measureRepo.listByCaseForUpdate(any())).thenAnswer { inv ->
			measureRepo.listByCase(inv.getArgument(0))
		}
		whenever(riskTagCatalog.isQcRisk(any())).thenReturn(true)
		whenever(riskTagCatalog.qcDisplayName(any())).thenAnswer { inv ->
			val code = (inv.getArgument<String>(0)).trim().uppercase()
			when (code) {
				"FALL" -> "跌倒"
				"BED_FALL" -> "坠床"
				else -> code
			}
		}
	}

	@Test
	fun `addMeasure creates custom one-shot ledger task`() {
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(userService.empBelongsToWard("N01", "W1")).thenReturn(true)
		whenever(
			measureRepo.insert(
				any(), any(), any(), any(), anyOrNull(), any(), any(), eq("CUSTOM"),
				isNull(), isNull(), isNull(), anyOrNull(), anyOrNull(), isNull(),
			),
		).thenReturn(88L)
		whenever(measureRepo.findById(88L)).thenReturn(openMeasure(88L, 11L))

		val mid = service.addMeasure(
			user,
			11L,
			SaveQcRiskMeasureRequest(content = "加强陪护宣教", ownerEmpNo = "N01", ownerName = "护士甲"),
		)
		assertEquals(88L, mid)
		verify(taskSync).syncOpen(any(), any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `completeMyMeasure without evidence marks done`() {
		val nurse = user.copy(empNo = "N01", reserved = false, permissions = listOf("clinical:qc-risk"))
		whenever(measureRepo.findById(8L)).thenReturn(openMeasure(8L, 11L))
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(measureRepo.markDone(eq(8L), anyOrNull(), any())).thenReturn(1)

		val vo = service.completeMyMeasure(nurse, 8L, CompleteQcRiskMeasureRequest())
		assertEquals(true, vo.completed)
		verify(taskSync).complete(eq(8L), any())
	}

	@Test
	fun `completion rechecks measure after case lock and rejects concurrent done`() {
		val nurse = user.copy(empNo = "N01", reserved = false, permissions = listOf("clinical:qc-risk"))
		val pending = openMeasure(8L, 11L)
		whenever(measureRepo.findById(8L)).thenReturn(pending)
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		doReturn(pending.copy(status = WorkStatus.DONE)).whenever(measureRepo).findByIdForUpdate(8L)

		val ex = assertThrows(BizException::class.java) {
			service.completeMyMeasure(nurse, 8L, CompleteQcRiskMeasureRequest())
		}
		assertEquals("措施已完成", ex.message)

		val order = inOrder(caseRepo, measureRepo, taskSync)
		order.verify(caseRepo).lockById(11L)
		order.verify(measureRepo).findByIdForUpdate(8L)
		verify(taskSync, never()).complete(any(), any())
		verify(measureRepo, never()).markDone(any(), anyOrNull(), any())
	}

	@Test
	fun `manual clear rejects discharge and transfer reasons`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(measureRepo.countOpenByCase(11L)).thenReturn(0)
		assertThrows(BizException::class.java) {
			service.clear(user, 11L, ClearQcRiskCaseRequest(clearReason = "DISCHARGE"))
		}
		assertThrows(BizException::class.java) {
			service.clear(user, 11L, ClearQcRiskCaseRequest(clearReason = "TRANSFER"))
		}
		verify(caseRepo, never()).clear(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `onPatientTransfer clears assignees then relocates active cases`() {
		val actor = AuditActor(empNo = "HIS", name = "HIS同步", at = Instant.parse("2026-10-16T12:00:00Z"))
		val visit = QcRiskCaseJdbcRepository.VisitSnapshot(
			visitId = 9,
			cureNo = "C1",
			patientId = "P1",
			wardCode = "W2",
			deptCode = "D2",
			patientName = "张三",
			bedNo = "12",
			dutyNurseEmpNo = null,
			dutyNurseName = null,
		)
		whenever(caseRepo.findVisitSnapshot("C1")).thenReturn(visit)
		whenever(caseRepo.listActiveByCureNoForUpdate("C1")).thenReturn(listOf(activeCase(11L)))
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L).copy(wardCode = "W2", deptCode = "D2", bedNo = "12"))
		whenever(measureRepo.listByCase(11L)).thenReturn(
			listOf(openMeasure(8L, 11L).copy(ownerEmpNo = null, ownerName = null)),
		)
		doReturn(openMeasure(8L, 11L)).whenever(measureRepo).findByIdForUpdate(8L)
		whenever(taskSync.loadPatientValues("C1")).thenReturn(mapOf("patientId" to "P1"))

		val n = service.onPatientTransfer("C1", actor)
		assertEquals(1, n)
		val order = inOrder(caseRepo, measureRepo, taskSync)
		order.verify(caseRepo).lockVisitStatus("C1")
		order.verify(caseRepo).listActiveByCureNoForUpdate("C1")
		order.verify(measureRepo).findByIdForUpdate(8L)
		order.verify(taskSync).clearAssigneesByCureNo(eq("C1"), any())
		order.verify(caseRepo).updatePlace(eq(11L), eq("W2"), eq("D2"), any())
		verify(measureRepo).clearOwnerOpenByCase(eq(11L), any())
		verify(measureRepo, never()).findById(any())
		verify(taskSync).loadPatientValues("C1")
		verify(taskSync).syncOpen(any(), any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `completeMyMeasure with evidence marks done after submit`() {
		val mapper = ObjectMapper()
		val forms = EvidenceForms.encode(
			listOf(
				EvidenceForms.Input(
					name = "完成证据",
					reqs = AdverseEvidenceForm.Reqs(note = true),
				),
			),
			mapper,
		)
		val nurse = user.copy(empNo = "N01", reserved = false, permissions = listOf("clinical:qc-risk"))
		whenever(measureRepo.findById(8L)).thenReturn(openMeasure(8L, 11L).copy(evidenceForms = forms))
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(measureRepo.markDone(eq(8L), anyOrNull(), any())).thenReturn(1)

		val vo = service.completeMyMeasure(
			nurse,
			8L,
			CompleteQcRiskMeasureRequest(
				evidenceKey = "1",
				evidenceData = mapOf(
					"details" to mapOf(
						"NOTE" to mapOf("value" to "已落实床栏", "text" to "已落实床栏"),
					),
				),
			),
		)
		assertEquals(true, vo.completed)
		verify(measureRepo).saveEvidenceForms(eq(8L), any(), any())

		// 因果：upsertExternal 仅更新 status∈{待办,超时}；若先 complete 再 sync，payload 永远停在交证前 → 查看空白
		val measureCap = argumentCaptor<QcRiskMeasureJdbcRepository.Row>()
		val order = inOrder(taskSync)
		order.verify(taskSync).syncOpen(any(), measureCap.capture(), any(), anyOrNull(), anyOrNull(), any())
		order.verify(taskSync).complete(eq(8L), any())
		val synced = EvidenceForms.read(measureCap.firstValue.evidenceForms, mapper)
		assertEquals(1, synced.size)
		assertEquals(EvidenceForms.STATUS_DONE, synced[0].status)
		assertFalse(synced[0].data.isNullOrBlank())
	}

	@Test
	fun `completeMyMeasure rejects missing evidence when forms configured`() {
		val mapper = ObjectMapper()
		val forms = EvidenceForms.encode(
			listOf(
				EvidenceForms.Input(
					name = "完成证据",
					reqs = AdverseEvidenceForm.Reqs(note = true),
				),
			),
			mapper,
		)
		val nurse = user.copy(empNo = "N01", reserved = false, permissions = listOf("clinical:qc-risk"))
		whenever(measureRepo.findById(8L)).thenReturn(openMeasure(8L, 11L).copy(evidenceForms = forms))
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))

		assertThrows(BizException::class.java) {
			service.completeMyMeasure(nurse, 8L, CompleteQcRiskMeasureRequest())
		}
		verify(measureRepo, never()).markDone(any(), anyOrNull(), any())
	}

	@Test
	fun `appendFromTpl rejects when ledger already open`() {
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"CANE", "拐杖", "ST", 20,
					execType = CareMeasureExecTypes.PATROL,
				),
			),
		)
		whenever(measureRepo.findOpenByTplItem(11L, "FALL_CARE", "CANE")).thenReturn(openMeasure(9L, 11L))

		val ex = assertThrows(BizException::class.java) {
			service.appendFromTpl(
				user,
				11L,
				AppendQcRiskTplMeasureRequest(
					tplCode = "FALL_CARE",
					itemCode = "CANE",
					ownerEmpNo = "N01",
					ownerName = "护士甲",
				),
			)
		}
		assertEquals("该措施已在待办中", ex.message)
		val order = inOrder(careRules, caseRepo)
		order.verify(careRules).lockVisitStatus("C1")
		order.verify(caseRepo).lockById(11L)
		verify(measureRepo, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
	}

	@Test
	fun `appendFromTpl rejects discharged visit before locking case`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.lockVisitStatus("C1")).thenReturn(VisitStatuses.OUT)

		val ex = assertThrows(BizException::class.java) {
			service.appendFromTpl(
				user,
				11L,
				AppendQcRiskTplMeasureRequest(
					tplCode = "FALL_CARE",
					itemCode = "CANE",
					ownerEmpNo = "N01",
					ownerName = "护士甲",
				),
			)
		}

		assertTrue(ex.message!!.contains("就诊已出院"))
		verify(caseRepo, never()).lockById(11L)
		verify(careMeasures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `appendFromTpl rejects when stopped care already reached exec limit`() {
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHOE", "防滑鞋", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL,
					execLimit = 1,
				),
			),
		)
		whenever(measureRepo.findOpenByTplItem(11L, "FALL_CARE", "SHOE")).thenReturn(null)
		whenever(careRules.findLatestItem("C1", "FALL_CARE", "SHOE")).thenReturn(
			CareRuleJdbcRepository.CareItemRef("ITEM_SHOE", "PLAN1", 2),
		)
		whenever(careRules.countGeneratedTasks("C1", "FALL_CARE", "SHOE")).thenReturn(1)

		val ex = assertThrows(BizException::class.java) {
			service.appendFromTpl(
				user,
				11L,
				AppendQcRiskTplMeasureRequest(
					tplCode = "FALL_CARE",
					itemCode = "SHOE",
					ownerEmpNo = "N01",
					ownerName = "护士甲",
				),
			)
		}
		assertEquals("已达执行上限，无法追加", ex.message)
		verify(careMeasures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `appendFromTpl rejects non patrol template measures`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHEET_EDU", "宣教文书", null, 20,
					execType = CareMeasureExecTypes.SHEET,
					execRef = "EDU",
				),
			),
		)

		val ex = assertThrows(BizException::class.java) {
			service.appendFromTpl(
				user,
				11L,
				AppendQcRiskTplMeasureRequest(tplCode = "FALL_CARE", itemCode = "SHEET_EDU"),
			)
		}

		assertEquals("高危追加仅支持护理巡视措施", ex.message)
		verify(careMeasures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(measureRepo, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
	}

	@Test
	fun `appendFromTpl refuses to create ledger without exact care instance`() {
		val item = CareTplItemDef("CANE", "拐杖", "ST", 20, execType = CareMeasureExecTypes.PATROL)
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.listTplItems("FALL_CARE")).thenReturn(listOf(item))
		whenever(careRules.findLatestItem("C1", "FALL_CARE", "CANE")).thenReturn(null)
		whenever(careRules.countGeneratedTasks("C1", "FALL_CARE", "CANE")).thenReturn(0)
		whenever(userService.empBelongsToWard("N01", "W1")).thenReturn(true)
		whenever(caseRepo.findVisitSnapshot("C1")).thenReturn(
			QcRiskCaseJdbcRepository.VisitSnapshot(9, "C1", "P1", "W1", "D1", "张三", "01", "N01", "护士甲"),
		)
		whenever(careRules.listClinicalPlanItems("C1", listOf("FALL_CARE"))).thenReturn(emptyList())

		val ex = assertThrows(BizException::class.java) {
			service.appendFromTpl(
				user,
				11L,
				AppendQcRiskTplMeasureRequest(tplCode = "FALL_CARE", itemCode = "CANE", ownerEmpNo = "N01", ownerName = "护士甲"),
			)
		}

		assertEquals("护理措施实例未创建，请刷新后重试", ex.message)
		verify(measureRepo, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
		verifyNoInteractions(taskSync)
	}

	@Test
	fun `appendFromTpl keeps other template measures active`() {
		val item = CareTplItemDef("CANE", "拐杖", "ST", 20, execType = CareMeasureExecTypes.PATROL)
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.listTplItems("FALL_CARE")).thenReturn(listOf(item))
		whenever(careRules.findLatestItem("C1", "FALL_CARE", "CANE")).thenReturn(null)
		whenever(careRules.countGeneratedTasks("C1", "FALL_CARE", "CANE")).thenReturn(0)
		whenever(userService.empBelongsToWard("N01", "W1")).thenReturn(true)
		whenever(caseRepo.findVisitSnapshot("C1")).thenReturn(
			QcRiskCaseJdbcRepository.VisitSnapshot(9, "C1", "P1", "W1", "D1", "张三", "01", "N01", "护士甲"),
		)
		whenever(
			measureRepo.insert(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), eq("CARE_TPL"),
				eq("FALL_CARE"), eq("CANE"), eq("ST"), anyOrNull(), anyOrNull(), eq("ITEM1"),
			),
		).thenReturn(88L)
		whenever(measureRepo.findById(88L)).thenReturn(
			openMeasure(88L, 11L).copy(source = "CARE_TPL", tplCode = "FALL_CARE", itemCode = "CANE", freq = "ST"),
		)
		whenever(careRules.listClinicalPlanItems("C1", listOf("FALL_CARE"))).thenReturn(
			listOf(clinicalItem(autoExec = false, doneTaskCount = 0).copy(itemCode = "CANE", freq = "ST")),
		)

		val result = service.appendFromTpl(
			user, 11L,
			AppendQcRiskTplMeasureRequest(tplCode = "FALL_CARE", itemCode = "CANE", ownerEmpNo = "N01", ownerName = "护士甲"),
		)

		assertEquals(88L, result.measureId)
		verify(careMeasures).applySelectedMeasures(
			eq("FALL_CARE"), any(), eq("P1"), eq("9"), eq("C1"), any(), eq("高危在监追加"),
			eq(null), eq(null), eq(user),
		)
		verify(taskSync).syncOpen(any(), any(), any(), anyOrNull(), eq("ITEM1"), eq(true))
	}

	@Test
	fun `listAppendableTplItems marks limit reached and ledger open with blockReason`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.listActiveItemCodesByTpl(eq("C1"), any())).thenReturn(
			mapOf("FALL_CARE" to setOf("SHOE")),
		)
		whenever(measureRepo.listByCase(11L)).thenReturn(
			listOf(
				openMeasure(9L, 11L).copy(
					source = "CARE_TPL",
					tplCode = "FALL_CARE",
					itemCode = "CANE",
					content = "拐杖",
				),
			),
		)
		whenever(careRules.findTplNames(any())).thenReturn(mapOf("FALL_CARE" to "跌倒防护"))
		whenever(careRules.listTplItemsByCodes(any())).thenReturn(
			mapOf(
				"FALL_CARE" to listOf(
					CareTplItemDef(
						"SHOE", "防滑鞋", "q2h", 10,
						execType = CareMeasureExecTypes.PATROL,
						execLimit = 1,
					),
					CareTplItemDef(
						"CANE", "拐杖", "ST", 20,
						execType = CareMeasureExecTypes.PATROL,
					),
					CareTplItemDef(
						"WHEEL", "轮椅", "ST", 30,
						execType = CareMeasureExecTypes.PATROL,
					),
					CareTplItemDef(
						"TAG_FALL", "跌倒风险标", null, 5,
						execType = CareMeasureExecTypes.RISK_TAG,
					),
					CareTplItemDef(
						"SHEET_EDU", "宣教文书", null, 40,
						execType = CareMeasureExecTypes.SHEET,
					),
				),
			),
		)
		whenever(careRules.countGeneratedTasks("C1", "FALL_CARE", "SHOE")).thenReturn(1)

		val list = service.listAppendableTplItems(user, 11L)
		assertFalse(list.any { it.itemCode == "TAG_FALL" || it.itemCode == "SHEET_EDU" })
		val shoe = list.first { it.itemCode == "SHOE" }
		val cane = list.first { it.itemCode == "CANE" }
		val wheel = list.first { it.itemCode == "WHEEL" }
		assertEquals(true, shoe.alreadyOpen)
		assertEquals("已达执行上限", shoe.blockReason)
		assertEquals(true, cane.alreadyOpen)
		assertEquals("待办中", cane.blockReason)
		assertEquals(false, wheel.alreadyOpen)
		assertEquals(null, wheel.blockReason)
	}

	@Test
	fun `ensureActiveFromTag locks visit and refuses discharged patient`() {
		whenever(caseRepo.lockVisitStatus("C1")).thenReturn(VisitStatuses.OUT)

		val id = service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE,
			AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-10-16T12:00:00Z")),
		)

		assertEquals(null, id)
		verify(caseRepo).lockVisitStatus("C1")
		verify(caseRepo, never()).findActive(any(), any())
		verify(caseRepo, never()).insert(
			any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `assessment without source timestamps does not advance latest batch`() {
		val current = activeCase(5L).copy(
			latestAssessRecordId = "REC_NEW",
			latestAssessAt = Instant.parse("2026-10-16T12:00:00Z"),
			latestAssessSubmittedAt = Instant.parse("2026-10-16T12:00:30Z"),
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(current)

		val id = service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE,
			AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-10-16T13:00:00Z")),
			sourceRecordId = "REC_OLD",
			assessedAt = Instant.parse("2026-10-16T08:00:00Z"),
		)

		assertEquals(5L, id)
		verify(caseRepo, never()).advanceAssessment(any(), any(), any(), any(), any())
		verifyNoInteractions(measureRepo, taskSync, realtime)
	}

	@Test
	fun `ensureActiveFromTag is idempotent when active exists`() {
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(activeCase(5L))
		val id = service.ensureActiveFromTag(
			"C1",
			"FALL",
			QcRiskSource.RULE,
			AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-10-16T08:00:00Z")),
		)
		assertEquals(5L, id)
		verify(caseRepo, never()).insert(
			any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `newer assessment advances batch without cancelling existing custom measures`() {
		val oldAt = Instant.parse("2026-10-16T08:00:00Z")
		val newAt = Instant.parse("2026-10-16T12:00:00Z")
		val actor = AuditActor(empNo = "SYS", name = "系统", at = newAt)
		val previous = activeCase(5L).copy(
			latestAssessRecordId = "REC_OLD",
			latestAssessAt = oldAt,
			latestAssessSubmittedAt = oldAt,
		)
		val current = previous.copy(
			latestAssessRecordId = "REC_NEW",
			latestAssessAt = newAt,
			latestAssessSubmittedAt = newAt,
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(previous)
		whenever(caseRepo.lockById(5L)).thenReturn(true)
		whenever(caseRepo.findById(5L)).thenReturn(previous, current)
		whenever(caseRepo.advanceAssessment(5L, "REC_NEW", newAt, newAt, actor)).thenReturn(1)

		val id = service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_NEW", assessedAt = newAt, submittedAt = newAt,
		)

		assertEquals(5L, id)
		verify(taskSync, never()).cancel(any(), any())
		verify(measureRepo, never()).cancelPendingByIds(any(), any(), any())
		verify(realtime).riskChanged(
			eq("W1"), eq("C1"), eq("REASSESS"), eq(5L),
			eq("RK202610160001"), isNull(), eq("N01"), anyOrNull(),
		)
	}

	@Test
	fun `same second assessment advances when submitted later`() {
		val assessedAt = Instant.parse("2026-10-16T12:00:00Z")
		val oldSubmittedAt = assessedAt.minusSeconds(30)
		val newSubmittedAt = assessedAt.plusSeconds(30)
		val actor = AuditActor(empNo = "SYS", name = "系统", at = newSubmittedAt)
		val previous = activeCase(5L).copy(
			latestAssessRecordId = "REC_OLD",
			latestAssessAt = assessedAt,
			latestAssessSubmittedAt = oldSubmittedAt,
		)
		val current = previous.copy(
			latestAssessRecordId = "REC_NEW",
			latestAssessSubmittedAt = newSubmittedAt,
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(previous)
		whenever(caseRepo.findById(5L)).thenReturn(previous, current)
		whenever(caseRepo.advanceAssessment(5L, "REC_NEW", assessedAt, newSubmittedAt, actor)).thenReturn(1)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_NEW", assessedAt = assessedAt, submittedAt = newSubmittedAt,
		)

		verify(caseRepo).advanceAssessment(5L, "REC_NEW", assessedAt, newSubmittedAt, actor)
		verifyNoInteractions(taskSync)
	}

	@Test
	fun `same second assessment rejects earlier submission`() {
		val assessedAt = Instant.parse("2026-10-16T12:00:00Z")
		val currentSubmittedAt = assessedAt.plusSeconds(30)
		val oldSubmittedAt = assessedAt.minusSeconds(30)
		val actor = AuditActor(empNo = "SYS", name = "系统", at = oldSubmittedAt)
		val current = activeCase(5L).copy(
			latestAssessRecordId = "REC_NEW",
			latestAssessAt = assessedAt,
			latestAssessSubmittedAt = currentSubmittedAt,
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(current)
		whenever(caseRepo.findById(5L)).thenReturn(current)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_OLD", assessedAt = assessedAt, submittedAt = oldSubmittedAt,
		)

		verify(caseRepo, never()).advanceAssessment(any(), any(), any(), any(), any())
		verifyNoInteractions(measureRepo, taskSync, realtime)
	}

	@Test
	fun `identical assessment timestamps use record id as stable tie breaker`() {
		val at = Instant.parse("2026-10-16T12:00:00Z")
		val actor = AuditActor(empNo = "SYS", name = "系统", at = at)
		val previous = activeCase(5L).copy(
			latestAssessRecordId = "REC_A",
			latestAssessAt = at,
			latestAssessSubmittedAt = at,
		)
		val current = previous.copy(latestAssessRecordId = "REC_B")
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(previous)
		whenever(caseRepo.findById(5L)).thenReturn(previous, current)
		whenever(caseRepo.advanceAssessment(5L, "REC_B", at, at, actor)).thenReturn(1)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_B", assessedAt = at, submittedAt = at,
		)

		verify(caseRepo).advanceAssessment(5L, "REC_B", at, at, actor)
	}

	@Test
	fun `identical assessment timestamps reject smaller record id`() {
		val at = Instant.parse("2026-10-16T12:00:00Z")
		val actor = AuditActor(empNo = "SYS", name = "系统", at = at)
		val current = activeCase(5L).copy(
			latestAssessRecordId = "REC_B",
			latestAssessAt = at,
			latestAssessSubmittedAt = at,
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(current)
		whenever(caseRepo.findById(5L)).thenReturn(current)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_A", assessedAt = at, submittedAt = at,
		)

		verify(caseRepo, never()).advanceAssessment(any(), any(), any(), any(), any())
		verifyNoInteractions(measureRepo, taskSync, realtime)
	}

	@Test
	fun `batch switch leaves pending custom measures untouched`() {
		val oldAt = Instant.parse("2026-10-16T08:00:00Z")
		val newAt = Instant.parse("2026-10-16T12:00:00Z")
		val actor = AuditActor(empNo = "SYS", name = "系统", at = newAt)
		val previous = activeCase(5L).copy(
			latestAssessRecordId = "REC_OLD",
			latestAssessAt = oldAt,
			latestAssessSubmittedAt = oldAt,
		)
		val current = previous.copy(
			latestAssessRecordId = "REC_NEW",
			latestAssessAt = newAt,
			latestAssessSubmittedAt = newAt,
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(previous)
		whenever(caseRepo.findById(5L)).thenReturn(previous, current)
		whenever(caseRepo.advanceAssessment(5L, "REC_NEW", newAt, newAt, actor)).thenReturn(1)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_NEW", assessedAt = newAt, submittedAt = newAt,
		)

		verify(taskSync, never()).cancel(any(), any())
		verify(measureRepo, never()).cancelPendingByIds(any(), any(), any())
	}

	@Test
	fun `same assessment record replay does not cancel current batch`() {
		val at = Instant.parse("2026-10-16T12:00:00Z")
		val actor = AuditActor(empNo = "SYS", name = "系统", at = at)
		val current = activeCase(5L).copy(latestAssessRecordId = "REC_NEW", latestAssessAt = at)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(current)
		whenever(caseRepo.lockById(5L)).thenReturn(true)
		whenever(caseRepo.findById(5L)).thenReturn(current)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_NEW", assessedAt = at, submittedAt = at,
		)

		verify(caseRepo, never()).advanceAssessment(any(), any(), any(), any(), any())
		verifyNoInteractions(measureRepo, taskSync, realtime)
	}

	@Test
	fun `older assessment cannot roll back latest batch`() {
		val oldAt = Instant.parse("2026-10-16T08:00:00Z")
		val newAt = Instant.parse("2026-10-16T12:00:00Z")
		val actor = AuditActor(empNo = "SYS", name = "系统", at = oldAt)
		val current = activeCase(5L).copy(latestAssessRecordId = "REC_NEW", latestAssessAt = newAt)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(current)
		whenever(caseRepo.lockById(5L)).thenReturn(true)
		whenever(caseRepo.findById(5L)).thenReturn(current)

		service.ensureActiveFromTag(
			"C1", "FALL", QcRiskSource.RULE, actor,
			sourceRecordId = "REC_OLD", assessedAt = oldAt, submittedAt = oldAt,
		)

		verify(caseRepo, never()).advanceAssessment(any(), any(), any(), any(), any())
		verifyNoInteractions(measureRepo, taskSync, realtime)
	}

	@Test
	fun `ensureActiveFromTag reopens cleared case instead of insert`() {
		val cleared = activeCase(11L).copy(
			status = "CLEARED",
			clearedAt = Instant.parse("2026-10-16T10:00:00Z"),
			clearReason = "MANUAL",
			reopenCount = 0,
		)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(null)
		whenever(caseRepo.findLatestCleared("C1", "FALL")).thenReturn(cleared)
		whenever(caseRepo.findVisitSnapshot("C1")).thenReturn(
			QcRiskCaseJdbcRepository.VisitSnapshot(
				visitId = 9,
				cureNo = "C1",
				patientId = "P1",
				wardCode = "W1",
				deptCode = "D1",
				patientName = "张三",
				bedNo = "01",
				dutyNurseEmpNo = "N01",
				dutyNurseName = "护士甲",
			),
		)
		whenever(
			caseRepo.reopenFromCleared(
				eq(11L), eq("FALL"), eq("MEDIUM"), eq("RULE"), any(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(1)
		whenever(caseRepo.findById(11L)).thenReturn(
			cleared.copy(status = "ACTIVE", clearedAt = null, clearReason = null, reopenCount = 1),
		)

		val id = service.ensureActiveFromTag(
			"C1",
			"FALL",
			QcRiskSource.RULE,
			AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-10-16T12:00:00Z")),
		)
		assertEquals(11L, id)
		verify(caseRepo).reopenFromCleared(
			eq(11L), eq("FALL"), eq("MEDIUM"), eq("RULE"), any(), anyOrNull(), anyOrNull(), any(),
		)
		verify(caseRepo, never()).insert(
			any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(realtime).riskChanged(
			eq("W1"), eq("C1"), eq("REOPEN"), eq(11L), eq("RK202610160001"),
			isNull(), eq("N01"), anyOrNull(),
		)
	}

	@Test
	fun `ensureActiveFromTag defaults to MEDIUM and does not seed`() {
		whenever(caseRepo.findLatestCleared("C1", "FALL")).thenReturn(null)
		whenever(caseRepo.findActive("C1", "FALL")).thenReturn(null)
		whenever(caseRepo.findVisitSnapshot("C1")).thenReturn(
			QcRiskCaseJdbcRepository.VisitSnapshot(
				visitId = 9,
				cureNo = "C1",
				patientId = "P1",
				wardCode = "W1",
				deptCode = "D1",
				patientName = "张三",
				bedNo = "01",
				dutyNurseEmpNo = "N01",
				dutyNurseName = "护士甲",
			),
		)
		whenever(caseRepo.nextCaseNo(any())).thenReturn("RK202610160002")
		whenever(
			caseRepo.insert(
				any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(12L)
		whenever(caseRepo.findById(12L)).thenReturn(activeCase(12L).copy(riskLevel = "MEDIUM"))

		service.ensureActiveFromTag(
			"C1",
			"FALL",
			QcRiskSource.RULE,
			AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-10-16T08:00:00Z")),
		)

		val level = org.mockito.kotlin.argumentCaptor<String>()
		verify(caseRepo).insert(
			any(), any(), anyOrNull(), level.capture(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		assertEquals("MEDIUM", level.firstValue)
		verify(measureRepo, never()).insert(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
	}

	@Test
	fun `cancel closes open measures`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		whenever(measureRepo.listByCase(11L)).thenReturn(listOf(openMeasure(8L, 11L)))
		whenever(measureRepo.findByIdForUpdate(8L)).thenReturn(openMeasure(8L, 11L))
		whenever(caseRepo.cancel(eq(11L), any())).thenReturn(1)

		service.cancel(user, 11L)

		verify(taskSync).cancel(eq(8L), any())
		verify(measureRepo).cancelPendingByIds(eq(listOf(8L)), eq("个案已取消"), any())
		verify(caseRepo).cancel(eq(11L), any())
	}

	@Test
	fun `clear blocked when open measures remain`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		whenever(measureRepo.countOpenByCase(11L)).thenReturn(2)
		val ex = assertThrows(BizException::class.java) {
			service.clear(user, 11L, ClearQcRiskCaseRequest(clearReason = "MANUAL"))
		}
		assertEquals(true, ex.message?.contains("防护措施") == true)
	}

	@Test
	fun `deleteMeasure rejects DONE`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(caseRepo.lockById(11L)).thenReturn(true)
		whenever(measureRepo.findByIdForUpdate(8L)).thenReturn(
			openMeasure(8L, 11L).copy(status = WorkStatus.DONE),
		)
		assertThrows(BizException::class.java) {
			service.deleteMeasure(user, 11L, 8L)
		}
	}

	@Test
	fun `completeMyMeasure rejects non owner`() {
		whenever(measureRepo.findById(8L)).thenReturn(openMeasure(8L, 11L).copy(ownerEmpNo = "OTHER"))
		val nurse = user.copy(empNo = "N01", reserved = false, permissions = emptyList())
		assertThrows(BizException::class.java) {
			service.completeMyMeasure(nurse, 8L, CompleteQcRiskMeasureRequest())
		}
	}

	@Test
	fun `get prepends visit risk tag as default clinical measure`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L).copy(source = "RULE"))
		whenever(measureRepo.listByCase(11L)).thenReturn(emptyList())
		whenever(careRules.listClinicalPlanItems(eq("C1"), any())).thenReturn(emptyList())
		whenever(visitRiskRepo.listByVisitId(9L)).thenReturn(
			listOf(PatVisitRiskJdbcRepository.RiskRow("FALL", "跌倒", "RULE")),
		)
		whenever(riskTagCatalog.displayName("FALL")).thenReturn("跌倒")

		val vo = service.get(user, 11L)
		assertEquals(1, vo.clinicalMeasures.size)
		assertEquals(true, vo.clinicalMeasures[0].defaultMeasure)
		assertEquals(true, vo.clinicalMeasures[0].executed)
		assertEquals(false, vo.clinicalMeasures[0].canCancel)
		assertEquals("默认执行", vo.clinicalMeasures[0].originLabel)
	}

	@Test
	fun `get clinical measures returns all active and stopped instances`() {
		whenever(caseRepo.findById(11L)).thenReturn(
			activeCase(11L).copy(source = "RULE", latestAssessRecordId = "REC_NEW"),
		)
		whenever(measureRepo.listByCase(11L)).thenReturn(emptyList())
		whenever(visitRiskRepo.listByVisitId(9L)).thenReturn(emptyList())
		whenever(careRules.listClinicalPlanItems(eq("C1"), any())).thenReturn(
			listOf(
				clinicalItem(autoExec = false, doneTaskCount = 0).copy(
					itemId = "OLD",
					itemCode = "PATROL_FALL",
					itemName = "跌倒风险巡视",
					itemStatus = 2,
					sourceRecordId = "REC_OLD",
					startTime = Instant.parse("2026-10-22T06:39:00Z"),
				),
				clinicalItem(autoExec = false, doneTaskCount = 0).copy(
					itemId = "NEW",
					itemCode = "PATROL_FALL",
					itemName = "跌倒风险巡视",
					itemStatus = 1,
					sourceRecordId = "REC_NEW",
					startTime = Instant.parse("2026-10-22T11:48:00Z"),
				),
			),
		)

		val vo = service.get(user, 11L)
		assertEquals(2, vo.clinicalMeasures.size)
		assertEquals("OLD", vo.clinicalMeasures[0].itemId)
		assertEquals("已停止", vo.clinicalMeasures[0].statusLabel)
		assertEquals("NEW", vo.clinicalMeasures[1].itemId)
		assertEquals("生效中", vo.clinicalMeasures[1].statusLabel)
	}

	@Test
	fun `cancelClinicalMeasure rejects default auto_exec`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.findClinicalPlanItem("ITEM1")).thenReturn(
			clinicalItem(autoExec = true, doneTaskCount = 0),
		)
		val ex = assertThrows(BizException::class.java) {
			service.cancelClinicalMeasure(user, 11L, "ITEM1")
		}
		assertEquals(true, ex.message?.contains("默认") == true)
	}

	@Test
	fun `cancelClinicalMeasure rejects executed`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.findClinicalPlanItem("ITEM1")).thenReturn(
			clinicalItem(autoExec = false, doneTaskCount = 1),
		)
		val ex = assertThrows(BizException::class.java) {
			service.cancelClinicalMeasure(user, 11L, "ITEM1")
		}
		assertEquals(true, ex.message?.contains("执行") == true)
	}

	@Test
	fun `cancelClinicalMeasure stops non-default unused item`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.findClinicalPlanItem("ITEM1")).thenReturn(
			clinicalItem(autoExec = false, doneTaskCount = 0),
		)
		whenever(careRules.countActiveItems("PLAN1")).thenReturn(0)

		service.cancelClinicalMeasure(user, 11L, "ITEM1")

		verify(careClinical).cancelUnexecuted(eq("ITEM1"), any())
		verify(careRules).stopPlan(eq("PLAN1"), any())
		verify(realtime).taskChanged(eq("C1"), eq("CANCEL"), isNull(), isNull(), eq("W1"), isNull())
	}

	@Test
	fun `cancelClinicalMeasure also cancels linked pending template ledger`() {
		val ledger = openMeasure(8L, 11L).copy(source = "CARE_TPL", tplCode = "FALL_CARE", itemCode = "BED_RAIL")
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(careRules.findClinicalPlanItem("ITEM1")).thenReturn(clinicalItem(autoExec = false, doneTaskCount = 0))
		whenever(measureRepo.findOpenByTplItem(11L, "FALL_CARE", "BED_RAIL")).thenReturn(ledger)
		whenever(measureRepo.findById(8L)).thenReturn(ledger)
		whenever(measureRepo.cancelPendingByIds(eq(listOf(8L)), any(), any())).thenReturn(1)
		whenever(careRules.countActiveItems("PLAN1")).thenReturn(0)

		service.cancelClinicalMeasure(user, 11L, "ITEM1")

		verify(careClinical).cancelUnexecuted(eq("ITEM1"), any())
		verify(measureRepo).cancelPendingByIds(eq(listOf(8L)), eq("护理措施已停止"), any())
		verify(careRules).stopPlan(eq("PLAN1"), any())
	}

	@Test
	fun `delete pending template measure also stops its clinical instance`() {
		val ledger = openMeasure(8L, 11L).copy(source = "CARE_TPL", tplCode = "FALL_CARE", itemCode = "BED_RAIL", freq = "ST")
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(measureRepo.findById(8L)).thenReturn(ledger)
		whenever(careRules.listClinicalPlanItems("C1", listOf("FALL_CARE"))).thenReturn(
			listOf(clinicalItem(autoExec = false, doneTaskCount = 0)),
		)
		whenever(careRules.countActiveItems("PLAN1")).thenReturn(0)
		whenever(measureRepo.cancelPendingByIds(eq(listOf(8L)), any(), any())).thenReturn(1)

		service.deleteMeasure(user, 11L, 8L)

		verify(careClinical).cancelUnexecuted(eq("ITEM1"), any())
		verify(careRules).stopPlan(eq("PLAN1"), any())
		verify(taskSync).cancel(eq(8L), any())
		verify(measureRepo).cancelPendingByIds(eq(listOf(8L)), eq("质控措施已删除"), any())
	}

	@Test
	fun `list maps cases without measures`() {
		whenever(
			caseRepo.list(
				status = isNull(),
				riskCode = isNull(),
				wardCodes = any(),
				deptCodes = any(),
				scopeAll = eq(true),
			),
		).thenReturn(listOf(activeCase(11L)))
		whenever(measureRepo.countOpenByCase(11L)).thenReturn(2)

		val vos = service.list(user, null, null)
		assertEquals(1, vos.size)
		assertEquals("RK202610160001", vos[0].caseNo)
		assertEquals(2, vos[0].openMeasureCount)
		assertTrue(vos[0].measures.isEmpty())
	}

	@Test
	fun `discharge prelock orders visit cases and measures before tasks`() {
		val pending = openMeasure(8L, 11L)
		whenever(caseRepo.listActiveByCureNoForUpdate("C1")).thenReturn(listOf(activeCase(11L)))
		whenever(measureRepo.listByCase(11L)).thenReturn(listOf(pending))
		doReturn(pending).whenever(measureRepo).findByIdForUpdate(8L)

		service.lockActiveForDischarge("C1")

		val order = inOrder(caseRepo, measureRepo, taskSync)
		order.verify(caseRepo).lockVisitStatus("C1")
		order.verify(caseRepo).listActiveByCureNoForUpdate("C1")
		order.verify(measureRepo).findByIdForUpdate(8L)
		verifyNoInteractions(taskSync)
	}

	@Test
	fun `clearActiveOnDischarge cancels open measures and clears cases`() {
		val actor = AuditActor(empNo = "HIS", name = "HIS同步", at = Instant.parse("2026-10-16T12:00:00Z"))
		whenever(caseRepo.listActiveByCureNoForUpdate("C1")).thenReturn(listOf(activeCase(11L)))
		whenever(measureRepo.listByCase(11L)).thenReturn(listOf(openMeasure(8L, 11L)))
		whenever(measureRepo.findByIdForUpdate(8L)).thenReturn(openMeasure(8L, 11L))
		whenever(caseRepo.clear(eq(11L), eq("DISCHARGE"), anyOrNull(), eq(actor))).thenReturn(1)
		whenever(caseRepo.findById(11L)).thenReturn(
			activeCase(11L),
			activeCase(11L).copy(status = "CLEARED", clearReason = "DISCHARGE"),
		)

		val n = service.clearActiveOnDischarge("C1", actor)
		assertEquals(1, n)
		verify(taskSync).cancel(eq(8L), eq(actor))
		verify(measureRepo).cancelPendingByIds(eq(listOf(8L)), eq("出院自动转归"), eq(actor))
		verify(realtime).riskChanged(
			eq("W1"),
			eq("C1"),
			eq("CLEARED"),
			eq(11L),
			eq("RK202610160001"),
			isNull(),
			eq("N01"),
			anyOrNull(),
		)
	}

	@Test
	fun `clearActiveOnDischarge blank cure returns zero`() {
		assertEquals(0, service.clearActiveOnDischarge("  ", AuditActor(empNo = "HIS", name = "HIS", at = Instant.now())))
		verify(caseRepo, never()).listActiveByCureNoForUpdate(any())
	}

	@Test
	fun `listMyOpenMeasures maps owner todos`() {
		whenever(measureRepo.listOpenByOwner("QC1")).thenReturn(
			listOf(
				QcRiskMeasureJdbcRepository.TodoRow(
					measure = openMeasure(8L, 11L),
					caseNo = "RK001",
					riskCode = "FALL",
					riskName = "跌倒",
					caseStatus = "ACTIVE",
					wardCode = "W1",
					patientName = "张三",
					bedNo = "01",
					cureNo = "C1",
				),
			),
		)
		val vos = service.listMyOpenMeasures(user)
		assertEquals(1, vos.size)
		assertEquals(8L, vos[0].id)
		assertEquals("床栏", vos[0].content)
		assertEquals("C1", vos[0].cureNo)
	}

	@Test
	fun `listPendingOpenMeasures uses data scope`() {
		whenever(
			measureRepo.listOpenInScope(
				wardCodes = any(),
				deptCodes = any(),
				scopeAll = eq(true),
			),
		).thenReturn(emptyList())

		assertTrue(service.listPendingOpenMeasures(user).isEmpty())
		verify(measureRepo).listOpenInScope(
			wardCodes = eq(emptyList()),
			deptCodes = eq(emptyList()),
			scopeAll = eq(true),
		)
	}

	@Test
	fun `updateMeasure syncs task after meta update`() {
		whenever(caseRepo.findById(11L)).thenReturn(activeCase(11L))
		whenever(measureRepo.findById(8L)).thenReturn(openMeasure(8L, 11L), openMeasure(8L, 11L).copy(content = "新内容"))
		whenever(userService.empBelongsToWard("N01", "W1")).thenReturn(true)

		service.updateMeasure(
			user,
			11L,
			8L,
			SaveQcRiskMeasureRequest(content = "新内容", ownerEmpNo = "N01", ownerName = "护士甲"),
		)

		verify(measureRepo).updateMeta(
			id = eq(8L),
			content = eq("新内容"),
			ownerEmpNo = eq("N01"),
			ownerName = eq("护士甲"),
			dueDate = anyOrNull(),
			sortOrder = eq(10),
			actor = any(),
			evidenceForms = anyOrNull(),
		)
		verify(taskSync).syncOpen(any(), any(), any(), anyOrNull(), anyOrNull(), any())
	}

	private fun clinicalItem(autoExec: Boolean, doneTaskCount: Int) =
		CareRuleJdbcRepository.ClinicalPlanItemRow(
			itemId = "ITEM1",
			planId = "PLAN1",
			cureNo = "C1",
			tplCode = "FALL_CARE",
			tplName = "跌倒护理",
			itemCode = "BED_RAIL",
			itemName = "床栏",
			freq = "q2h",
			itemStatus = 1,
			autoExec = autoExec,
			execType = "patrol",
			sourceRuleCode = "MANUAL_SELECT",
			sourceRecordId = null,
			startTime = Instant.parse("2026-10-16T08:00:00Z"),
			stopTime = null,
			doneTaskCount = doneTaskCount,
		)

	private fun activeCase(id: Long) = QcRiskCaseJdbcRepository.Row(
		id = id,
		caseNo = "RK202610160001",
		riskCode = "FALL",
		riskName = "跌倒",
		riskLevel = "HIGH",
		status = "ACTIVE",
		source = "MANUAL",
		cureNo = "C1",
		visitId = 9L,
		wardCode = "W1",
		deptCode = "D1",
		patientName = "张三",
		bedNo = "01",
		ownerEmpNo = "N01",
		ownerName = "护士甲",
		enrolledAt = Instant.parse("2026-10-16T08:00:00Z"),
		latestAssessRecordId = null,
		latestAssessAt = null,
		latestAssessSubmittedAt = null,
		clearedAt = null,
		clearReason = null,
		clearNote = null,
		remark = null,
		reopenCount = 0,
		lastReopenedAt = null,
		createTime = Instant.parse("2026-10-16T08:00:00Z"),
		updateTime = null,
	)

	private fun openMeasure(id: Long, caseId: Long) = QcRiskMeasureJdbcRepository.Row(
		id = id,
		caseId = caseId,
		content = "床栏",
		source = "CUSTOM",
		tplCode = null,
		itemCode = null,
		freq = null,
		ownerEmpNo = "N01",
		ownerName = "护士甲",
		dueDate = LocalDate.parse("2026-10-17"),
		status = WorkStatus.PENDING,
		doneNote = null,
		evidenceForms = null,
		doneAt = null,
		doneBy = null,
		doneName = null,
		sortOrder = 10,
		createTime = Instant.parse("2026-10-16T08:00:00Z"),
		updateTime = null,
	)
}
