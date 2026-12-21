package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

class QcRiskMeasureJdbcRepositoryTest {
	private lateinit var jdbc: JdbcTemplate
	private lateinit var repository: QcRiskMeasureJdbcRepository

	@BeforeEach
	fun setUp() {
		val ds = JdbcDataSource().apply {
			setURL("jdbc:h2:mem:qc_risk_measure_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
			user = "sa"
			password = ""
		}
		jdbc = JdbcTemplate(ds)
		jdbc.execute(
			"""
			CREATE TABLE lmn_qc_risk_measure (
				id BIGINT PRIMARY KEY,
				case_id BIGINT NOT NULL,
				content VARCHAR(1000) NOT NULL,
				source VARCHAR(16) NOT NULL,
				tpl_code VARCHAR(64),
				item_code VARCHAR(64),
				care_item_id VARCHAR(32),
				freq VARCHAR(64),
				source_record_id VARCHAR(32),
				owner_emp_no VARCHAR(64),
				owner_name VARCHAR(100),
				due_date DATE,
				status INT NOT NULL,
				done_note VARCHAR(1000),
				evidence_forms CLOB,
				done_at TIMESTAMP,
				done_by VARCHAR(64),
				done_name VARCHAR(100),
				sort_order INT NOT NULL,
				create_time TIMESTAMP NOT NULL,
				update_time TIMESTAMP,
				update_by VARCHAR(64),
				update_name VARCHAR(100)
			)
			""".trimIndent(),
		)
		jdbc.execute(
			"""
			CREATE TABLE lmn_qc_risk_case (
				id BIGINT PRIMARY KEY,
				cure_no VARCHAR(64) NOT NULL,
				case_no VARCHAR(64),
				risk_code VARCHAR(64),
				risk_name VARCHAR(100),
				status VARCHAR(32),
				ward_code VARCHAR(64),
				latest_assess_record_id VARCHAR(32)
			)
			""".trimIndent(),
		)
		jdbc.execute("CREATE TABLE lmn_visit (cure_no VARCHAR(64) PRIMARY KEY, patient_id VARCHAR(64), bed_no VARCHAR(64))")
		jdbc.execute("CREATE TABLE lmn_patient (patient_id VARCHAR(64) PRIMARY KEY, name VARCHAR(100))")
		jdbc.execute("CREATE TABLE lmn_care_plan (id VARCHAR(32) PRIMARY KEY, cure_no VARCHAR(64), tpl_code VARCHAR(64))")
		jdbc.execute("CREATE TABLE lmn_care_item (id VARCHAR(32) PRIMARY KEY, plan_id VARCHAR(32), item_code VARCHAR(64), status INT)")
		jdbc.update(
			"INSERT INTO lmn_qc_risk_case (id, cure_no, case_no, risk_code, risk_name, status, ward_code, latest_assess_record_id) " +
				"VALUES (11, 'C1', 'RK001', 'FALL', '跌倒', 'ACTIVE', 'W1', 'REC_NEW')",
		)
		jdbc.update("INSERT INTO lmn_visit (cure_no, patient_id, bed_no) VALUES ('C1', 'P1', '01')")
		jdbc.update("INSERT INTO lmn_patient (patient_id, name) VALUES ('P1', '张三')")
		jdbc.update("INSERT INTO lmn_care_plan (id, cure_no, tpl_code) VALUES ('PLAN1', 'C1', 'FALL_CARE')")
		jdbc.update("INSERT INTO lmn_care_item (id, plan_id, item_code, status) VALUES ('ITEM_5', 'PLAN1', 'ITEM_5', 1)")
		repository = QcRiskMeasureJdbcRepository(jdbc)
		insert(1, "CUSTOM", "REC_OLD", WorkStatus.PENDING)
		insert(2, "CUSTOM", "REC_OLD", WorkStatus.DONE)
		insert(3, "CUSTOM", "REC_NEW", WorkStatus.PENDING)
		insert(4, "CUSTOM", "REC_NEW", WorkStatus.DONE)
		insert(5, "CARE_TPL", "REC_OLD", WorkStatus.PENDING)
		insert(6, "CARE_TPL", null, WorkStatus.PENDING)
		insert(7, "CUSTOM", null, WorkStatus.PENDING)
		insert(8, "CARE_TPL", "REC_NEW", WorkStatus.DONE)
		jdbc.update("UPDATE lmn_qc_risk_measure SET owner_emp_no='N1' WHERE id IN (1, 5, 6)")
	}

	@Test
	fun `case detail returns every assessment batch and projects stopped template measures as cancelled`() {
		val rows = repository.listByCase(11L)
		assertEquals((1L..8L).toList(), rows.map { it.id })
		assertEquals(WorkStatus.PENDING, rows.single { it.id == 1L }.status)
		assertEquals(WorkStatus.PENDING, rows.single { it.id == 5L }.status)
		assertEquals(WorkStatus.CANCELLED, rows.single { it.id == 6L }.status)
		assertEquals("护理措施已停止", rows.single { it.id == 6L }.doneNote)
		assertEquals(WorkStatus.DONE, rows.single { it.id == 8L }.status)
		assertEquals(4, repository.countOpenByCase(11L))
	}

	@Test
	fun `todo lists include every batch and exclude template measures without an active care instance`() {
		assertEquals(listOf(1L, 5L), repository.listOpenByOwner("N1").map { it.measure.id })
		assertEquals(
			listOf(1L, 3L, 5L, 7L),
			repository.listOpenInScope(emptyList(), emptyList(), scopeAll = true).map { it.measure.id },
		)
		assertEquals(5L, repository.findOpenByTplItem(11L, "FALL_CARE", "ITEM_5")?.id)
		assertNull(repository.findOpenByTplItem(11L, "FALL_CARE", "ITEM_6"))
	}

	@Test
	fun `stopped template ledger does not revive when the same measure code is opened again`() {
		jdbc.update("UPDATE lmn_care_item SET status=2 WHERE id='ITEM_5'")
		assertEquals(WorkStatus.CANCELLED, repository.findById(5L)?.status)
		assertNull(repository.findOpenByTplItem(11L, "FALL_CARE", "ITEM_5"))

		jdbc.update(
			"INSERT INTO lmn_care_item (id, plan_id, item_code, status) VALUES ('ITEM_5_NEW', 'PLAN1', 'ITEM_5', 1)",
		)

		assertEquals(WorkStatus.CANCELLED, repository.findById(5L)?.status)
		assertNull(repository.findOpenByTplItem(11L, "FALL_CARE", "ITEM_5"))
		assertEquals(3, repository.countOpenByCase(11L))
	}

	@Test
	fun `cancel pending ids preserves completed history`() {
		val actor = AuditActor(empNo = "SYS", name = "系统", at = Instant.parse("2026-11-29T12:00:00Z"))
		assertEquals(2, repository.cancelPendingByIds(listOf(1L, 7L), "手动取消", actor))
		assertEquals(WorkStatus.CANCELLED, repository.findById(1L)?.status)
		assertEquals(WorkStatus.CANCELLED, repository.findById(7L)?.status)
		assertEquals(WorkStatus.DONE, repository.findById(2L)?.status)
		assertEquals(WorkStatus.PENDING, repository.findById(3L)?.status)
	}

	private fun insert(id: Long, source: String, recordId: String?, status: Int) {
		jdbc.update(
			"""
			INSERT INTO lmn_qc_risk_measure
				(id, case_id, content, source, tpl_code, item_code, care_item_id, freq, source_record_id,
				 status, sort_order, create_time)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			id,
			11L,
			"措施 $id",
			source,
			if (source == "CARE_TPL") "FALL_CARE" else null,
			if (source == "CARE_TPL") "ITEM_$id" else null,
			if (source == "CARE_TPL") "ITEM_$id" else null,
			if (source == "CARE_TPL") "ST" else null,
			recordId,
			status,
			id.toInt(),
			Timestamp.from(Instant.parse("2026-11-29T12:00:00Z")),
		)
	}
}
