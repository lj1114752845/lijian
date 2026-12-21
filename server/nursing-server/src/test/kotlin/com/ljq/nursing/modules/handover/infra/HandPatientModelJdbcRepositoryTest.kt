package com.ljq.nursing.modules.handover.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandPatientModelJdbcRepositoryTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	@Test
	fun `findEnabledRules without wards only queries hospital-wide`() {
		stubQueryEmpty()

		val repo = HandPatientModelJdbcRepository(jdbc)
		assertTrue(repo.findEnabledRules(emptyList()).isEmpty())

		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), *emptyArray())
		assertTrue(sql.firstValue.contains("ward_code = ''"))
		assertTrue(!sql.firstValue.contains("OR ward_code IN"))
	}

	@Test
	fun `findEnabledRules with wards includes IN placeholders`() {
		stubQueryEmpty()

		val repo = HandPatientModelJdbcRepository(jdbc)
		repo.findEnabledRules(listOf("W1", " W1 ", "W2"))

		val sql = argumentCaptor<String>()
		val args = argumentCaptor<Any>()
		verify(jdbc).query(
			sql.capture(),
			any(RowMapper::class.java),
			args.capture(),
			args.capture(),
		)
		assertTrue(sql.firstValue.contains("ward_code = '' OR ward_code IN (?,?)"))
		assertEquals(listOf("W1", "W2"), args.allValues.map { it as String })
	}

	@Test
	fun `findEnabledModels queries enabled models ordered`() {
		stubQueryEmpty()

		val repo = HandPatientModelJdbcRepository(jdbc)
		assertTrue(repo.findEnabledModels().isEmpty())

		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java))
		assertTrue(sql.firstValue.contains("FROM lmn_hand_patient_model"))
		assertTrue(sql.firstValue.contains("enabled = 1"))
		assertTrue(sql.firstValue.contains("ORDER BY sort_order"))
	}

	@Suppress("UNCHECKED_CAST")
	private fun stubQueryEmpty() {
		whenever(jdbc.query(anyString(), any(RowMapper::class.java))).thenReturn(emptyList())
		whenever(jdbc.query(anyString(), any(RowMapper::class.java), any())).thenReturn(emptyList())
		whenever(jdbc.query(anyString(), any(RowMapper::class.java), any(), any())).thenReturn(emptyList())
		whenever(jdbc.query(anyString(), any(RowMapper::class.java), *emptyArray())).thenReturn(emptyList())
	}
}
