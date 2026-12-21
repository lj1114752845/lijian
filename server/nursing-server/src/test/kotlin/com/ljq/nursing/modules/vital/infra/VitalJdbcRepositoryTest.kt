package com.ljq.nursing.modules.vital.infra

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

/** group_id 查询不得在列侧加 COLLATE 使索引失效（P4）。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VitalJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate

	@Test
	fun `listItemsByGroupId has no column collate`() {
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), Mockito.any<Any>(), Mockito.any<Any>()))
			.thenReturn(emptyList<VitalJdbcRepository.ItemRow>())
		val repo = VitalJdbcRepository(jdbc)
		repo.listItemsByGroupId("C1", "G1")
		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), Mockito.any<Any>(), Mockito.any<Any>())
		assertTrue(!sql.firstValue.contains("COLLATE"), sql.firstValue)
	}

	@Test
	fun `deleteItemsByGroupId has no column collate`() {
		val repo = VitalJdbcRepository(jdbc)
		repo.deleteItemsByGroupId("G1")
		val sql = Mockito.mockingDetails(jdbc).invocations
			.first { it.method.name == "update" }.arguments[0] as String
		assertTrue(!sql.contains("COLLATE"), sql)
	}

	@Test
	fun `deleteItemsByGroupId with codes has no column collate`() {
		val repo = VitalJdbcRepository(jdbc)
		repo.deleteItemsByGroupId("G1", listOf("stool"))
		val sql = Mockito.mockingDetails(jdbc).invocations
			.first { it.method.name == "update" }.arguments[0] as String
		assertTrue(!sql.contains("COLLATE"), sql)
	}
}
