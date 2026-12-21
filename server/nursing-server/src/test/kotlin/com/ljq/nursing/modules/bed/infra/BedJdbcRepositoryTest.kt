package com.ljq.nursing.modules.bed.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

/**
 * 床位卡行数据走存储过程：空 keys 不 CALL；有 keys 时 CSV 下推。
 */
@ExtendWith(MockitoExtension::class)
class BedJdbcRepositoryTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	@Test
	fun `findBoardVisits empty keys skips CALL`() {
		val repo = BedJdbcRepository(jdbc)
		assertTrue(repo.findBoardVisits(emptyList()).isEmpty())
		verify(jdbc, never()).query(any(String::class.java), any(RowMapper::class.java), any())
	}

	@Test
	fun `findBoardVisits calls usp_bed_board_list with CSV`() {
		whenever(
			jdbc.query(
				eq("CALL usp_bed_board_list(?)"),
				any(RowMapper::class.java),
				any(),
			),
		).thenReturn(emptyList<BedJdbcRepository.VisitRow>())

		val repo = BedJdbcRepository(jdbc)
		repo.findBoardVisits(listOf("NK1W", "NK0101", " NK1W "))

		val csv = argumentCaptor<String>()
		verify(jdbc).query(
			eq("CALL usp_bed_board_list(?)"),
			any(RowMapper::class.java),
			csv.capture(),
		)
		assertEquals("NK1W,NK0101", csv.firstValue)
	}

	@Test
	fun `findOnBedVisitByCureNo blank returns null`() {
		val repo = BedJdbcRepository(jdbc)
		assertNull(repo.findOnBedVisitByCureNo("  "))
		verify(jdbc, never()).query(any(String::class.java), any(RowMapper::class.java), any())
	}

	@Test
	fun `findOnBedVisitByCureNo calls usp_bed_visit_by_cure`() {
		whenever(
			jdbc.query(
				eq("CALL usp_bed_visit_by_cure(?)"),
				any(RowMapper::class.java),
				any(),
			),
		).thenReturn(emptyList<BedJdbcRepository.VisitRow>())

		val repo = BedJdbcRepository(jdbc)
		assertNull(repo.findOnBedVisitByCureNo("CNK1W1001"))

		val key = argumentCaptor<String>()
		verify(jdbc).query(
			eq("CALL usp_bed_visit_by_cure(?)"),
			any(RowMapper::class.java),
			key.capture(),
		)
		assertEquals("CNK1W1001", key.firstValue)
	}

	@Test
	fun `bed procedures script splits into drop and create statements`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/bed-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		val parts = com.ljq.nursing.common.db.MysqlScripts.splitProcedures(raw)
		assertTrue(parts.any { it.startsWith("DROP PROCEDURE", ignoreCase = true) })
		assertEquals(3, parts.count { it.startsWith("CREATE PROCEDURE", ignoreCase = true) })
	}

	@Test
	fun `bed procedures avoid temp tables and status wrapping for OceanBase`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/bed-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		// OceanBase/OBProxy：CREATE TEMPORARY TABLE 常 1235
		assertTrue(!raw.contains("TEMPORARY TABLE", ignoreCase = true), raw)
		assertTrue(!raw.contains("UPPER(TRIM(v.status))"), raw)
		assertTrue(!raw.contains("UPPER(d.type)"), raw)
		assertTrue(raw.contains("v.status IN ('IN', 'WARD_IN', 'TRANSFER', 'CANCEL_WARD_OUT', '0')"), raw)
		assertTrue(raw.contains("d.type = 'WARD'"), raw)
		assertTrue(raw.contains("FIND_IN_SET("), raw)
		assertTrue(raw.contains("v.status = 'OUT'"), raw)
	}

	@Test
	fun `findRecentOutVisits calls usp_bed_board_recent_out`() {
		whenever(
			jdbc.query(
				eq("CALL usp_bed_board_recent_out(?, ?, ?)"),
				any(RowMapper::class.java),
				any(),
				any(),
				any(),
			),
		).thenReturn(emptyList<BedJdbcRepository.VisitRow>())

		val repo = BedJdbcRepository(jdbc)
		val from = java.time.LocalDateTime.of(2026, 10, 8, 0, 0)
		val to = java.time.LocalDateTime.of(2026, 10, 14, 23, 59, 59)
		repo.findRecentOutVisits(listOf("NK1W"), from, to)

		verify(jdbc).query(
			eq("CALL usp_bed_board_recent_out(?, ?, ?)"),
			any(RowMapper::class.java),
			eq("NK1W"),
			any(),
			any(),
		)
	}
}
