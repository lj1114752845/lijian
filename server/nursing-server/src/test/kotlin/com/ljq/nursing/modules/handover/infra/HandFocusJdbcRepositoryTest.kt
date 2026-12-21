package com.ljq.nursing.modules.handover.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.math.BigDecimal
import java.sql.ResultSet
import java.time.LocalDateTime

/** 关注项异常体征数值聚合（H3）与出入量数值聚合（L4）。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandFocusJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate
	private val from = LocalDateTime.of(2026, 11, 1, 8, 0)
	private val to = LocalDateTime.of(2026, 11, 1, 16, 0)

	@Test
	fun `findVitalRecords aggregates numerically and separates pulse hr`() {
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any(), any()))
			.thenReturn(emptyList<HandFocusJdbcRepository.VitalRow>())
		val repo = HandFocusJdbcRepository(jdbc)
		repo.findVitalRecords(listOf("W1"), from, to)
		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), any(), any(), any())
		assertTrue(sql.firstValue.contains("CAST(i.value AS DECIMAL(12,4))"), sql.firstValue)
		assertTrue(!sql.firstValue.contains("IN ('pulse', 'hr')"), sql.firstValue)
		assertTrue(sql.firstValue.contains("= 'pulse'"), sql.firstValue)
		assertTrue(sql.firstValue.contains("= 'hr'"), sql.firstValue)
	}

	@Test
	fun `findVitalRecords prefers pulse over hr`() {
		val rs = org.mockito.kotlin.mock<ResultSet>()
		whenever(rs.getString("id")).thenReturn("R1")
		whenever(rs.getString("cure_no")).thenReturn("C1")
		whenever(rs.getLong("visit_id")).thenReturn(1L)
		whenever(rs.getString("bed_no")).thenReturn("01")
		whenever(rs.getString("name")).thenReturn("张三")
		whenever(rs.getTimestamp("record_time")).thenReturn(null)
		whenever(rs.getBigDecimal("temp_value")).thenReturn(null)
		whenever(rs.getBigDecimal("pulse_only")).thenReturn(BigDecimal("140"))
		whenever(rs.getBigDecimal("hr_only")).thenReturn(BigDecimal("60"))
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any(), any()))
			.thenAnswer { inv ->
				@Suppress("UNCHECKED_CAST")
				val mapper = inv.getArgument<RowMapper<HandFocusJdbcRepository.VitalRow>>(1)
				listOf(mapper.mapRow(rs, 0))
			}
		val repo = HandFocusJdbcRepository(jdbc)
		val rows = repo.findVitalRecords(listOf("W1"), from, to)
		assertEquals(BigDecimal("140"), rows[0].pulseValue)
	}

	@Test
	fun `findIoDays aggregates numerically`() {
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any()))
			.thenReturn(emptyList<HandFocusJdbcRepository.IoRow>())
		val repo = HandFocusJdbcRepository(jdbc)
		repo.findIoDays(listOf("W1"), from.toLocalDate())
		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), any(), any())
		assertTrue(sql.firstValue.contains("CAST(i.value AS DECIMAL(12,4))"), sql.firstValue)
	}

	@Test
	fun `findSurgeries reads surgery ledger not nurse tasks`() {
		// 术前任务已退役：交班手术重点读 lmn_surgery 台账（事实源），不再依赖任务投影
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any(), any()))
			.thenReturn(emptyList<HandFocusJdbcRepository.FocusRow>())
		val repo = HandFocusJdbcRepository(jdbc)
		repo.findSurgeries(listOf("W1"), from, to)
		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), any(), any(), any())
		assertTrue(sql.firstValue.contains("lmn_surgery"), sql.firstValue)
		assertTrue(!sql.firstValue.contains("lmn_nurse_task"), sql.firstValue)
		// 排除已取消看结论码（2），不再比字符串枚举
		assertTrue(sql.firstValue.contains("status <> 2"), sql.firstValue)
		assertTrue(sql.firstValue.contains("scheduled_time"), sql.firstValue)
	}
}
