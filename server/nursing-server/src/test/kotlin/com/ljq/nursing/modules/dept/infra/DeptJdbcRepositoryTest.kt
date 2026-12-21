package com.ljq.nursing.modules.dept.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.jdbc.BadSqlGrammarException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeptJdbcRepositoryTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	@Test
	fun `countBusinessRefs tolerates only explicit missing table SQLState`() {
		val sql = "SELECT COUNT(1) FROM lmn_visit WHERE ward_code IN (?, ?)"
		val missingTable = BadSqlGrammarException(
			"count business refs",
			sql,
			SQLException("Table 'nursing.lmn_visit' doesn't exist", "42S02"),
		)
		whenever(jdbc.queryForObject(any<String>(), eq(Long::class.javaObjectType), any<String>(), any<String>()))
			.thenThrow(missingTable)
			.thenReturn(0L)

		assertEquals(0L, DeptJdbcRepository(jdbc).countBusinessRefs("WARD", listOf("W1", "H1")))

		verify(jdbc, times(4)).queryForObject(any<String>(), eq(Long::class.javaObjectType), any<String>(), any<String>())
	}

	@Test
	fun `countBusinessRefs rethrows other database failures`() {
		val failure = BadSqlGrammarException(
			"count business refs",
			"SELECT COUNT(1)",
			SQLException("permission denied", "42000"),
		)
		whenever(jdbc.queryForObject(any<String>(), eq(Long::class.javaObjectType), any<String>(), any<String>()))
			.thenThrow(failure)

		val ex = assertThrows(BadSqlGrammarException::class.java) {
			DeptJdbcRepository(jdbc).countBusinessRefs("WARD", listOf("W1", "H1"))
		}

		assertSame(failure, ex)
		verify(jdbc, times(1)).queryForObject(any<String>(), eq(Long::class.javaObjectType), any<String>(), any<String>())
	}

	@Test
	fun `countBusinessRefs rethrows connection failures without SQLState`() {
		val failure = DataAccessResourceFailureException("database unavailable", SQLException("connection closed"))
		whenever(jdbc.queryForObject(any<String>(), eq(Long::class.javaObjectType), any<String>(), any<String>()))
			.thenThrow(failure)

		val ex = assertThrows(DataAccessResourceFailureException::class.java) {
			DeptJdbcRepository(jdbc).countBusinessRefs("DEPT", listOf("D1", "H1"))
		}

		assertSame(failure, ex)
		verify(jdbc, times(1)).queryForObject(any<String>(), eq(Long::class.javaObjectType), any<String>(), any<String>())
	}

	@Test
	fun `findBySyncCodes binds distinct nonblank codes for both keys`() {
		assertTrue(DeptJdbcRepository(jdbc).findBySyncCodes(listOf("D1", "", "D2", " D1 ")).isEmpty())

		val sql = argumentCaptor<String>()
		verify(jdbc).query(
			sql.capture(), org.mockito.ArgumentMatchers.any(RowMapper::class.java),
			eq("D1"), eq("D2"), eq("D1"), eq("D2"),
		)
		assertTrue(sql.firstValue.contains("code IN (?,?) OR his_code IN (?,?)"))
	}

	@Test
	fun `empty HIS department batches do not execute SQL`() {
		val repo = DeptJdbcRepository(jdbc)
		assertTrue(repo.findBySyncCodes(listOf("", " ")).isEmpty())
		repo.upsertHis(emptyList(), com.ljq.nursing.common.audit.AuditActor("N1", "护士"))
		verifyNoInteractions(jdbc)
	}

	@Test
	fun `upsertHis binds all rows in one batch and preserves audit columns`() {
		val at = Instant.parse("2026-11-01T00:00:00Z")
		val actor = com.ljq.nursing.common.audit.AuditActor("N1", "护士", at)
		val rows = listOf(
			DeptJdbcRepository.HisUpsert("D1", "H1", "内科", "DEPT", null, 1, 2),
			DeptJdbcRepository.HisUpsert("W1", "HW1", "一病区", "WARD", 9L, 0, 3),
		)

		DeptJdbcRepository(jdbc).upsertHis(rows, actor)

		val sql = argumentCaptor<String>()
		val batches = argumentCaptor<List<Array<Any?>>>()
		verify(jdbc).batchUpdate(sql.capture(), batches.capture())
		assertTrue(sql.firstValue.contains("INSERT INTO lmn_sys_dept"))
		assertTrue(sql.firstValue.contains("ON DUPLICATE KEY UPDATE"))
		assertTrue(sql.firstValue.contains("source = 'HIS'"))
		assertEquals(2, batches.firstValue.size)
		val first = batches.firstValue[0]
		assertEquals(10, first.size)
		assertEquals("D1", first[0])
		assertEquals("H1", first[1])
		assertEquals(null, first[4])
		assertEquals(Timestamp.from(at), first[7])
		assertEquals("N1", first[8])
		assertEquals(9L, batches.firstValue[1][4])
	}
}
