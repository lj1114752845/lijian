package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.his.application.visit.PatientDischargeCoordinator
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

class CarePlanClosureServiceTest {

    private val actor = AuditActor("HIS", "HIS同步", Instant.parse("2026-11-29T10:00:00Z"))
    private val nextPlan = Instant.parse("2026-11-29T12:00:00Z")
    private lateinit var jdbc: JdbcTemplate
    private lateinit var tx: TransactionTemplate
    private lateinit var realtime: RealtimePublisher
    private lateinit var service: CarePlanClosureService

    @BeforeEach
    fun setUp() {
        val ds = JdbcDataSource().apply {
            setURL("jdbc:h2:mem:care_close_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
            user = "sa"
            password = ""
        }
        jdbc = JdbcTemplate(ds)
        tx = TransactionTemplate(DataSourceTransactionManager(ds))
        jdbc.execute(
            """
            CREATE TABLE lmn_visit (
                cure_no VARCHAR(64) PRIMARY KEY,
                status VARCHAR(32) NOT NULL
            )
            """.trimIndent(),
        )
        jdbc.update("INSERT INTO lmn_visit (cure_no, status) VALUES (?, ?)", "ZY1", "OUT")
        jdbc.update("INSERT INTO lmn_visit (cure_no, status) VALUES (?, ?)", "ZY2", "IN")
        jdbc.execute(
            """
            CREATE TABLE lmn_care_plan (
                id VARCHAR(32) PRIMARY KEY,
                cure_no VARCHAR(64) NOT NULL,
                status INT NOT NULL,
                stop_time TIMESTAMP,
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_care_item (
                id VARCHAR(32) PRIMARY KEY,
                plan_id VARCHAR(32) NOT NULL,
                status INT NOT NULL,
                next_plan_time TIMESTAMP,
                stop_time TIMESTAMP,
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_nurse_task (
                id VARCHAR(32) PRIMARY KEY,
                care_item_id VARCHAR(32),
                cure_no VARCHAR(64) NOT NULL DEFAULT '',
                source_type VARCHAR(32) NOT NULL DEFAULT 'CARE_RULE',
                status INT NOT NULL,
                list_open INT NOT NULL,
                list_rank_time TIMESTAMP NOT NULL,
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100)
            )
            """.trimIndent(),
        )
        realtime = mock()
        val tasks = NurseTaskJdbcRepository(jdbc)
        val plans = CarePlanJdbcRepository(jdbc)
        service = CarePlanClosureService(
            plans,
            CarePlanItemJdbcRepository(jdbc, tasks, plans),
            tasks,
            realtime,
        )
    }

    @Test
    fun `discharge closes only the visit active plans items and pending tasks`() {
        insertPlan("P1", "ZY1", 1)
        insertPlan("P2", "ZY1", 1)
        insertPlan("P3", "ZY2", 1)
        insertPlan("P4", "ZY1", 2)
        insertItem("I1", "P1", 1)
        insertItem("I2", "P2", 1)
        insertItem("I3", "P3", 1)
        insertItem("I4", "P4", 2)
        insertTask("T1", "I1", NurseTaskStatus.PENDING)
        insertTask("T2", "I1", NurseTaskStatus.DONE)
        insertTask("T3", "I2", NurseTaskStatus.PENDING)
        insertTask("T4", "I3", NurseTaskStatus.PENDING)
        insertTask("T5", "I1", NurseTaskStatus.SKIP)
        insertTask("T6", "I1", NurseTaskStatus.DONE_CANCELLED)
        insertTask("T7", "I1", NurseTaskStatus.NOT_REQUIRED)

        val result = service.closeForDischarge(" ZY1 ", actor)

        assertEquals(3, result.cancelledTasks)
        assertEquals(2, result.stoppedItems)
        assertEquals(2, result.stoppedPlans)
        assertEquals(2, status("lmn_care_plan", "P1"))
        assertEquals(2, status("lmn_care_plan", "P2"))
        assertEquals(1, status("lmn_care_plan", "P3"))
        assertEquals(2, status("lmn_care_item", "I1"))
        assertEquals(2, status("lmn_care_item", "I2"))
        assertEquals(1, status("lmn_care_item", "I3"))
        assertNull(nextPlan("I1"))
        assertNull(nextPlan("I2"))
        assertEquals(Timestamp.from(nextPlan), nextPlan("I3"))
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "T1"))
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "T3"))
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "T5"))
        assertEquals(NurseTaskStatus.DONE, status("lmn_nurse_task", "T2"))
        assertEquals(NurseTaskStatus.DONE_CANCELLED, status("lmn_nurse_task", "T6"))
        assertEquals(NurseTaskStatus.NOT_REQUIRED, status("lmn_nurse_task", "T7"))
        assertEquals(NurseTaskStatus.PENDING, status("lmn_nurse_task", "T4"))
        assertEquals(0, jdbc.queryForObject("SELECT list_open FROM lmn_nurse_task WHERE id='T1'", Int::class.javaObjectType))
        assertEquals(Timestamp.from(actor.at), jdbc.queryForObject("SELECT list_rank_time FROM lmn_nurse_task WHERE id='T1'", Timestamp::class.java))
        verify(realtime).taskChangedBroadcast(op = "DISCHARGE_CLOSE")
    }

    @Test
    fun `discharge cancels only unexecuted sheet tasks for the same visit`() {
        insertPlan("P1", "ZY1", 1)
        insertItem("I1", "P1", 1)
        insertTask("S1", null, NurseTaskStatus.PENDING, cureNo = "ZY1", sourceType = "SHEET")
        insertTask("S2", null, NurseTaskStatus.SKIP, cureNo = "ZY1", sourceType = "SHEET")
        insertTask("S3", null, NurseTaskStatus.DONE, cureNo = "ZY1", sourceType = "SHEET")
        insertTask("S4", null, NurseTaskStatus.NOT_REQUIRED, cureNo = "ZY1", sourceType = "SHEET")
        insertTask("S5", null, NurseTaskStatus.DONE_CANCELLED, cureNo = "ZY1", sourceType = "SHEET")
        insertTask("H1", null, NurseTaskStatus.PENDING, cureNo = "ZY1", sourceType = "HIS_EXEC")
        insertTask("S6", null, NurseTaskStatus.PENDING, cureNo = "ZY2", sourceType = "SHEET")

        val result = service.closeForDischarge("ZY1", actor)
        val repeated = service.closeForDischarge("ZY1", actor)

        assertEquals(2, result.cancelledTasks)
        assertEquals(CarePlanClosureResult(0, 0, 0), repeated)
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "S1"))
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "S2"))
        assertEquals(NurseTaskStatus.DONE, status("lmn_nurse_task", "S3"))
        assertEquals(NurseTaskStatus.NOT_REQUIRED, status("lmn_nurse_task", "S4"))
        assertEquals(NurseTaskStatus.DONE_CANCELLED, status("lmn_nurse_task", "S5"))
        assertEquals(NurseTaskStatus.PENDING, status("lmn_nurse_task", "H1"))
        assertEquals(NurseTaskStatus.PENDING, status("lmn_nurse_task", "S6"))
        verify(realtime, times(1)).taskChangedBroadcast(op = "DISCHARGE_CLOSE")
    }

    @Test
    fun `repeat discharge is a no-op and does not publish again`() {
        insertPlan("P1", "ZY1", 1)
        insertItem("I1", "P1", 1)
        insertTask("T1", "I1", NurseTaskStatus.PENDING)

        service.closeForDischarge("ZY1", actor)
        val repeated = service.closeForDischarge("ZY1", actor)

        assertEquals(CarePlanClosureResult(0, 0, 0), repeated)
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "T1"))
        verify(realtime, times(1)).taskChangedBroadcast(op = "DISCHARGE_CLOSE")
    }

    @Test
    fun `risk discharge failure rolls back visit and care closure and allows retry`() {
        jdbc.update("UPDATE lmn_visit SET status='IN' WHERE cure_no='ZY1'")
        insertPlan("P1", "ZY1", 1)
        insertItem("I1", "P1", 1)
        insertTask("T1", "I1", NurseTaskStatus.PENDING)
        val qcRisk = mock<QcRiskService>()
        whenever(qcRisk.clearActiveOnDischarge("ZY1", actor))
            .thenThrow(RuntimeException("高危转归失败"))
            .thenReturn(1)
        val coordinator = PatientDischargeCoordinator(service, qcRisk)

        assertThrows(RuntimeException::class.java) {
            tx.execute {
                jdbc.update("UPDATE lmn_visit SET status='OUT' WHERE cure_no='ZY1'")
                coordinator.onDischarge("ZY1", actor)
            }
        }

        assertEquals("IN", jdbc.queryForObject("SELECT status FROM lmn_visit WHERE cure_no='ZY1'", String::class.java))
        assertEquals(1, status("lmn_care_plan", "P1"))
        assertEquals(1, status("lmn_care_item", "I1"))
        assertEquals(NurseTaskStatus.PENDING, status("lmn_nurse_task", "T1"))

        tx.execute {
            jdbc.update("UPDATE lmn_visit SET status='OUT' WHERE cure_no='ZY1'")
            coordinator.onDischarge("ZY1", actor)
        }
        assertEquals("OUT", jdbc.queryForObject("SELECT status FROM lmn_visit WHERE cure_no='ZY1'", String::class.java))
        assertEquals(2, status("lmn_care_plan", "P1"))
        assertEquals(2, status("lmn_care_item", "I1"))
        assertEquals(NurseTaskStatus.CANCELLED, status("lmn_nurse_task", "T1"))
    }

    @Test
    fun `closure joins the HIS discharge transaction`() {
        val method = CarePlanClosureService::class.java.getMethod("closeForDischarge", String::class.java, AuditActor::class.java)
        assertEquals(Propagation.REQUIRED, method.getAnnotation(Transactional::class.java).propagation)
    }

    private fun insertPlan(id: String, cureNo: String, status: Int) {
        jdbc.update(
            "INSERT INTO lmn_care_plan (id, cure_no, status) VALUES (?, ?, ?)",
            id, cureNo, status,
        )
    }

    private fun insertItem(id: String, planId: String, status: Int) {
        jdbc.update(
            "INSERT INTO lmn_care_item (id, plan_id, status, next_plan_time) VALUES (?, ?, ?, ?)",
            id, planId, status, Timestamp.from(nextPlan),
        )
    }

    private fun insertTask(
        id: String,
        itemId: String?,
        status: Int,
        cureNo: String = "ZY1",
        sourceType: String = "CARE_RULE",
    ) {
        jdbc.update(
            """
            INSERT INTO lmn_nurse_task
                (id, care_item_id, cure_no, source_type, status, list_open, list_rank_time)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            id, itemId, cureNo, sourceType, status, NurseTaskStatus.listOpenFlag(status), Timestamp.from(nextPlan),
        )
    }

    private fun status(table: String, id: String): Int =
        jdbc.queryForObject("SELECT status FROM $table WHERE id=?", Int::class.javaObjectType, id)!!

    private fun nextPlan(itemId: String): Timestamp? =
        jdbc.queryForObject("SELECT next_plan_time FROM lmn_care_item WHERE id=?", Timestamp::class.java, itemId)
}
