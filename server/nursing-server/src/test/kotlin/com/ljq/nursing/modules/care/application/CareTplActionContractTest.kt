package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.action.CareTplAction
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.care.infra.CareOpenEventJdbcRepository
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import com.ljq.nursing.modules.nursetask.application.NurseTaskMeta
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CareTplActionContractTest {

    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private lateinit var jdbc: JdbcTemplate
    private lateinit var plans: CarePlanJdbcRepository
    private lateinit var items: CarePlanItemJdbcRepository
    private lateinit var openEvents: CareOpenEventJdbcRepository
    private lateinit var templates: CareRuleTemplateJdbcRepository
    private lateinit var sysConfig: SysConfigService
    private lateinit var action: CareTplAction
    private lateinit var tx: TransactionTemplate

    @BeforeEach
    fun setUp() {
        val ds = JdbcDataSource().apply {
            setURL("jdbc:h2:mem:care_tpl_contract_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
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
        jdbc.execute(
            """
            CREATE TABLE lmn_care_plan (
                id VARCHAR(32) PRIMARY KEY,
                status INT NOT NULL,
                patient_id VARCHAR(64),
                visit_id VARCHAR(64),
                cure_no VARCHAR(64) NOT NULL,
                ward_code VARCHAR(64),
                tpl_code VARCHAR(64) NOT NULL,
                tpl_name VARCHAR(200),
                source_rule_code VARCHAR(64),
                source_reason VARCHAR(500),
                source_record_id VARCHAR(64),
                source_sheet_code VARCHAR(64),
                start_time TIMESTAMP,
                stop_time TIMESTAMP,
                create_time TIMESTAMP,
                create_by VARCHAR(64),
                create_name VARCHAR(100),
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100),
                UNIQUE (cure_no, tpl_code)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_care_item (
                id VARCHAR(32) PRIMARY KEY,
                plan_id VARCHAR(32) NOT NULL,
                status INT NOT NULL,
                item_code VARCHAR(64) NOT NULL,
                item_name VARCHAR(200),
                freq VARCHAR(64),
                exec_limit INT,
                open_event_id VARCHAR(128),
                source_record_id VARCHAR(64),
                source_record_time TIMESTAMP,
                source_submit_time TIMESTAMP,
                next_plan_time TIMESTAMP,
                horizon_hours INT,
                start_time TIMESTAMP,
                stop_time TIMESTAMP,
                source_rule_code VARCHAR(64),
                create_time TIMESTAMP,
                create_by VARCHAR(64),
                create_name VARCHAR(100),
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100),
                CONSTRAINT uk_care_item_open_event UNIQUE (open_event_id, plan_id, item_code)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_care_open_event (
                open_event_id VARCHAR(128) NOT NULL,
                event_kind VARCHAR(16) NOT NULL,
                cure_no VARCHAR(64) NOT NULL,
                tpl_code VARCHAR(64) NOT NULL,
                plan_id VARCHAR(32),
                create_time TIMESTAMP,
                PRIMARY KEY (open_event_id, event_kind, tpl_code)
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_nurse_task (
                id VARCHAR(32) PRIMARY KEY,
                care_item_id VARCHAR(32),
                task_type VARCHAR(64),
                title VARCHAR(200),
                content VARCHAR(1000),
                usage_text VARCHAR(200),
                freq VARCHAR(64),
                status INT,
                list_open INT,
                list_rank_time TIMESTAMP,
                patient_id VARCHAR(64),
                visit_id VARCHAR(64),
                cure_no VARCHAR(64),
                plan_time TIMESTAMP,
                due_time TIMESTAMP,
                source_type VARCHAR(32),
                source_ref_id VARCHAR(128),
                source_event VARCHAR(64),
                source_record_id VARCHAR(64),
                source_sub_code VARCHAR(64),
                sheet_code VARCHAR(64),
                payload CLOB,
                create_time TIMESTAMP,
                create_by VARCHAR(64),
                create_name VARCHAR(100),
                update_time TIMESTAMP,
                update_by VARCHAR(64),
                update_name VARCHAR(100),
                CONSTRAINT uk_care_task_item_plan UNIQUE (care_item_id, plan_time)
            )
            """.trimIndent(),
        )

        val tasks = NurseTaskJdbcRepository(jdbc)
        plans = CarePlanJdbcRepository(jdbc)
        items = CarePlanItemJdbcRepository(jdbc, tasks, plans)
        openEvents = CareOpenEventJdbcRepository(jdbc)
        templates = mock()
        sysConfig = mock()
        whenever(templates.findTplName(TPL_CODE)).thenReturn("跌倒护理")
        whenever(
            sysConfig.getInt(
                SysConfigGroups.TASK,
                SysConfigKeys.ST_DUE_MINUTES,
                NurseTaskMeta.DEFAULT_ST_DUE_MINUTES,
            ),
        ).thenReturn(60)
        action = CareTplAction(
            templates = templates,
            plans = plans,
            items = items,
            openEvents = openEvents,
            tasks = tasks,
            riskTags = mock(),
            sysConfig = sysConfig,
            objectMapper = jacksonObjectMapper(),
            riskTagAction = mock(),
            taskAction = mock(),
        )
    }

    @Test
    fun `ST reassessment replaces the instance and keeps the completed task`() {
        val measure = measure(freq = "ST", execLimit = 5)
        open(measure, "EVENT1", "REC1")
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()
        markDone(oldTaskId)

        open(measure, "EVENT2", "REC2")

        val newItemId = itemIds().single { it != oldItemId }
        assertEquals(2, itemStatus(oldItemId))
        assertEquals(1, itemStatus(newItemId))
        assertEquals(1, taskStatus(oldTaskId))
        assertEquals(NurseTaskStatus.PENDING, taskStatus(taskIds(newItemId).single()))
        val snapshot = itemSnapshot(newItemId)
        assertEquals("ST", snapshot.freq)
        assertNull(snapshot.execLimit)
        assertEquals("EVENT2", snapshot.openEventId)
        assertEquals("REC2", snapshot.sourceRecordId)
        assertEquals(now, snapshot.sourceRecordTime)
        assertEquals(now, snapshot.sourceSubmitTime)
        assertNull(snapshot.nextPlanTime)
    }

    @Test
    fun `interval reassessment cancels the old pending instance and opens a new snapshot`() {
        val measure = measure(freq = "q2h", execLimit = 3)
        open(measure, "EVENT1", "REC1")
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()

        openWithTpl(
            measures = listOf(measure),
            eventId = "EVENT2",
            recordId = "REC2",
            actor = actor(now.plusSeconds(60)),
            freqOverrides = mapOf("PATROL" to "qd"),
            limitOverrides = mapOf("PATROL" to 1),
        )

        val newItemId = itemIds().single { it != oldItemId }
        assertEquals(2, itemStatus(oldItemId))
        assertEquals(NurseTaskStatus.CANCELLED, taskStatus(oldTaskId))
        assertEquals(1, itemStatus(newItemId))
        assertEquals(NurseTaskStatus.PENDING, taskStatus(taskIds(newItemId).single()))
        val snapshot = itemSnapshot(newItemId)
        assertEquals("QD", snapshot.freq)
        assertEquals(1, snapshot.execLimit)
        assertEquals("EVENT2", snapshot.openEventId)
        assertEquals("REC2", snapshot.sourceRecordId)
    }

    @Test
    fun `preserve active reassessment keeps instance configuration task and rolling watermark`() {
        val measure = measure(freq = "q2h", execLimit = 3)
        open(measure, "EVENT1", "REC1")
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()
        val before = itemSnapshot(oldItemId)

        openWithTpl(
            measures = listOf(measure),
            eventId = "EVENT2",
            recordId = "REC2",
            actor = actor(now.plusSeconds(60)),
            freqOverrides = mapOf("PATROL" to "qd"),
            limitOverrides = mapOf("PATROL" to 1),
            preserveActive = true,
        )

        assertEquals(listOf(oldItemId), itemIds())
        assertEquals(listOf(oldTaskId), taskIds(oldItemId))
        assertEquals(1, itemStatus(oldItemId))
        assertEquals(NurseTaskStatus.PENDING, taskStatus(oldTaskId))
        assertEquals(before, itemSnapshot(oldItemId))
    }

    @Test
    fun `preserve active reassessment appends a missing measure without stopping the existing one`() {
        val existing = measure(itemCode = "A", freq = "q2h", execLimit = 3)
        val added = measure(itemCode = "B", freq = "ST", execLimit = null)
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(existing, added))
        openWithTpl(listOf(existing, added), "EVENT1", "REC1", actor(now), listOf("A"))
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()

        openWithTpl(
            measures = listOf(existing, added),
            eventId = "EVENT2",
            recordId = "REC2",
            actor = actor(now.plusSeconds(60)),
            selectedCodes = listOf("A", "B"),
            preserveActive = true,
        )

        val activeIds = itemIds().filter { itemStatus(it) == 1 }
        assertEquals(2, activeIds.size)
        assertEquals(oldItemId, activeIds.single { itemCode(it) == "A" })
        assertEquals(listOf(oldTaskId), taskIds(oldItemId))
        val addedId = activeIds.single { itemCode(it) == "B" }
        assertEquals("ST", itemSnapshot(addedId).freq)
        assertEquals(NurseTaskStatus.PENDING, taskStatus(taskIds(addedId).single()))
    }

    @Test
    fun `archived auto action defers optional measures and preserves active defaults before confirmation`() {
        val defaultItem = measure(itemCode = "A", freq = "q2h", execLimit = 3)
        val optionalItem = measure(itemCode = "B", freq = "ST", execLimit = null, autoExec = false)
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(defaultItem, optionalItem))
        openWithTpl(listOf(defaultItem, optionalItem), "EVENT1", "REC1", actor(now), listOf("A"))
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()

        applyAuto(TPL_CODE, "EVENT2", "REC2", actor(now.plusSeconds(60)), listOf("A", "B"), status = 2)

        assertEquals(listOf(oldItemId), itemIds())
        assertEquals(listOf(oldTaskId), taskIds(oldItemId))
        assertEquals(1, itemStatus(oldItemId))
        assertEquals(NurseTaskStatus.PENDING, taskStatus(oldTaskId))
    }

    @Test
    fun `non archived explicit action still replaces kept measures and stops measures outside its scope`() {
        val kept = measure(itemCode = "A", freq = "q2h", execLimit = 3)
        val removed = measure(itemCode = "B", freq = "ST", execLimit = null)
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(kept, removed))
        openWithTpl(listOf(kept, removed), "EVENT1", "REC1", actor(now), listOf("A", "B"))
        val oldKeptId = itemIds().single { itemCode(it) == "A" }
        val removedId = itemIds().single { itemCode(it) == "B" }

        val reassessmentActor = actor(now.plusSeconds(60))
        action.applyTplAuto(
            tplCode = TPL_CODE,
            action = CareFlowAction(
                type = CareFlowActionTypes.APPLY_TPL,
                raw = mapOf("tpl" to TPL_CODE, "items" to listOf("A")),
            ),
            rule = testRule(),
            ctx = eventContext("EVENT2", "REC2", reassessmentActor).copy(
                source = TriggerSource.HisInbound(
                    eventCode = "RISK_REASSESS",
                    eventId = "EVENT2",
                    category = "VISIT",
                    fields = emptyMap(),
                    payloadJson = null,
                    at = reassessmentActor.at,
                ),
            ),
            actor = reassessmentActor,
        )

        assertEquals(2, itemStatus(oldKeptId))
        assertEquals(2, itemStatus(removedId))
        assertEquals(listOf("A"), itemIds().filter { itemStatus(it) == 1 }.map { itemCode(it) })
    }

    @Test
    fun `interval reassessment replaces the instance but completed task still exhausts the limit`() {
        val measure = measure(freq = "q2h", execLimit = 1)
        open(measure, "EVENT1", "REC1")
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()
        markDone(oldTaskId)

        open(measure, "EVENT2", "REC2")

        val newItemId = itemIds().single { it != oldItemId }
        assertEquals(2, itemStatus(oldItemId))
        assertEquals(1, itemStatus(newItemId))
        assertEquals(1, taskStatus(oldTaskId))
        assertTrue(taskIds(newItemId).isEmpty())
        assertNull(itemSnapshot(newItemId).nextPlanTime)
        assertEquals(1, items.countGeneratedTasks(CURE_NO, TPL_CODE, measure.itemCode))
    }

    @Test
    fun `cancelling the old pending task releases the cumulative interval limit`() {
        val measure = measure(freq = "q2h", execLimit = 1)
        open(measure, "EVENT1", "REC1")
        val oldItemId = itemIds().single()
        val oldTaskId = taskIds(oldItemId).single()

        open(measure, "EVENT2", "REC2")

        val newItemId = itemIds().single { it != oldItemId }
        assertEquals(2, itemStatus(oldItemId))
        assertEquals(NurseTaskStatus.CANCELLED, taskStatus(oldTaskId))
        assertEquals(NurseTaskStatus.PENDING, taskStatus(taskIds(newItemId).single()))
        assertEquals(1, items.countGeneratedTasks(CURE_NO, TPL_CODE, measure.itemCode))
    }

    @Test
    fun `generated quota counts every task state except unexecuted cancellation`() {
        val measure = measure(freq = "q2h", execLimit = 5)
        open(measure, "EVENT1", "REC1")
        val itemId = itemIds().single()
        val counted = listOf(
            NurseTaskStatus.PENDING,
            NurseTaskStatus.DONE,
            NurseTaskStatus.DONE_CANCELLED,
            NurseTaskStatus.SKIP,
            NurseTaskStatus.NOT_REQUIRED,
        )
        counted.forEachIndexed { index, status ->
            jdbc.update(
                "INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES (?, ?, ?)",
                "HIST_$index",
                itemId,
                status,
            )
        }
        jdbc.update(
            "INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES (?, ?, ?)",
            "CANCELLED",
            itemId,
            NurseTaskStatus.CANCELLED,
        )

        assertEquals(6, items.countGeneratedTasks(CURE_NO, TPL_CODE, measure.itemCode))
    }

    @Test
    fun `same source event opens same coded measure independently in different templates`() {
        val measure = measure(freq = "ST", execLimit = null)
        whenever(templates.findTplName(OTHER_TPL_CODE)).thenReturn("其他护理")
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(measure))
        whenever(templates.listTplItems(OTHER_TPL_CODE)).thenReturn(listOf(measure))
        val actor = actor(now)

        val firstPlan = applyAuto(TPL_CODE, "EVENT1", "REC1", actor)
        val secondPlan = applyAuto(OTHER_TPL_CODE, "EVENT1", "REC1", actor)

        assertEquals(2, itemIds().size)
        assertEquals(2, itemIds().map { taskIds(it).single() }.toSet().size)
        assertEquals(setOf(firstPlan, secondPlan), itemIds().map { planId(it) }.toSet())
        val snapshots = itemIds().map { itemSnapshot(it) }
        assertEquals(setOf("REC1"), snapshots.map { it.sourceRecordId }.toSet())
        assertEquals(setOf("EVENT1"), snapshots.map { it.openEventId }.toSet())
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(1) FROM lmn_care_open_event", Int::class.javaObjectType))
    }

    @Test
    fun `same open event is idempotent for item task and event plan binding`() {
        val measure = measure(freq = "q2h", execLimit = 2)
        val actor = actor(now)
        val firstClaim = openEvents.claim("EVENT1", CareOpenEventJdbcRepository.Kind.AUTO, CURE_NO, TPL_CODE, now)
        assertTrue(firstClaim.created)

        val firstPlan = open(measure, "EVENT1", "REC1", actor)
        val itemId = itemIds().single()
        val taskId = taskIds(itemId).single()
        val secondPlan = open(measure, "EVENT1", "REC1", actor)
        val secondClaim = openEvents.claim("EVENT1", CareOpenEventJdbcRepository.Kind.AUTO, CURE_NO, TPL_CODE, now)

        assertEquals(firstPlan, secondPlan)
        assertFalse(secondClaim.created)
        assertEquals(firstPlan, secondClaim.row.planId)
        assertEquals(listOf(itemId), itemIds())
        assertEquals(listOf(taskId), taskIds(itemId))
    }

    @Test
    fun `long his event id is stored without truncation`() {
        val eventId = "MOCK-" + "a".repeat(120)
        val claim = openEvents.claim(eventId, CareOpenEventJdbcRepository.Kind.AUTO, CURE_NO, TPL_CODE, now)

        assertTrue(claim.created)
        assertEquals(eventId, openEvents.find(eventId, CareOpenEventJdbcRepository.Kind.AUTO, CURE_NO, TPL_CODE)?.openEventId)
    }

    @Test
    fun `open event id over schema limit fails before insert`() {
        val eventId = "a".repeat(CareOpenEventJdbcRepository.MAX_OPEN_EVENT_ID_LENGTH + 1)

        assertThrows(IllegalArgumentException::class.java) {
            openEvents.claim(eventId, CareOpenEventJdbcRepository.Kind.AUTO, CURE_NO, TPL_CODE, now)
        }
        assertTrue(jdbc.queryForList("SELECT open_event_id FROM lmn_care_open_event", String::class.java).isEmpty())
    }

    @Test
    fun `discharged visit rejects new measure without creating item or task`() {
        val measure = measure(freq = "ST", execLimit = null)
        jdbc.update("INSERT INTO lmn_visit(cure_no, status) VALUES (?, ?)", CURE_NO, "OUT")

        assertThrows(BizException::class.java) {
            open(measure, "EVENT1", "REC1")
        }

        assertTrue(itemIds().isEmpty())
        assertTrue(jdbc.queryForList("SELECT id FROM lmn_nurse_task", String::class.java).isEmpty())
    }

    @Test
    fun `opening after concurrent discharge transaction sees closed visit`() {
        val measure = measure(freq = "ST", execLimit = null)
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(measure))
        jdbc.update("INSERT INTO lmn_visit(cure_no, status) VALUES (?, ?)", CURE_NO, "IN")
        val visitLocked = CountDownLatch(1)
        val releaseVisit = CountDownLatch(1)
        val openingStarted = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val discharge = pool.submit {
                tx.execute {
                    jdbc.update("UPDATE lmn_visit SET status='OUT' WHERE cure_no=?", CURE_NO)
                    visitLocked.countDown()
                    releaseVisit.await(10, TimeUnit.SECONDS)
                }
            }
            assertTrue(visitLocked.await(10, TimeUnit.SECONDS))
            val opening = pool.submit<BizException?> {
                openingStarted.countDown()
                tx.execute {
                    try {
                        openWithTpl(listOf(measure), "EVENT1", "REC1", actor(now))
                        null
                    } catch (ex: BizException) {
                        ex
                    }
                }
            }
            assertTrue(openingStarted.await(10, TimeUnit.SECONDS))
            releaseVisit.countDown()
            discharge.get(10, TimeUnit.SECONDS)

            assertTrue(opening.get(10, TimeUnit.SECONDS) is BizException)
            assertTrue(itemIds().isEmpty())
        } finally {
            releaseVisit.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `concurrent reassessment serializes plan and keeps one active task within limit`() {
        val measure = measure(freq = "q2h", execLimit = 1)
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(measure))
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val futures = listOf("EVENT1", "EVENT2").map { eventId ->
                pool.submit<String> {
                    start.await()
                    tx.execute { openWithTpl(listOf(measure), eventId, "REC_$eventId", actor(now)) }
                }
            }
            start.countDown()
            val planIds = futures.map { it.get(10, TimeUnit.SECONDS) }

            assertEquals(1, planIds.toSet().size)
            assertEquals(1, itemIds().count { itemStatus(it) == 1 })
            assertEquals(2, itemIds().size)
            val statuses = jdbc.queryForList("SELECT status FROM lmn_nurse_task", Int::class.javaObjectType)
            assertEquals(setOf(NurseTaskStatus.CANCELLED, NurseTaskStatus.PENDING), statuses.toSet())
            assertEquals(1, items.countGeneratedTasks(CURE_NO, TPL_CODE, measure.itemCode))
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `concurrent same event remains idempotent for item and task`() {
        val measure = measure(freq = "ST", execLimit = null)
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(measure))
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val futures = List(2) {
                pool.submit<String> {
                    start.await()
                    tx.execute { openWithTpl(listOf(measure), "EVENT1", "REC1", actor(now)) }
                }
            }
            start.countDown()
            val planIds = futures.map { it.get(10, TimeUnit.SECONDS) }

            assertEquals(1, planIds.toSet().size)
            assertEquals(1, itemIds().size)
            assertEquals(1, taskIds(itemIds().single()).size)
        } finally {
            pool.shutdownNow()
        }
    }

    private fun open(
        measure: CareTplItemDef,
        eventId: String,
        recordId: String,
        actor: AuditActor = actor(now),
    ): String {
        whenever(templates.listTplItems(TPL_CODE)).thenReturn(listOf(measure))
        return openWithTpl(listOf(measure), eventId, recordId, actor)
    }

    private fun openWithTpl(
        measures: List<CareTplItemDef>,
        eventId: String,
        recordId: String,
        actor: AuditActor,
        selectedCodes: List<String> = measures.map { it.itemCode },
        freqOverrides: Map<String, String> = emptyMap(),
        limitOverrides: Map<String, Int> = emptyMap(),
        preserveActive: Boolean = false,
    ): String {
        val source = TriggerSource.Sheet(
            sheetCode = "RISK_FALL",
            sheetName = "跌倒评估",
            sheetCategory = "RISK",
            recordId = recordId,
            eventId = eventId,
            score = null,
            recordTime = actor.at,
            submitTime = actor.at,
            signTime = actor.at,
            status = 1,
            signerId = actor.empNo,
            signerName = actor.name,
            details = emptyMap(),
            qc = emptyMap(),
            at = actor.at,
        )
        return action.openTpl(
            tplCode = TPL_CODE,
            then = CareThenAction(addTpl = TPL_CODE, items = selectedCodes, reason = "测试复评"),
            rule = CareRuleDef(
                code = "TEST_RULE",
                name = "测试规则",
                sourceType = "SHEET",
                sourceCode = "RISK_FALL",
                enabled = 1,
                priority = 1,
                wardScope = "*",
                branchesJson = "[]",
            ),
            ctx = CareEventContext(
                source = source,
                patientId = "P1",
                visitId = "V1",
                cureNo = CURE_NO,
                wardCode = "W1",
                operatorEmpNo = actor.empNo,
                operatorName = actor.name,
            ),
            actor = actor,
            freqOverrides = freqOverrides,
            limitOverrides = limitOverrides,
            preserveActive = preserveActive,
        )
    }

    private fun applyAuto(
        tplCode: String,
        eventId: String,
        recordId: String,
        actor: AuditActor,
        itemCodes: List<String> = listOf("PATROL"),
        status: Int = 1,
    ): String? = action.applyTplAuto(
        tplCode = tplCode,
        action = CareFlowAction(
            type = CareFlowActionTypes.APPLY_TPL,
            raw = mapOf("tpl" to tplCode, "items" to itemCodes),
        ),
        rule = testRule(),
        ctx = eventContext(eventId, recordId, actor, status),
        actor = actor,
    ).planId

    private fun eventContext(eventId: String, recordId: String, actor: AuditActor, status: Int = 1) = CareEventContext(
        source = TriggerSource.Sheet(
            sheetCode = "RISK_FALL",
            sheetName = "跌倒评估",
            sheetCategory = "RISK",
            recordId = recordId,
            eventId = eventId,
            score = null,
            recordTime = actor.at,
            submitTime = actor.at,
            signTime = actor.at,
            status = status,
            signerId = actor.empNo,
            signerName = actor.name,
            details = emptyMap(),
            qc = emptyMap(),
            at = actor.at,
        ),
        patientId = "P1",
        visitId = "V1",
        cureNo = CURE_NO,
        wardCode = "W1",
        operatorEmpNo = actor.empNo,
        operatorName = actor.name,
    )

    private fun testRule() = CareRuleDef(
        code = "TEST_RULE",
        name = "测试规则",
        sourceType = "SHEET",
        sourceCode = "RISK_FALL",
        enabled = 1,
        priority = 1,
        wardScope = "*",
        branchesJson = "[]",
    )

    private fun measure(
        freq: String,
        execLimit: Int?,
        itemCode: String = "PATROL",
        autoExec: Boolean = true,
    ) = CareTplItemDef(
        itemCode = itemCode,
        itemName = "巡视 $itemCode",
        freq = freq,
        sortNo = 10,
        execType = CareMeasureExecTypes.PATROL,
        autoExec = autoExec,
        execLimit = execLimit,
    )

    private fun actor(at: Instant) = AuditActor(empNo = "N1", name = "护士", at = at)

    private fun itemIds(): List<String> =
        jdbc.queryForList("SELECT id FROM lmn_care_item ORDER BY id", String::class.java).map { requireNotNull(it) }

    private fun taskIds(itemId: String): List<String> =
        jdbc.queryForList("SELECT id FROM lmn_nurse_task WHERE care_item_id=? ORDER BY id", String::class.java, itemId)
            .map { requireNotNull(it) }

    private fun planId(itemId: String): String =
        jdbc.queryForObject("SELECT plan_id FROM lmn_care_item WHERE id=?", String::class.java, itemId)!!

    private fun itemCode(itemId: String): String =
        jdbc.queryForObject("SELECT item_code FROM lmn_care_item WHERE id=?", String::class.java, itemId)!!

    private fun itemStatus(itemId: String): Int =
        jdbc.queryForObject("SELECT status FROM lmn_care_item WHERE id=?", Int::class.javaObjectType, itemId)!!

    private fun taskStatus(taskId: String): Int =
        jdbc.queryForObject("SELECT status FROM lmn_nurse_task WHERE id=?", Int::class.javaObjectType, taskId)!!

    private fun markDone(taskId: String) {
        jdbc.update("UPDATE lmn_nurse_task SET status=1, list_open=0 WHERE id=?", taskId)
    }

    private fun itemSnapshot(itemId: String): ItemSnapshot = jdbc.query(
        "SELECT freq, exec_limit, open_event_id, source_record_id, source_record_time, source_submit_time, next_plan_time FROM lmn_care_item WHERE id=?",
        { rs, _ ->
            ItemSnapshot(
                freq = rs.getString("freq"),
                execLimit = rs.getObject("exec_limit") as Int?,
                openEventId = rs.getString("open_event_id"),
                sourceRecordId = rs.getString("source_record_id"),
                sourceRecordTime = rs.getTimestamp("source_record_time")?.toInstant(),
                sourceSubmitTime = rs.getTimestamp("source_submit_time")?.toInstant(),
                nextPlanTime = rs.getTimestamp("next_plan_time"),
            )
        },
        itemId,
    ).single()

    private data class ItemSnapshot(
        val freq: String?,
        val execLimit: Int?,
        val openEventId: String?,
        val sourceRecordId: String?,
        val sourceRecordTime: Instant?,
        val sourceSubmitTime: Instant?,
        val nextPlanTime: Timestamp?,
    )

    private companion object {
        const val TPL_CODE = "FALL_CARE"
        const val OTHER_TPL_CODE = "PRESSURE_CARE"
        const val CURE_NO = "C1"
    }
}
