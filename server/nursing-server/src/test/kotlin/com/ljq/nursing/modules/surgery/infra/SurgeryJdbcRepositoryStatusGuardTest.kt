package com.ljq.nursing.modules.surgery.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.surgery.application.SurgeryStatuses
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * 手术台账终态守卫的**行为**测试：真实执行 SQL，而不是断言 SQL 文本。
 *
 * 现有 [SurgeryJdbcRepositoryTest] 用记录型 JdbcTemplate 抓 SQL；本类补一条 H2 实库路径，
 * 验证「库内已是 DONE，再推旧 SCHEDULED」后落库结果仍为 1，且时间戳不被抹掉。
 */
class SurgeryJdbcRepositoryStatusGuardTest {

	private val actor = AuditActor(empNo = "HIS", name = "HIS同步", at = Instant.parse("2026-01-01T08:00:00Z"))
	private val startedAt = Instant.parse("2026-01-01T02:00:00Z")
	private val endedAt = Instant.parse("2026-01-01T04:00:00Z")

	private lateinit var jdbc: JdbcTemplate
	private lateinit var repo: SurgeryJdbcRepository

	@BeforeEach
	fun setUp() {
		val ds = JdbcDataSource().apply {
			setURL("jdbc:h2:mem:surgery_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
			user = "sa"
			password = ""
		}
		jdbc = JdbcTemplate(ds)
		jdbc.execute(
			"""
			CREATE TABLE lmn_surgery (
				id BIGINT AUTO_INCREMENT PRIMARY KEY,
				his_surgery_id VARCHAR(64) NOT NULL,
				cure_no VARCHAR(64) NOT NULL,
				patient_id VARCHAR(64),
				visit_id BIGINT,
				ward_code VARCHAR(64),
				surgery_name VARCHAR(200),
				scheduled_time TIMESTAMP,
				or_name VARCHAR(64),
				surgeon_name VARCHAR(64),
				pre_op_prep VARCHAR(255),
				status INT,
				status_reason VARCHAR(255),
				actual_start_time TIMESTAMP,
				actual_end_time TIMESTAMP,
				source_event VARCHAR(64),
				last_payload CLOB,
				first_received_at TIMESTAMP,
				last_received_at TIMESTAMP,
				create_time TIMESTAMP,
				create_by VARCHAR(64),
				create_name VARCHAR(100),
				update_time TIMESTAMP,
				update_by VARCHAR(64),
				update_name VARCHAR(100),
				CONSTRAINT uk_surgery UNIQUE (cure_no, his_surgery_id)
			)
			""".trimIndent(),
		)
		repo = SurgeryJdbcRepository(jdbc)
	}

	private fun upsert(
		status: Int,
		startedAt: Instant? = null,
		endedAt: Instant? = null,
	) = SurgeryJdbcRepository.SurgeryUpsert(
		hisSurgeryId = "S1",
		cureNo = "ZY1",
		patientId = "P1",
		visitId = 10L,
		wardCode = "W1",
		surgeryName = "胆囊切除",
		scheduledTime = null,
		orName = null,
		surgeonName = null,
		preOpPrep = null,
		status = status,
		startedAt = startedAt,
		endedAt = endedAt,
	)

	@Test
	fun `completed surgery stays done after stale scheduled push`() {
		val id = repo.upsert(upsert(SurgeryStatuses.DONE, startedAt = startedAt, endedAt = endedAt), actor)

		// 模拟 HIS 重推旧排期：库内已是完成态
		repo.upsert(upsert(SurgeryStatuses.PENDING), actor)

		val row = jdbc.queryForMap(
			"SELECT status, actual_start_time, actual_end_time FROM lmn_surgery WHERE id = ?",
			id,
		)
		assertEquals(SurgeryStatuses.DONE, (row["status"] as Number).toInt())
		assertEquals(Timestamp.from(startedAt), row["actual_start_time"])
		assertEquals(Timestamp.from(endedAt), row["actual_end_time"])
		assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM lmn_surgery", Int::class.java))
	}

	@Test
	fun `completed surgery accepts a later explicit completion again`() {
		val id = repo.upsert(upsert(SurgeryStatuses.DONE, endedAt = endedAt), actor)

		repo.upsert(upsert(SurgeryStatuses.PENDING), actor)
		repo.upsert(upsert(SurgeryStatuses.DONE, endedAt = endedAt.plusSeconds(60)), actor)

		val row = jdbc.queryForMap("SELECT status, actual_end_time FROM lmn_surgery WHERE id = ?", id)
		assertEquals(SurgeryStatuses.DONE, (row["status"] as Number).toInt())
		// 时间戳只补不清：已有结束时间不被后续报文覆盖
		assertEquals(Timestamp.from(endedAt), row["actual_end_time"])
		assertNotNull(row["actual_end_time"])
	}
}
