package com.ljq.nursing.modules.care.application.action

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareRiskTagAction
import com.ljq.nursing.modules.care.application.CareRiskTagCatalog
import com.ljq.nursing.modules.care.application.CareWhenEvaluator
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class RiskTagActionTransactionTest {

    private val actor = AuditActor("N1", "护士", Instant.parse("2026-11-29T09:00:00Z"))
    private val recordTime = Instant.parse("2026-11-29T08:00:00Z")
    private val submitTime = Instant.parse("2026-11-29T08:05:00Z")
    private lateinit var dataSource: JdbcDataSource
    private lateinit var jdbc: JdbcTemplate
    private lateinit var tx: TransactionTemplate
    private lateinit var qcRisk: QcRiskService
    private lateinit var action: RiskTagAction
    private val context = CareEventContext(
        source = TriggerSource.Sheet(
            sheetCode = "FALL_ASSESS",
            sheetName = "跌倒评估",
            sheetCategory = null,
            recordId = "R1",
            score = null,
            recordTime = recordTime,
            submitTime = submitTime,
            signTime = null,
            status = 2,
            signerId = "N1",
            signerName = "护士",
            details = emptyMap(),
            qc = emptyMap(),
            at = submitTime,
        ),
        patientId = "P1",
        visitId = "1",
        cureNo = "C1",
        operatorEmpNo = actor.empNo,
        operatorName = actor.name,
    )

    @BeforeEach
    fun setUp() {
        dataSource = JdbcDataSource().apply {
            setURL("jdbc:h2:mem:risk_tag_tx_${UUID.randomUUID()};MODE=MySQL;LOCK_TIMEOUT=1000;DB_CLOSE_DELAY=-1")
            user = "sa"
            password = ""
        }
        jdbc = JdbcTemplate(dataSource)
        tx = TransactionTemplate(DataSourceTransactionManager(dataSource)).apply {
            propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        }
        jdbc.execute(
            """
            CREATE TABLE lmn_visit (
                id BIGINT PRIMARY KEY,
                cure_no VARCHAR(64) NOT NULL,
                status VARCHAR(32) NOT NULL,
                risk_tags VARCHAR(500)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_visit_risk (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                visit_id BIGINT NOT NULL,
                tag_code VARCHAR(64) NOT NULL,
                tag_name VARCHAR(200),
                source VARCHAR(32),
                create_time TIMESTAMP,
                create_by VARCHAR(64),
                create_name VARCHAR(100),
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE risk_enrollment (
                record_id VARCHAR(32) PRIMARY KEY
            )
            """.trimIndent(),
        )
        jdbc.update("INSERT INTO lmn_visit(id, cure_no, status) VALUES (1, 'C1', 'IN')")
        val tags: CareRiskTagCatalog = mock()
        whenever(tags.findEnabled("FALL")).thenReturn(metadata())
        qcRisk = mock()
        action = RiskTagAction(
            PatVisitRiskJdbcRepository(jdbc),
            tags,
            mock<CareWhenEvaluator>(),
            qcRisk,
        )
    }

    @Test
    fun `enrollment joins the current transaction and acquires its visit lock`() {
        val enrolled = AtomicBoolean(false)
        whenever(
            qcRisk.ensureActiveFromTag(
                "C1", "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH,
                "R1", recordTime, submitTime,
            ),
        ).thenAnswer {
            val status = JdbcTemplate(dataSource).queryForObject(
                "SELECT status FROM lmn_visit WHERE id=1 FOR UPDATE",
                String::class.java,
            )
            assertEquals("IN", status)
            enrolled.set(true)
            9L
        }

        tx.executeWithoutResult { action.applyRisk(tag(), context, actor) }

        assertTrue(enrolled.get())
        assertEquals("跌倒风险", jdbc.queryForObject("SELECT risk_tags FROM lmn_visit WHERE id=1", String::class.java))
        verify(qcRisk).ensureActiveFromTag(
            "C1", "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH,
            "R1", recordTime, submitTime,
        )
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive())
    }

    @Test
    fun `rolled back risk action rolls back enrollment and tag`() {
        whenever(
            qcRisk.ensureActiveFromTag(
                "C1", "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH,
                "R1", recordTime, submitTime,
            ),
        ).thenAnswer {
            jdbc.update("INSERT INTO risk_enrollment(record_id) VALUES (?)", "R1")
            9L
        }

        tx.executeWithoutResult {
            action.applyRisk(tag(), context, actor)
            it.setRollbackOnly()
        }

        verify(qcRisk).ensureActiveFromTag(
            "C1", "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH,
            "R1", recordTime, submitTime,
        )
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(1) FROM risk_enrollment", Int::class.java))
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(1) FROM lmn_visit_risk", Int::class.java))
        assertNull(jdbc.queryForObject("SELECT risk_tags FROM lmn_visit WHERE id=1", String::class.java))
    }

    @Test
    fun `enrollment failure rolls back the risk tag and fails the rule transaction`() {
        doThrow(IllegalStateException("质控暂不可用")).whenever(qcRisk).ensureActiveFromTag(
            "C1", "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH,
            "R1", recordTime, submitTime,
        )

        val failure = assertThrows(IllegalStateException::class.java) {
            tx.executeWithoutResult { action.applyRisk(tag(), context, actor) }
        }

        assertEquals("质控暂不可用", failure.message)
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(1) FROM lmn_visit_risk", Int::class.java))
        assertNull(jdbc.queryForObject("SELECT risk_tags FROM lmn_visit WHERE id=1", String::class.java))
        verify(qcRisk).ensureActiveFromTag(
            "C1", "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH,
            "R1", recordTime, submitTime,
        )
    }

    private fun tag() = CareRiskTagAction(code = "FALL", action = "set", level = "HIGH")

    private fun metadata() = MetadataJdbcRepository.MetadataRow(
        id = 1,
        enabled = 1,
        category = "RISK_TAG",
        code = "FALL",
        name = "跌倒风险",
        unit = null,
        sortOrder = 1,
        reserved1 = null,
        reserved2 = "QC:跌倒",
        remark = null,
        createTime = null,
        createBy = null,
        createName = null,
        updateTime = null,
        updateBy = null,
        updateName = null,
    )
}
