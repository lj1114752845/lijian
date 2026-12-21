package com.ljq.nursing.modules.vital.infra

import com.ljq.nursing.common.audit.AuditActor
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
import java.time.Instant

/** 总表 group_id 查询不得在列侧加 COLLATE（P4）。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VitalRecordJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate

	@Test
	fun `upsert update has no column collate`() {
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any(), any()))
			.thenReturn(listOf("G1"))
		val repo = VitalRecordJdbcRepository(jdbc)
		repo.upsert(
			groupId = "G1", visitId = 1L, cureNo = "C1", patientId = "P1", wardCode = "W1",
			recordKind = "SLOT", recordTime = Instant.parse("2026-11-01T00:00:00Z"),
			recordDate = null, entryMode = null, itemsJson = "{}",
			actor = AuditActor(empNo = "N1", name = "护士", at = Instant.parse("2026-11-01T00:00:00Z")),
		)
		val sql = Mockito.mockingDetails(jdbc).invocations
			.first { it.method.name == "update" }.arguments[0] as String
		assertTrue(!sql.contains("COLLATE"), sql)
	}

	@Test
	fun `findByGroupId has no column collate`() {
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any()))
			.thenReturn(emptyList<VitalRecordJdbcRepository.Row>())
		val repo = VitalRecordJdbcRepository(jdbc)
		repo.findByGroupId("C1", "G1")
		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), any(), any())
		assertTrue(!sql.firstValue.contains("COLLATE"), sql.firstValue)
	}
}
