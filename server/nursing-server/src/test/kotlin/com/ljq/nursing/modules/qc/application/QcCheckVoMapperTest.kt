package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanVo
import com.ljq.nursing.modules.qc.application.check.QcCheckAccess
import com.ljq.nursing.modules.qc.application.check.QcCheckVoMapper
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcCheckVoMapperTest {

	@Mock lateinit var checklistRepo: QcChecklistJdbcRepository
	@Mock lateinit var planRepo: QcCheckPlanJdbcRepository
	@Mock lateinit var access: QcCheckAccess
	private lateinit var mapper: QcCheckVoMapper

	@Test
	fun `plan list loads distinct checklists once without record queries`() {
		mapper = QcCheckVoMapper(checklistRepo, planRepo, access, ObjectMapper())
		whenever(checklistRepo.findByIds(listOf(10L, 20L))).thenReturn(
			listOf(checklist(10, "C10"), checklist(20, "C20")),
		)

		val result = mapper.toPlanVos(
			listOf(plan(1, 10), plan(2, 20), plan(3, 10)),
			mutableMapOf(),
			includeRecord = false,
		)

		assertEquals(listOf("C10", "C20", "C10"), result.map { it.checklistCode })
		assertTrue(result.all { it.record == null })
		verify(checklistRepo, times(1)).findByIds(listOf(10L, 20L))
		verify(checklistRepo, never()).findById(any())
		verify(checklistRepo, never()).listItems(any())
		verify(checklistRepo, never()).listItemsByChecklistIds(any())
		verify(planRepo, never()).findRecordByPlanId(any())
		verify(planRepo, never()).findRecordsByPlanIds(any())
		verify(planRepo, never()).listScores(any())
		verify(planRepo, never()).listIssues(any())
	}

	@Test
	fun `record details load items scores and issues once for all records`() {
		mapper = QcCheckVoMapper(checklistRepo, planRepo, access, ObjectMapper())
		val rows = listOf(plan(1, 10), plan(2, 20), plan(3, 30))
		val record100 = record(100, 1, 10, scoreGot = 2, scoreMax = 3)
		val record200 = record(200, 2, 99, scoreGot = 0, scoreMax = 0)
		whenever(checklistRepo.findByIds(listOf(10L, 20L, 30L))).thenReturn(
			listOf(checklist(10, "C10"), checklist(20, "C20")),
		)
		whenever(planRepo.findRecordsByPlanIds(listOf(1L, 2L, 3L))).thenReturn(listOf(record100, record200))
		whenever(checklistRepo.listItemsByChecklistIds(listOf(10L, 99L))).thenReturn(
			listOf(
				item(1, 10, "后排序", sortOrder = 20, maxScore = 2),
				item(2, 10, "先排序", sortOrder = 10, maxScore = 1),
			),
		)
		whenever(planRepo.listScoresByRecordIds(listOf(100L, 200L))).thenReturn(
			listOf(
				score(1000, 100, 1, score = 1),
				score(2000, 200, 2, score = 0),
				score(1001, 100, 2, score = 1),
				score(1002, 100, 99, score = 0),
			),
		)
		whenever(planRepo.listIssuesByRecordIds(listOf(100L, 200L))).thenReturn(
			listOf(issue(500, 100, 1, "第一条问题")),
		)

		val result = mapper.toPlanVos(rows, mutableMapOf(), includeRecord = true)

		assertEquals(3, result.size)
		assertNull(result[2].checklistCode)
		assertNull(result[2].record)
		val firstRecord = result[0].record!!
		assertEquals(66.6, firstRecord.passRate)
		assertEquals(listOf(99L, 2L, 1L), firstRecord.scores.map { it.itemId })
		assertEquals(listOf("", "先排序", "后排序"), firstRecord.scores.map { it.itemContent })
		val missingItem = firstRecord.scores.first()
		assertEquals("INSPECT", missingItem.itemRole)
		assertEquals(0, missingItem.maxScore)
		assertFalse(missingItem.required)
		assertEquals(0, missingItem.sortOrder)
		assertEquals(listOf("第一条问题"), firstRecord.issues.map { it.description })
		assertNull(result[1].record?.passRate)
		verify(checklistRepo, times(1)).findByIds(any())
		verify(planRepo, times(1)).findRecordsByPlanIds(any())
		verify(checklistRepo, times(1)).listItemsByChecklistIds(listOf(10L, 99L))
		verify(planRepo, times(1)).listScoresByRecordIds(listOf(100L, 200L))
		verify(planRepo, times(1)).listIssuesByRecordIds(listOf(100L, 200L))
		verify(checklistRepo, never()).listItems(any())
		verify(planRepo, never()).listScores(any())
		verify(planRepo, never()).listIssues(any())
	}

	@Test
	fun `empty plan list does not access repositories`() {
		mapper = QcCheckVoMapper(checklistRepo, planRepo, access, ObjectMapper())

		assertEquals(emptyList<QcCheckPlanVo>(), mapper.toPlanVos(emptyList(), mutableMapOf(), true))

		verifyNoInteractions(checklistRepo, planRepo)
	}

	private fun plan(id: Long, checklistId: Long) = QcCheckPlanJdbcRepository.PlanRow(
		id = id, planNo = "P$id", batchNo = null, checklistId = checklistId, title = "计划$id",
		wardCode = null, deptCode = null, plannedDate = LocalDate.of(2026, 11, 1),
		assigneeEmpNo = null, assigneeName = null, status = "PLANNED", remark = null,
		createTime = null, updateTime = null,
	)

	private fun record(id: Long, planId: Long, checklistId: Long, scoreGot: Int, scoreMax: Int) =
		QcCheckPlanJdbcRepository.RecordRow(
			id = id, planId = planId, checklistId = checklistId, status = "SUBMITTED",
			scoreGot = scoreGot, scoreMax = scoreMax, summary = null, checkerEmpNo = "N1",
			checkerName = "护士", checkedAt = null,
		)

	private fun checklist(id: Long, code: String) = QcChecklistJdbcRepository.ChecklistRow(
		id = id, code = code, name = code, mode = "INSPECT", standardRef = null,
		description = null, enabled = true, createTime = null, updateTime = null,
	)

	private fun item(id: Long, checklistId: Long, content: String, sortOrder: Int, maxScore: Int) =
		QcChecklistJdbcRepository.ItemRow(
			id = id, checklistId = checklistId, content = content, itemRole = "INSPECT",
			maxScore = maxScore, required = true, evidenceReqs = null, sortOrder = sortOrder,
		)

	private fun score(id: Long, recordId: Long, itemId: Long, score: Int) =
		QcCheckPlanJdbcRepository.ScoreRow(
			id = id, recordId = recordId, itemId = itemId, result = "PASS", score = score,
			remark = null, evidenceForms = null,
		)

	private fun issue(id: Long, recordId: Long, itemId: Long, description: String) =
		QcCheckPlanJdbcRepository.IssueRow(
			id = id, recordId = recordId, itemId = itemId, itemContent = "条目", description = description,
			severity = "MAJOR", ownerEmpNo = "N1", ownerName = "护士", dueDate = null, cureNo = null,
			evidenceForms = null, status = -1, doneNote = null, doneAt = null,
		)
}
