package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem
import com.ljq.nursing.modules.qc.api.dto.AssignQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckItemRequest
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.FollowupQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanTargetRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckRecordRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckScoreRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistItemRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistRequest
import com.ljq.nursing.modules.qc.domain.QcCheckPlanStatus
import com.ljq.nursing.modules.qc.domain.QcCheckRecordStatus
import com.ljq.nursing.modules.notice.application.AppNoticeService
import com.ljq.nursing.modules.qc.application.check.QcCheckAccess
import com.ljq.nursing.modules.qc.application.check.QcCheckIssueService
import com.ljq.nursing.modules.qc.application.check.QcCheckPlanService
import com.ljq.nursing.modules.qc.application.check.QcCheckRecordService
import com.ljq.nursing.modules.qc.application.check.QcCheckVoMapper
import com.ljq.nursing.modules.qc.application.check.QcChecklistService
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcCheckServiceTest {

	@Mock
	lateinit var checklistRepo: QcChecklistJdbcRepository

	@Mock
	lateinit var planRepo: QcCheckPlanJdbcRepository

	@Mock
	lateinit var depts: DeptJdbcRepository

	@Mock
	lateinit var issueProgress: QcCheckIssueProgress

	@Mock
	lateinit var itemProgress: QcCheckItemProgress

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var notices: AppNoticeService

	lateinit var service: QcCheckService

	@BeforeEach
	fun setUp() {
		val mapper = ObjectMapper()
		val access = QcCheckAccess(planRepo, depts)
		val voMapper = QcCheckVoMapper(checklistRepo, planRepo, access, mapper)
		service = QcCheckService(
			QcChecklistService(checklistRepo, mapper),
			QcCheckPlanService(checklistRepo, planRepo, depts, access, voMapper, realtime, notices, mapper),
			QcCheckRecordService(checklistRepo, planRepo, access, mapper),
			QcCheckIssueService(checklistRepo, planRepo, access, voMapper, issueProgress, itemProgress, realtime, mapper),
		)
		whenever(planRepo.deleteIssuesNotIn(any(), any())).thenReturn(emptyList())
		whenever(planRepo.listIssues(any())).thenReturn(emptyList())
	}

	@Test
	fun `createChecklist rejects empty items`() {
		val ex = assertThrows(BizException::class.java) {
			service.createChecklist(
				admin(),
				SaveQcChecklistRequest(
					code = "CL_X",
					name = "测试",
					mode = "INSPECT",
					items = emptyList(),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createChecklist inserts header and items`() {
		whenever(checklistRepo.findByCode("CL_X")).thenReturn(null)
		whenever(
			checklistRepo.insert(any(), any(), any(), anyOrNull(), anyOrNull(), any(), any()),
		).thenReturn(3L)
		whenever(
			checklistRepo.insertItem(any(), any(), any(), any(), any(), anyOrNull(), any(), any()),
		).thenReturn(11L)

		val id = service.createChecklist(
			admin(),
			SaveQcChecklistRequest(
				code = "cl_x",
				name = "测试表",
				mode = "INSPECT",
				items = listOf(
					SaveQcChecklistItemRequest(content = "条目A", maxScore = 2, required = true, sortOrder = 10),
				),
			),
		)

		assertEquals(3L, id)
		verify(checklistRepo).insert(
			eq("CL_X"),
			eq("测试表"),
			eq("INSPECT"),
			anyOrNull(),
			anyOrNull(),
			eq(true),
			any(),
		)
		verify(checklistRepo).insertItem(
			eq(3L), eq("条目A"), eq("INSPECT"), eq(2), eq(true), anyOrNull(), eq(10), any(),
		)
	}

	@Test
	fun `createPlan requires enabled checklist with items`() {
		whenever(checklistRepo.findById(1L)).thenReturn(checklistRow(enabled = false))
		val ex = assertThrows(BizException::class.java) {
			service.createPlan(
				admin(),
				CreateQcCheckPlanRequest(
					checklistId = 1,
					title = "本周自查",
					plannedDate = "2026-10-15",
					targets = listOf(QcCheckPlanTargetRequest("W1", "N01", "护士长")),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createPlan rejects empty targets`() {
		whenever(checklistRepo.findById(1L)).thenReturn(checklistRow())
		whenever(checklistRepo.countItems(1L)).thenReturn(3)
		val ex = assertThrows(BizException::class.java) {
			service.createPlan(
				admin(),
				CreateQcCheckPlanRequest(
					checklistId = 1,
					title = "本周自查",
					plannedDate = "2026-10-15",
					targets = emptyList(),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createPlan rejects missing assignee`() {
		whenever(checklistRepo.findById(1L)).thenReturn(checklistRow())
		whenever(checklistRepo.countItems(1L)).thenReturn(3)
		val ex = assertThrows(BizException::class.java) {
			service.createPlan(
				admin(),
				CreateQcCheckPlanRequest(
					checklistId = 1,
					title = "本周自查",
					plannedDate = "2026-10-15",
					targets = listOf(QcCheckPlanTargetRequest("W1", "  ", "护士长")),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createPlan happy path single ward`() {
		stubEnabledWard("W1", parentDeptId = 10L, parentDeptCode = "D1")
		whenever(checklistRepo.findById(1L)).thenReturn(checklistRow())
		whenever(checklistRepo.countItems(1L)).thenReturn(3)
		whenever(planRepo.nextBatchNo(any())).thenReturn("CB202610150001")
		whenever(planRepo.nextPlanNo(any())).thenReturn("CP202610150001")
		whenever(
			planRepo.insert(
				any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any(),
				anyOrNull(), anyOrNull(), any(), anyOrNull(), any(),
			),
		).thenReturn(9L)

		val result = service.createPlan(
			admin(),
			CreateQcCheckPlanRequest(
				checklistId = 1,
				title = "本周自查",
				plannedDate = "2026-10-15",
				targets = listOf(QcCheckPlanTargetRequest("W1", "N01", "护士长")),
			),
		)
		assertEquals("CB202610150001", result.batchNo)
		assertEquals(listOf(9L), result.planIds)
		verify(planRepo).insert(
			eq("CP202610150001"),
			eq("CB202610150001"),
			eq(1L),
			eq("本周自查"),
			eq("W1"),
			eq("D1"),
			eq(LocalDate.of(2026, 10, 15)),
			eq("N01"),
			eq("护士长"),
			eq(QcCheckPlanStatus.PLANNED.code),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `createPlan expands multiple wards with same batchNo and rejects duplicate ward`() {
		stubEnabledWard("W1", parentDeptId = 10L, parentDeptCode = "D1")
		stubEnabledWard("W2", parentDeptId = 10L, parentDeptCode = "D1")
		whenever(checklistRepo.findById(1L)).thenReturn(checklistRow())
		whenever(checklistRepo.countItems(1L)).thenReturn(3)
		whenever(planRepo.nextBatchNo(any())).thenReturn("CB202610150002")
		whenever(planRepo.nextPlanNo(any()))
			.thenReturn("CP202610150001")
			.thenReturn("CP202610150002")
		whenever(
			planRepo.insert(
				any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any(),
				anyOrNull(), anyOrNull(), any(), anyOrNull(), any(),
			),
		).thenReturn(11L, 12L)

		val dup = assertThrows(BizException::class.java) {
			service.createPlan(
				admin(),
				CreateQcCheckPlanRequest(
					checklistId = 1,
					title = "全院卫生",
					plannedDate = "2026-10-15",
					targets = listOf(
						QcCheckPlanTargetRequest("W1", "N01", "甲"),
						QcCheckPlanTargetRequest("w1", "N02", "乙"),
					),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, dup.code)

		val result = service.createPlan(
			admin(),
			CreateQcCheckPlanRequest(
				checklistId = 1,
				title = "全院卫生",
				plannedDate = "2026-10-15",
				targets = listOf(
					QcCheckPlanTargetRequest("W1", "N01", "甲"),
					QcCheckPlanTargetRequest("W2", "N02", "乙"),
				),
			),
		)
		assertEquals("CB202610150002", result.batchNo)
		assertEquals(listOf(11L, 12L), result.planIds)
		verify(planRepo).insert(
			any(), eq("CB202610150002"), eq(1L), eq("全院卫生"), eq("W1"),
			eq("D1"), any(), eq("N01"), eq("甲"), any(), anyOrNull(), any(),
		)
		verify(planRepo).insert(
			any(), eq("CB202610150002"), eq(1L), eq("全院卫生"), eq("W2"),
			eq("D1"), any(), eq("N02"), eq("乙"), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `startPlan creates draft record and scores`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.PLANNED.code))
		whenever(checklistRepo.listItems(1L)).thenReturn(
			listOf(
				itemRow(11, "A", 10),
				itemRow(12, "B", 20),
			),
		)
		whenever(planRepo.insertRecord(any(), any(), any(), any())).thenReturn(77L)
		whenever(planRepo.insertScore(any(), any(), anyOrNull(), any())).thenReturn(1L, 2L)

		val result = service.startPlan(admin(), 5L, notifyAssignee = false)

		assertEquals(listOf(5L), result.startedPlanIds)
		verify(planRepo).insertRecord(eq(5L), eq(1L), eq(QcCheckRecordStatus.DRAFT.code), any())
		verify(planRepo).insertScore(eq(77L), eq(11L), anyOrNull(), any())
		verify(planRepo).insertScore(eq(77L), eq(12L), anyOrNull(), any())
		verify(planRepo).updateStatus(eq(5L), eq(QcCheckPlanStatus.IN_PROGRESS.code), any())
		verify(realtime).checkChanged(
			eq("W1"),
			eq("START"),
			eq(5L),
			eq("CP202610150001"),
			isNull(),
			anyOrNull(),
			anyOrNull(),
		)
		verify(notices, never()).notifyQcCheckStart(
			any(), any(), any(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `startPlan writes inbox notice when requested`() {
		whenever(planRepo.findById(5L)).thenReturn(
			planRow(status = QcCheckPlanStatus.PLANNED.code).copy(
				assigneeEmpNo = "N01",
				assigneeName = "甲",
			),
		)
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "A", 10)))
		whenever(planRepo.insertRecord(any(), any(), any(), any())).thenReturn(77L)
		whenever(planRepo.insertScore(any(), any(), anyOrNull(), any())).thenReturn(1L)

		service.startPlan(admin(), 5L, notifyAssignee = true)

		verify(notices).notifyQcCheckStart(
			eq(5L),
			eq("CP202610150001"),
			eq("本周自查"),
			eq("W1"),
			eq("N01"),
			any(),
		)
		verify(realtime).checkChanged(
			eq("W1"),
			eq("START"),
			eq(5L),
			eq("CP202610150001"),
			isNull(),
			eq("N01"),
			anyOrNull(),
		)
	}

	@Test
	fun `startBatch starts all planned plans in group`() {
		val p1 = planRow(status = QcCheckPlanStatus.PLANNED.code).copy(id = 11L, wardCode = "W1", assigneeEmpNo = "N01")
		val p2 = planRow(status = QcCheckPlanStatus.PLANNED.code).copy(id = 12L, wardCode = "W2", assigneeEmpNo = "N02")
		val p3 = planRow(status = QcCheckPlanStatus.IN_PROGRESS.code).copy(id = 13L, wardCode = "W3")
		whenever(planRepo.listByBatchNo("CB202610150001")).thenReturn(listOf(p1, p2, p3))
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "A", 10)))
		whenever(planRepo.insertRecord(any(), any(), any(), any())).thenReturn(100L, 101L)
		whenever(planRepo.insertScore(any(), any(), anyOrNull(), any())).thenReturn(1L)

		val result = service.startBatch(admin(), "CB202610150001", notifyAssignee = false)

		assertEquals(listOf(11L, 12L), result.startedPlanIds)
		assertEquals(listOf(13L), result.skippedPlanIds)
		verify(planRepo).updateStatus(eq(11L), eq(QcCheckPlanStatus.IN_PROGRESS.code), any())
		verify(planRepo).updateStatus(eq(12L), eq(QcCheckPlanStatus.IN_PROGRESS.code), any())
		verify(planRepo, never()).updateStatus(eq(13L), any(), any())
		verify(realtime).checkChanged(
			eq("W1"),
			eq("START"),
			eq(11L),
			anyOrNull(),
			isNull(),
			eq("N01"),
			anyOrNull(),
		)
		verify(realtime).checkChanged(
			eq("W2"),
			eq("START"),
			eq(12L),
			anyOrNull(),
			isNull(),
			eq("N02"),
			anyOrNull(),
		)
	}

	@Test
	fun `startBatch rejects when no planned plans`() {
		whenever(planRepo.listByBatchNo("CB202610150001")).thenReturn(
			listOf(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code)),
		)
		val ex = assertThrows(BizException::class.java) {
			service.startBatch(admin(), "CB202610150001", notifyAssignee = false)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `submitRecord requires required scores`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "必填项", 10, maxScore = 2)))
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(QcCheckPlanJdbcRepository.ScoreRow(1, 77, 11, null, 0, null)),
		)

		val ex = assertThrows(BizException::class.java) {
			service.submitRecord(
				admin(),
				5L,
				SaveQcCheckRecordRequest(scores = emptyList(), issues = emptyList()),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(planRepo, never()).submitRecord(any(), anyOrNull(), any(), any(), any(), any(), any())
	}

	@Test
	fun `submitRecord always enters IMPROVING even without issues`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "必填项", 10, maxScore = 2)))
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(QcCheckPlanJdbcRepository.ScoreRow(1, 77, 11, "PASS", 2, null)),
		)
		whenever(planRepo.listIssues(77L)).thenReturn(emptyList())
		whenever(planRepo.deleteIssuesNotIn(eq(77L), any())).thenReturn(emptyList())

		service.submitRecord(
			admin(),
			5L,
			SaveQcCheckRecordRequest(
				summary = "总体良好",
				scores = listOf(SaveQcCheckScoreRequest(itemId = 11, result = "PASS")),
				issues = emptyList(),
			),
		)

		verify(planRepo).updateScore(eq(77L), eq(11L), eq("PASS"), eq(2), anyOrNull(), anyOrNull(), any())
		verify(planRepo).submitRecord(
			eq(77L),
			eq("总体良好"),
			eq(2),
			eq(2),
			eq("Admin"),
			eq("超管"),
			any(),
		)
		verify(planRepo).updateStatus(eq(5L), eq(QcCheckPlanStatus.IMPROVING.code), any())
	}

	@Test
	fun `submitRecord ignores client issues and clears draft issues`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "必填项", 10, maxScore = 2)))
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(QcCheckPlanJdbcRepository.ScoreRow(1, 77, 11, "PASS", 2, null)),
		)
		whenever(planRepo.listIssues(77L)).thenReturn(emptyList())
		whenever(planRepo.deleteIssuesNotIn(eq(77L), any())).thenReturn(listOf(99L))

		service.submitRecord(
			admin(),
			5L,
			SaveQcCheckRecordRequest(
				scores = listOf(SaveQcCheckScoreRequest(itemId = 11, result = "PASS")),
				issues = listOf(
					SaveQcCheckIssueRequest(
						description = "不应在执行中落库",
						severity = "MAJOR",
						ownerEmpNo = "N01",
						ownerName = "护士",
					),
				),
			),
		)

		verify(planRepo).deleteIssuesNotIn(eq(77L), eq(emptyList()))
		verify(planRepo, never()).insertIssue(
			any(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
		verify(planRepo).updateStatus(eq(5L), eq(QcCheckPlanStatus.IMPROVING.code), any())
	}

	@Test
	fun `saveScoreEvidence persists via itemProgress`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		val score = QcCheckPlanJdbcRepository.ScoreRow(9, 77, 11, null, 0, null, null)
		whenever(planRepo.findScoreById(9L)).thenReturn(score)
		whenever(planRepo.findRecordById(77L)).thenReturn(recordRow())
		whenever(checklistRepo.findItemById(11L)).thenReturn(itemRow(11, "检查项", 10, itemRole = "INSPECT"))

		val evidence = mapOf(
			"record" to mapOf("sheetCode" to "QC_ADVERSE_EVIDENCE", "status" to 1),
			"details" to mapOf(
				"NOTE" to mapOf("value" to "现场已核对", "text" to "现场已核对"),
			),
		)
		service.saveScoreEvidence(
			admin(),
			5L,
			9L,
			CompleteQcCheckItemRequest(evidenceKey = "1", evidenceData = evidence),
		)

		verify(itemProgress).submitEvidence(
			eq(score),
			eq("1"),
			org.mockito.kotlin.check { raw ->
				requireNotNull(raw)
				assert(raw.contains("现场已核对"))
			},
			any(),
		)
	}

	@Test
	fun `saveScoreEvidence rejects SELF item`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findScoreById(9L)).thenReturn(
			QcCheckPlanJdbcRepository.ScoreRow(9, 77, 12, null, 0, null, null),
		)
		whenever(planRepo.findRecordById(77L)).thenReturn(recordRow())
		whenever(checklistRepo.findItemById(12L)).thenReturn(itemRow(12, "自查项", 20, itemRole = "SELF"))

		val ex = assertThrows(BizException::class.java) {
			service.saveScoreEvidence(
				admin(),
				5L,
				9L,
				CompleteQcCheckItemRequest(evidenceKey = "1", evidenceData = mapOf("details" to emptyMap<String, Any>())),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(itemProgress, never()).submitEvidence(any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveScoreEvidence rejects when plan not in progress`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.PLANNED.code))
		val ex = assertThrows(BizException::class.java) {
			service.saveScoreEvidence(
				admin(),
				5L,
				9L,
				CompleteQcCheckItemRequest(evidenceKey = "1", evidenceData = mapOf("details" to emptyMap<String, Any>())),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(itemProgress, never()).submitEvidence(any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveScoreEvidence rejects score from other plan`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findScoreById(9L)).thenReturn(
			QcCheckPlanJdbcRepository.ScoreRow(9, 77, 11, null, 0, null, null),
		)
		whenever(planRepo.findRecordById(77L)).thenReturn(recordRow().copy(planId = 99L))

		val ex = assertThrows(BizException::class.java) {
			service.saveScoreEvidence(
				admin(),
				5L,
				9L,
				CompleteQcCheckItemRequest(evidenceKey = "1", evidenceData = mapOf("details" to emptyMap<String, Any>())),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(itemProgress, never()).submitEvidence(any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveScoreEvidence rejects when record already submitted`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findScoreById(9L)).thenReturn(
			QcCheckPlanJdbcRepository.ScoreRow(9, 77, 11, null, 0, null, null),
		)
		whenever(planRepo.findRecordById(77L)).thenReturn(
			recordRow().copy(status = QcCheckRecordStatus.SUBMITTED.code),
		)

		val ex = assertThrows(BizException::class.java) {
			service.saveScoreEvidence(
				admin(),
				5L,
				9L,
				CompleteQcCheckItemRequest(evidenceKey = "1", evidenceData = mapOf("details" to emptyMap<String, Any>())),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(itemProgress, never()).submitEvidence(any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveRecord clears draft issues and ignores client issues`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "必填项", 10, maxScore = 2)))
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(QcCheckPlanJdbcRepository.ScoreRow(1, 77, 11, "PASS", 2, null, null)),
		)
		whenever(planRepo.deleteIssuesNotIn(eq(77L), any())).thenReturn(listOf(88L))

		service.saveRecord(
			admin(),
			5L,
			SaveQcCheckRecordRequest(
				scores = listOf(SaveQcCheckScoreRequest(itemId = 11, result = "PASS")),
				issues = listOf(
					SaveQcCheckIssueRequest(
						id = 88L,
						description = "执行中不应保留",
						severity = "MAJOR",
						ownerEmpNo = "N01",
						ownerName = "护士",
					),
				),
			),
		)

		verify(planRepo).deleteIssuesNotIn(eq(77L), eq(emptyList()))
		verify(planRepo, never()).insertIssue(
			any(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
		verify(planRepo, never()).updateIssue(
			any(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
	}

	@Test
	fun `saveRecord accepts nested evidenceDataByKey without type error`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "必填项", 10, maxScore = 2)))
		val formsJson =
			"""[{"key":"1","name":"现场证据","config":{"code":"QC_ADVERSE_EVIDENCE","name":"整改完成证据","enabled":1,"items":[{"code":"NOTE","caption":"完成说明","controlType":"Memo","sortOrder":10,"extProperties":{"Required":1}}]},"data":null}]"""
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(QcCheckPlanJdbcRepository.ScoreRow(1, 77, 11, null, 0, null, formsJson)),
		)

		service.saveRecord(
			admin(),
			5L,
			SaveQcCheckRecordRequest(
				scores = listOf(
					SaveQcCheckScoreRequest(
						itemId = 11,
						result = null,
						evidenceDataByKey = mapOf(
							"1" to mapOf(
								"record" to mapOf("sheetCode" to "QC_ADVERSE_EVIDENCE", "status" to 1),
								"details" to mapOf(
									"NOTE" to mapOf("value" to "已核对", "text" to "已核对"),
								),
							),
						),
					),
				),
			),
		)

		verify(planRepo).updateScore(
			eq(77L),
			eq(11L),
			eq(null),
			eq(0),
			anyOrNull(),
			org.mockito.kotlin.check { raw ->
				requireNotNull(raw)
				assert(raw.contains("已核对"))
				assert(raw.contains("\"status\":2") || raw.contains("\"status\": 2"))
			},
			any(),
		)
		verify(planRepo).updateRecordDraft(eq(77L), anyOrNull(), any(), any(), any())
	}

	@Test
	fun `submitRecord requires score for required SELF items`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IN_PROGRESS.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(
			listOf(itemRow(11, "自查项", 10, maxScore = 1, itemRole = "SELF")),
		)
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(QcCheckPlanJdbcRepository.ScoreRow(1, 77, 11, null, 0, null, null)),
		)

		val ex = assertThrows(BizException::class.java) {
			service.submitRecord(
				admin(),
				5L,
				SaveQcCheckRecordRequest(
					scores = listOf(SaveQcCheckScoreRequest(itemId = 11, result = null)),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(planRepo, never()).submitRecord(any(), anyOrNull(), any(), any(), any(), any(), any())
	}

	@Test
	fun `closePlan allows empty issues`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(planRepo.countOpenByRecord(77L)).thenReturn(0)
		whenever(planRepo.countMissingFollowupByRecord(77L)).thenReturn(0)
		whenever(planRepo.listIssues(77L)).thenReturn(emptyList())

		service.closePlan(admin(), 5L)

		verify(planRepo).updateStatus(eq(5L), eq(QcCheckPlanStatus.CLOSED.code), any())
	}

	@Test
	fun `createIssue in IMPROVING inserts and syncs when owner set`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(checklistRepo.listItems(1L)).thenReturn(listOf(itemRow(11, "必填项", 10, maxScore = 2)))
		whenever(
			planRepo.insertIssue(
				any(), anyOrNull(), anyOrNull(), any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), any(),
			),
		).thenReturn(88L)
		val openIssue = issueRow(id = 88L, ownerEmpNo = "N01", ownerName = "护士")
		whenever(planRepo.findIssueById(88L)).thenReturn(openIssue)

		val id = service.createIssue(
			admin(),
			5L,
			SaveQcCheckIssueRequest(
				description = "手卫生依从不足",
				severity = "MAJOR",
				ownerEmpNo = "N01",
				ownerName = "护士",
				itemId = 11,
			),
		)

		assertEquals(88L, id)
	}

	@Test
	fun `closePlan rejects open issues`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(planRepo.countOpenByRecord(77L)).thenReturn(1)

		val ex = assertThrows(BizException::class.java) {
			service.closePlan(admin(), 5L)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `closePlan rejects missing followup`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(planRepo.countOpenByRecord(77L)).thenReturn(0)
		whenever(planRepo.countMissingFollowupByRecord(77L)).thenReturn(1)

		val ex = assertThrows(BizException::class.java) {
			service.closePlan(admin(), 5L)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals(true, ex.message?.contains("有效") == true)
	}

	@Test
	fun `ineffective followup reopens issue`() {
		val done = issueRow(id = 88L, ownerEmpNo = "N01", ownerName = "护士")
			.copy(status = WorkStatus.DONE)
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(planRepo.findIssueById(88L)).thenReturn(done)

		service.followupIssue(
			admin(),
			5L,
			88L,
			FollowupQcCheckIssueRequest(result = "INEFFECTIVE", note = "证据看不清"),
		)

		verify(planRepo).saveIssueFollowup(eq(88L), eq("INEFFECTIVE"), eq("证据看不清"), any())
		verify(planRepo).reopenIssue(eq(88L), any())
	}

	@Test
	fun `completeMyIssue marks done`() {
		val open = issueRow(id = 88L, ownerEmpNo = "N01", ownerName = "护士")
		whenever(planRepo.findIssueById(88L)).thenReturn(open).thenReturn(
			open.copy(status = WorkStatus.DONE),
		)
		whenever(planRepo.findRecordById(77L)).thenReturn(recordRow())
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))

		service.completeMyIssue(nurse("W1"), 88L, CompleteQcCheckIssueRequest(doneNote = "已培训"))

		verify(issueProgress).submitEvidence(eq(open), anyOrNull(), anyOrNull(), any(), eq("已培训"))
	}

	@Test
	fun `assignIssue syncs when IMPROVING`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(status = QcCheckPlanStatus.IMPROVING.code))
		whenever(planRepo.findRecordByPlanId(5L)).thenReturn(recordRow())
		whenever(planRepo.findIssueById(88L)).thenReturn(issueRow(id = 88L))
		val assigned = issueRow(id = 88L, ownerEmpNo = "N01", ownerName = "护士")
		whenever(planRepo.findIssueById(88L))
			.thenReturn(issueRow(id = 88L))
			.thenReturn(assigned)

		service.assignIssue(
			admin(),
			5L,
			88L,
			AssignQcCheckIssueRequest(ownerEmpNo = "N01", ownerName = "护士", dueDate = "2026-10-22"),
		)

		verify(planRepo).assignIssue(
			eq(88L), eq("N01"), eq("护士"), eq(LocalDate.of(2026, 10, 22)),
			anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `listMyOpenIssues maps owner todos`() {
		whenever(planRepo.listOpenByOwner("N01")).thenReturn(
			listOf(
				QcCheckPlanJdbcRepository.IssueTodoRow(
					issue = issueRow(id = 88L, ownerEmpNo = "N01", ownerName = "护士"),
					planId = 5L,
					planNo = "CP1",
					planTitle = "手卫生",
					planStatus = QcCheckPlanStatus.IMPROVING.code,
					wardCode = "W1",
				),
			),
		)

		val rows = service.listMyOpenIssues(nurse("W1"))
		assertEquals(1, rows.size)
		assertEquals(88L, rows[0].id)
		assertEquals("手卫生", rows[0].planTitle)
		assertEquals("W1", rows[0].wardCode)
	}

	@Test
	fun `getMyIssue returns detail for owner`() {
		whenever(planRepo.findIssueById(88L)).thenReturn(
			issueRow(id = 88L, ownerEmpNo = "N01", ownerName = "护士"),
		)
		whenever(planRepo.findRecordById(77L)).thenReturn(
			recordRow().copy(scoreGot = 8, scoreMax = 10, status = QcCheckRecordStatus.SUBMITTED.code),
		)
		whenever(planRepo.findById(5L)).thenReturn(
			planRow(status = QcCheckPlanStatus.CLOSED.code, wardCode = "W1"),
		)
		whenever(checklistRepo.listItems(1L)).thenReturn(
			listOf(itemRow(11L, "必填项", 1, maxScore = 10)),
		)
		whenever(planRepo.listScores(77L)).thenReturn(
			listOf(
				QcCheckPlanJdbcRepository.ScoreRow(
					id = 1L,
					recordId = 77L,
					itemId = 11L,
					result = "PASS",
					score = 8,
					remark = null,
					evidenceForms = null,
				),
			),
		)
		whenever(planRepo.listIssues(77L)).thenReturn(emptyList())
		whenever(depts.findByCode("W1")).thenReturn(null)

		val detail = service.getMyIssue(nurse("W1"), 88L)
		assertEquals(88L, detail.id)
		assertEquals("本周自查", detail.planTitle)
		assertEquals(8, detail.scoreGot)
		assertEquals(10, detail.scoreMax)
		assertEquals(1, detail.scores.size)
		assertEquals("必填项", detail.scores[0].itemContent)
	}

	@Test
	fun `getMyIssue forbidden for non-owner`() {
		whenever(planRepo.findIssueById(88L)).thenReturn(
			issueRow(id = 88L, ownerEmpNo = "N99", ownerName = "他人"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.getMyIssue(nurse("W1"), 88L)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `listPlans respects ward scope`() {
		whenever(
			planRepo.list(anyOrNull(), any(), any(), eq(false)),
		).thenReturn(emptyList())

		val rows = service.listPlans(nurse("W1"), null)
		assertEquals(0, rows.size)
		verify(planRepo).list(anyOrNull(), eq(listOf("W1")), eq(emptyList()), eq(false))
	}

	@Test
	fun `getPlan forbidden outside scope`() {
		whenever(planRepo.findById(5L)).thenReturn(planRow(wardCode = "W2"))
		val ex = assertThrows(BizException::class.java) {
			service.getPlan(nurse("W1"), 5L)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `cancelPlan marks cancelled`() {
		whenever(planRepo.findById(5L)).thenReturn(
			planRow(status = QcCheckPlanStatus.IN_PROGRESS.code, wardCode = "W1"),
		)

		service.cancelPlan(admin(), 5L)

		verify(planRepo).updateStatus(eq(5L), eq(QcCheckPlanStatus.CANCELLED.code), any())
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

	private fun nurse(ward: String) = LoginUser(
		id = 2,
		empNo = "N01",
		name = "护士长",
		reserved = false,
		roles = listOf("HEAD_NURSE"),
		permissions = listOf("qc:check:view"),
		dataScope = DataScope(all = false, wards = listOf(ward), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "病区",
	)

	private fun checklistRow(enabled: Boolean = true) = QcChecklistJdbcRepository.ChecklistRow(
		id = 1,
		code = "CL_WARD_WEEK",
		name = "周自查",
		mode = "INSPECT",
		standardRef = null,
		description = null,
		enabled = enabled,
		createTime = null,
		updateTime = null,
	)

	private fun itemRow(
		id: Long,
		content: String,
		sortOrder: Int,
		maxScore: Int = 1,
		itemRole: String = "INSPECT",
	) = QcChecklistJdbcRepository.ItemRow(
		id = id,
		checklistId = 1,
		content = content,
		itemRole = itemRole,
		maxScore = maxScore,
		required = true,
		evidenceReqs = null,
		sortOrder = sortOrder,
	)

	private fun stubEnabledWard(code: String, parentDeptId: Long, parentDeptCode: String) {
		whenever(depts.findByCode(code)).thenReturn(
			DeptJdbcRepository.DeptRow(
				id = code.hashCode().toLong().and(0x7fff),
				code = code,
				hisCode = null,
				name = "病区$code",
				type = "WARD",
				parentId = parentDeptId,
				enabled = 1,
				sortOrder = 0,
				remark = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
		whenever(depts.findById(parentDeptId)).thenReturn(
			DeptJdbcRepository.DeptRow(
				id = parentDeptId,
				code = parentDeptCode,
				hisCode = null,
				name = "科室$parentDeptCode",
				type = "DEPT",
				parentId = null,
				enabled = 1,
				sortOrder = 0,
				remark = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
	}

	private fun planRow(
		status: String = QcCheckPlanStatus.PLANNED.code,
		wardCode: String? = "W1",
	) = QcCheckPlanJdbcRepository.PlanRow(
		id = 5L,
		planNo = "CP202610150001",
		batchNo = "CB202610150001",
		checklistId = 1,
		title = "本周自查",
		wardCode = wardCode,
		deptCode = null,
		plannedDate = LocalDate.of(2026, 10, 15),
		assigneeEmpNo = null,
		assigneeName = null,
		status = status,
		remark = null,
		createTime = null,
		updateTime = null,
	)

	private fun recordRow() = QcCheckPlanJdbcRepository.RecordRow(
		id = 77,
		planId = 5,
		checklistId = 1,
		status = QcCheckRecordStatus.DRAFT.code,
		scoreGot = 0,
		scoreMax = 0,
		summary = null,
		checkerEmpNo = null,
		checkerName = null,
		checkedAt = null,
	)

	private fun issueRow(
		id: Long = 88L,
		ownerEmpNo: String? = null,
		ownerName: String? = null,
	) = QcCheckPlanJdbcRepository.IssueRow(
		id = id,
		recordId = 77,
		itemId = 11,
		itemContent = "必填项",
		description = "手卫生依从不足",
		severity = "MAJOR",
		ownerEmpNo = ownerEmpNo,
		ownerName = ownerName,
		dueDate = LocalDate.of(2026, 10, 20),
		cureNo = null,
		status = WorkStatus.PENDING,
		doneNote = null,
		doneAt = null,
	)
}
