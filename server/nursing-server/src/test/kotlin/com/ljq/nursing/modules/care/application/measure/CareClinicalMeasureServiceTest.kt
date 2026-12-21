package com.ljq.nursing.modules.care.application.measure

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class CareClinicalMeasureServiceTest {

    private val actor = AuditActor("N1", "护士", Instant.parse("2026-11-29T12:00:00Z"))
    private lateinit var jdbc: JdbcTemplate
    private lateinit var tx: TransactionTemplate
    private lateinit var tasks: NurseTaskJdbcRepository
    private lateinit var service: CareClinicalMeasureService

    @BeforeEach
    fun setUp() {
        val ds = JdbcDataSource().apply {
            setURL("jdbc:h2:mem:care_clinical_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
            user = "sa"
            password = ""
        }
        jdbc = JdbcTemplate(ds)
        tx = TransactionTemplate(DataSourceTransactionManager(ds))
        jdbc.execute("SET LOCK_TIMEOUT 5000")
        jdbc.execute("CREATE TABLE lmn_visit (cure_no VARCHAR(64) PRIMARY KEY, status VARCHAR(32) NOT NULL)")
        jdbc.execute("CREATE TABLE lmn_care_plan (id VARCHAR(32) PRIMARY KEY, cure_no VARCHAR(64) NOT NULL)")
        jdbc.execute(
            """
            CREATE TABLE lmn_care_item (
                id VARCHAR(32) PRIMARY KEY,
                plan_id VARCHAR(32) NOT NULL,
                status INT NOT NULL,
                stop_time TIMESTAMP,
                next_plan_time TIMESTAMP,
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
                status INT NOT NULL,
                list_open INT NOT NULL,
                list_rank_time TIMESTAMP NOT NULL,
                complete_time TIMESTAMP,
                complete_by VARCHAR(64),
                complete_name VARCHAR(100),
                executor_emp_no VARCHAR(64),
                executor_name VARCHAR(100),
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100)
            )
            """.trimIndent(),
        )
        jdbc.update("INSERT INTO lmn_visit (cure_no, status) VALUES ('ZY1', 'IN')")
        jdbc.update("INSERT INTO lmn_care_plan (id, cure_no) VALUES ('PLAN1', 'ZY1')")
        jdbc.update("INSERT INTO lmn_care_item (id, plan_id, status, next_plan_time) VALUES ('ITEM1', 'PLAN1', 1, ?)", Timestamp.from(actor.at))
        val plans = CarePlanJdbcRepository(jdbc)
        tasks = NurseTaskJdbcRepository(jdbc)
        service = CareClinicalMeasureService(CarePlanItemJdbcRepository(jdbc, tasks, plans), tasks)
    }

    @Test
    fun `cancel stops the instance and only cancels unexecuted tasks`() {
        insertTask("T1", NurseTaskStatus.PENDING)
        insertTask("T2", NurseTaskStatus.SKIP)
        insertTask("T3", NurseTaskStatus.NOT_REQUIRED)

        tx.execute { service.cancelUnexecuted("ITEM1", actor) }

        assertEquals(2, itemStatus())
        assertEquals(NurseTaskStatus.CANCELLED, taskStatus("T1"))
        assertEquals(NurseTaskStatus.CANCELLED, taskStatus("T2"))
        assertEquals(NurseTaskStatus.NOT_REQUIRED, taskStatus("T3"))
    }

    @Test
    fun `executed task prevents cancellation without changing active work`() {
        insertTask("T1", NurseTaskStatus.DONE_CANCELLED)
        insertTask("T2", NurseTaskStatus.PENDING)

        val ex = assertThrows(BizException::class.java) {
            tx.execute { service.cancelUnexecuted("ITEM1", actor) }
        }

        assertTrue(ex.message!!.contains("执行记录"))
        assertEquals(1, itemStatus())
        assertEquals(NurseTaskStatus.DONE_CANCELLED, taskStatus("T1"))
        assertEquals(NurseTaskStatus.PENDING, taskStatus("T2"))
    }

    @Test
    fun `completion racing cancellation cannot leave a stopped item with an executed task`() {
        insertTask("T1", NurseTaskStatus.PENDING)
        val start = CountDownLatch(1)
        val cancelOutcome = AtomicReference<Any?>()
        val completeOutcome = AtomicReference<Int?>()
        val pool = Executors.newFixedThreadPool(2)
        try {
            val cancel = pool.submit(
                Callable {
                    start.await()
                    try {
                        tx.execute { service.cancelUnexecuted("ITEM1", actor) }
                        "CANCELLED"
                    } catch (ex: Exception) {
                        ex
                    }
                },
            )
            val complete = pool.submit(
                Callable {
                    start.await()
                    tx.execute { tasks.complete("T1", actor) }
                },
            )
            start.countDown()
            cancelOutcome.set(cancel.get(10, TimeUnit.SECONDS))
            completeOutcome.set(complete.get(10, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }

        if (cancelOutcome.get() == "CANCELLED") {
            assertEquals(2, itemStatus())
            assertEquals(NurseTaskStatus.CANCELLED, taskStatus("T1"))
            assertEquals(0, completeOutcome.get())
        } else {
            assertTrue(cancelOutcome.get() is BizException)
            assertEquals(1, itemStatus())
            assertEquals(NurseTaskStatus.DONE, taskStatus("T1"))
            assertEquals(1, completeOutcome.get())
        }
    }

    @Test
    fun `clinical cancellation joins the caller transaction`() {
        val method = CareClinicalMeasureService::class.java.getMethod("cancelUnexecuted", String::class.java, AuditActor::class.java)
        assertEquals(Propagation.REQUIRED, method.getAnnotation(Transactional::class.java).propagation)
    }

    private fun insertTask(id: String, status: Int) {
        jdbc.update(
            "INSERT INTO lmn_nurse_task (id, care_item_id, status, list_open, list_rank_time) VALUES (?, 'ITEM1', ?, ?, ?)",
            id, status, NurseTaskStatus.listOpenFlag(status), Timestamp.from(actor.at),
        )
    }

    private fun itemStatus(): Int = jdbc.queryForObject("SELECT status FROM lmn_care_item WHERE id='ITEM1'", Int::class.javaObjectType)!!

    private fun taskStatus(id: String): Int =
        jdbc.queryForObject("SELECT status FROM lmn_nurse_task WHERE id=?", Int::class.javaObjectType, id)!!
}
