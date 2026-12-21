package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.modules.qc.infra.check.QcCheckIssueRepository
import com.ljq.nursing.modules.qc.infra.check.QcCheckPlanReader
import com.ljq.nursing.modules.qc.infra.check.QcCheckScoreRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.Mockito.reset
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcBatchJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate

	@Test
	fun `empty id collections do not execute SQL`() {
		QcChecklistJdbcRepository(jdbc).findByIds(emptyList())
		QcChecklistJdbcRepository(jdbc).countItemsByChecklistIds(emptyList())
		QcChecklistJdbcRepository(jdbc).listItemsByChecklistIds(emptyList())
		QcCheckPlanReader(jdbc).findRecordsByPlanIds(emptyList())
		QcCheckScoreRepository(jdbc).listScoresByRecordIds(emptyList())
		QcCheckIssueRepository(jdbc, QcCheckScoreRepository(jdbc)).listIssuesByRecordIds(emptyList())

		verifyNoInteractions(jdbc)
	}

	@Test
	fun `checklist batch methods bind distinct ids and use IN predicates`() {
		val repo = QcChecklistJdbcRepository(jdbc)
		assertTrue(repo.findByIds(listOf(10L, 20L, 10L)).isEmpty())
		var sql = verifyQuery()
		assertTrue(sql.contains("FROM lmn_qc_checklist"))
		assertTrue(sql.contains("id IN (?,?)"))
		assertTrue(sql.contains("ORDER BY id ASC"))

		reset(jdbc)
		assertEquals(emptyMap<Long, Int>(), repo.countItemsByChecklistIds(listOf(10L, 20L, 10L)))
		sql = verifyQuery()
		assertTrue(sql.contains("COUNT(1) AS item_count"))
		assertTrue(sql.contains("checklist_id IN (?,?)"))
		assertTrue(sql.contains("GROUP BY checklist_id"))

		reset(jdbc)
		assertTrue(repo.listItemsByChecklistIds(listOf(10L, 20L, 10L)).isEmpty())
		sql = verifyQuery()
		assertTrue(sql.contains("FROM lmn_qc_checklist_item"))
		assertTrue(sql.contains("checklist_id IN (?,?)"))
		assertTrue(sql.contains("ORDER BY checklist_id ASC, sort_order ASC, id ASC"))
	}

	@Test
	fun `record batch query binds plan ids and orders by plan`() {
		assertTrue(QcCheckPlanReader(jdbc).findRecordsByPlanIds(listOf(1L, 2L, 1L)).isEmpty())

		val sql = verifyQuery(1L, 2L)
		assertTrue(sql.contains("FROM lmn_qc_check_record"))
		assertTrue(sql.contains("plan_id IN (?,?)"))
		assertTrue(sql.contains("ORDER BY plan_id ASC"))
	}

	@Test
	fun `score batch query binds record ids and orders score keys`() {
		assertTrue(QcCheckScoreRepository(jdbc).listScoresByRecordIds(listOf(100L, 200L, 100L)).isEmpty())

		val sql = verifyQuery(100L, 200L)
		assertTrue(sql.contains("FROM lmn_qc_check_score"))
		assertTrue(sql.contains("record_id IN (?,?)"))
		assertTrue(sql.contains("ORDER BY record_id ASC, item_id ASC"))
	}

	@Test
	fun `issue batch query binds record ids and orders issue keys`() {
		val repo = QcCheckIssueRepository(jdbc, QcCheckScoreRepository(jdbc))
		assertTrue(repo.listIssuesByRecordIds(listOf(100L, 200L, 100L)).isEmpty())

		val sql = verifyQuery(100L, 200L)
		assertTrue(sql.contains("FROM lmn_qc_check_issue"))
		assertTrue(sql.contains("record_id IN (?,?)"))
		assertTrue(sql.contains("ORDER BY record_id ASC, id ASC"))
	}

	private fun verifyQuery(first: Long = 10L, second: Long = 20L): String {
		val sql = org.mockito.kotlin.argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any<RowMapper<*>>(), eq(first), eq(second))
		return sql.firstValue
	}
}
