package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

class QcRiskCaseJdbcRepositoryTest {

	private lateinit var jdbc: JdbcTemplate
	private lateinit var repository: QcRiskCaseJdbcRepository
	private val actor = AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-11-29T12:00:00Z"))

	@BeforeEach
	fun setUp() {
		val ds = JdbcDataSource().apply {
			setURL("jdbc:h2:mem:qc_risk_case_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
			user = "sa"
			password = ""
		}
		jdbc = JdbcTemplate(ds)
		jdbc.execute(
			"""
			CREATE TABLE lmn_qc_risk_case (
				id BIGINT PRIMARY KEY,
				status VARCHAR(16) NOT NULL,
				latest_assess_record_id VARCHAR(32),
				latest_assess_at TIMESTAMP(6),
				latest_assess_submitted_at TIMESTAMP(6),
				update_time TIMESTAMP(6),
				update_by VARCHAR(64),
				update_name VARCHAR(100)
			)
			""".trimIndent(),
		)
		repository = QcRiskCaseJdbcRepository(jdbc)
	}

	@Test
	fun `advance assessment uses submitted time before record id for same second`() {
		val at = Instant.parse("2026-11-29T12:00:00Z")
		val submittedAt = at.plusSeconds(30)
		insert("REC_B", at, submittedAt)

		assertEquals(0, repository.advanceAssessment(1L, "REC_A", at, submittedAt, actor))
		assertEquals(1, repository.advanceAssessment(1L, "REC_A", at, submittedAt.plusSeconds(1), actor))
		assertEquals("REC_A", current().recordId)
		assertEquals(submittedAt.plusSeconds(1), current().submittedAt)
	}

	@Test
	fun `advance assessment rejects older assessment and earlier submission`() {
		val at = Instant.parse("2026-11-29T12:00:00Z")
		val submittedAt = at.plusSeconds(30)
		insert("REC_B", at, submittedAt)

		assertEquals(0, repository.advanceAssessment(1L, "REC_A", at, submittedAt, actor))
		assertEquals(0, repository.advanceAssessment(1L, "REC_Z", at, submittedAt.minusSeconds(1), actor))
		assertEquals(0, repository.advanceAssessment(1L, "REC_Z", at.minusSeconds(1), submittedAt.plusSeconds(1), actor))
		assertEquals("REC_B", current().recordId)
	}

	@Test
	fun `advance assessment initializes and updates only active case`() {
		val at = Instant.parse("2026-11-29T12:00:00Z")
		jdbc.update("INSERT INTO lmn_qc_risk_case(id, status) VALUES (1, 'ACTIVE')")

		assertEquals(1, repository.advanceAssessment(1L, "REC_A", at, at, actor))
		assertEquals("REC_A", current().recordId)
		jdbc.update("UPDATE lmn_qc_risk_case SET status='CLEARED' WHERE id=1")
		assertEquals(0, repository.advanceAssessment(1L, "REC_B", at.plusSeconds(1), at.plusSeconds(1), actor))
		assertEquals("REC_A", current().recordId)
	}

	private fun insert(recordId: String, assessedAt: Instant, submittedAt: Instant) {
		jdbc.update(
			"""
			INSERT INTO lmn_qc_risk_case
				(id, status, latest_assess_record_id, latest_assess_at, latest_assess_submitted_at)
			VALUES (1, 'ACTIVE', ?, ?, ?)
			""".trimIndent(),
			recordId,
			Timestamp.from(assessedAt),
			Timestamp.from(submittedAt),
		)
	}

	private fun current(): Batch = jdbc.queryForObject(
		"SELECT latest_assess_record_id, latest_assess_at, latest_assess_submitted_at FROM lmn_qc_risk_case WHERE id=1",
	) { rs, _ ->
		Batch(
			recordId = rs.getString("latest_assess_record_id"),
			assessedAt = rs.getTimestamp("latest_assess_at")?.toInstant(),
			submittedAt = rs.getTimestamp("latest_assess_submitted_at")?.toInstant(),
		)
	}

	private data class Batch(
		val recordId: String?,
		val assessedAt: Instant?,
		val submittedAt: Instant?,
	)
}
