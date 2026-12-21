package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.qc.application.check.QcChecklistService
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcChecklistServiceTest {

	@Mock lateinit var checklistRepo: QcChecklistJdbcRepository
	private lateinit var service: QcChecklistService

	@Test
	fun `list aggregates item counts once and defaults missing groups to zero`() {
		service = QcChecklistService(checklistRepo, ObjectMapper())
		whenever(checklistRepo.list(true)).thenReturn(listOf(checklist(1, "C1"), checklist(2, "C2")))
		whenever(checklistRepo.countItemsByChecklistIds(any())).thenReturn(mapOf(1L to 3))

		val result = service.listChecklists(true)

		assertEquals(listOf(3, 0), result.map { it.itemCount })
		assertTrue(result.all { it.items == null })
		verify(checklistRepo, times(1)).countItemsByChecklistIds(check { assertEquals(listOf(1L, 2L), it) })
		verify(checklistRepo, never()).countItems(any())
	}

	@Test
	fun `empty list does not execute count query`() {
		service = QcChecklistService(checklistRepo, ObjectMapper())
		whenever(checklistRepo.list(null)).thenReturn(emptyList())

		assertEquals(emptyList<Any>(), service.listChecklists(null))

		verify(checklistRepo, never()).countItemsByChecklistIds(any())
		verify(checklistRepo, never()).countItems(any())
	}

	@Test
	fun `detail uses already loaded items without count query`() {
		service = QcChecklistService(checklistRepo, ObjectMapper())
		whenever(checklistRepo.findById(1L)).thenReturn(checklist(1, "C1"))
		whenever(checklistRepo.listItems(1L)).thenReturn(
			listOf(
				item(11, 1, "第一条"),
				item(12, 1, "第二条"),
			),
		)

		val result = service.getChecklist(1L)

		assertEquals(2, result.itemCount)
		assertEquals(listOf("第一条", "第二条"), result.items?.map { it.content })
		verify(checklistRepo, times(1)).listItems(1L)
		verify(checklistRepo, never()).countItems(any())
		verify(checklistRepo, never()).countItemsByChecklistIds(any())
	}

	private fun checklist(id: Long, code: String) = QcChecklistJdbcRepository.ChecklistRow(
		id = id, code = code, name = code, mode = "INSPECT", standardRef = null,
		description = null, enabled = true, createTime = null, updateTime = null,
	)

	private fun item(id: Long, checklistId: Long, content: String) = QcChecklistJdbcRepository.ItemRow(
		id = id, checklistId = checklistId, content = content, itemRole = "INSPECT",
		maxScore = 1, required = true, evidenceReqs = null, sortOrder = id.toInt(),
	)
}
