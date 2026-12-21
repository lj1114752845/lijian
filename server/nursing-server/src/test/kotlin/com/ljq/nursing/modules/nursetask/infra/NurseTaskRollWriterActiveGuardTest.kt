package com.ljq.nursing.modules.nursetask.infra

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository
import org.h2.jdbcx.JdbcDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class NurseTaskRollWriterActiveGuardTest {

    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private lateinit var jdbc: JdbcTemplate
    private lateinit var writer: NurseTaskRollWriter
    private lateinit var careRoll: CareRollJdbcRepository

    @BeforeEach
    fun setUp() {
        val ds = JdbcDataSource().apply {
            setURL("jdbc:h2:mem:roll_guard_${UUID.randomUUID()};MODE=MySQL;DB_CLOSE_DELAY=-1")
            user = "sa"
            password = ""
        }
        jdbc = JdbcTemplate(ds)
        jdbc.execute(
            """
            CREATE TABLE lmn_care_plan (
                id VARCHAR(32) PRIMARY KEY,
                cure_no VARCHAR(64) NOT NULL,
                tpl_code VARCHAR(64) NOT NULL,
                status INT NOT NULL
            )
            """.trimIndent(),
        )
        jdbc.execute(
            """
            CREATE TABLE lmn_care_item (
                id VARCHAR(32) PRIMARY KEY,
                plan_id VARCHAR(32) NOT NULL,
                item_code VARCHAR(64) NOT NULL,
                status INT NOT NULL,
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
                source_record_id VARCHAR(32),
                source_sub_code VARCHAR(64),
                sheet_code VARCHAR(64),
                payload CLOB,
                create_time TIMESTAMP,
                create_by VARCHAR(64),
                create_name VARCHAR(100),
                CONSTRAINT uk_roll_task UNIQUE (care_item_id, plan_time)
            )
            """.trimIndent(),
        )
        jdbc.update("INSERT INTO lmn_care_plan (id, cure_no, tpl_code, status) VALUES ('P1', 'C1', 'FALL_CARE', 1)")
        jdbc.update(
            "INSERT INTO lmn_care_item (id, plan_id, item_code, status, next_plan_time) VALUES ('I1', 'P1', 'PATROL', 1, ?)",
            Timestamp.from(now),
        )
        writer = NurseTaskRollWriter(jdbc, jacksonObjectMapper())
        careRoll = CareRollJdbcRepository(jdbc)
    }

    @Test
    fun `roll insert and watermark reject an item stopped before the write`() {
        assertEquals(1, writer.insertAll(listOf(task(now)), now))
        assertEquals(1, careRoll.updateNextPlanTime("I1", now.plus(2, ChronoUnit.HOURS), now))

        jdbc.update("UPDATE lmn_care_item SET status=2, next_plan_time=NULL WHERE id='I1'")
        val later = now.plus(4, ChronoUnit.HOURS)

        assertEquals(0, writer.insertAll(listOf(task(later)), later))
        assertEquals(0, careRoll.updateNextPlanTime("I1", later.plus(2, ChronoUnit.HOURS), later))
        assertNull(jdbc.queryForObject("SELECT next_plan_time FROM lmn_care_item WHERE id='I1'", Timestamp::class.java))
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM lmn_nurse_task", Int::class.javaObjectType))
    }

    @Test
    fun `roll insert and watermark reject a stopped plan`() {
        jdbc.update("UPDATE lmn_care_plan SET status=2 WHERE id='P1'")

        assertEquals(0, writer.insertAll(listOf(task(now)), now))
        assertEquals(0, careRoll.updateNextPlanTime("I1", now.plus(2, ChronoUnit.HOURS), now))
        assertEquals(Timestamp.from(now), jdbc.queryForObject("SELECT next_plan_time FROM lmn_care_item WHERE id='I1'", Timestamp::class.java))
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM lmn_nurse_task", Int::class.javaObjectType))
    }

    @Test
    fun `cumulative generated count spans instances but excludes other keys and cancelled tasks`() {
        jdbc.update("INSERT INTO lmn_care_plan (id, cure_no, tpl_code, status) VALUES ('P2', 'C1', 'FALL_CARE', 1)")
        jdbc.update("INSERT INTO lmn_care_plan (id, cure_no, tpl_code, status) VALUES ('P3', 'C1', 'OTHER_CARE', 1)")
        jdbc.update("INSERT INTO lmn_care_item (id, plan_id, item_code, status) VALUES ('I2', 'P2', 'PATROL', 1)")
        jdbc.update("INSERT INTO lmn_care_item (id, plan_id, item_code, status) VALUES ('I3', 'P3', 'PATROL', 1)")
        jdbc.update("INSERT INTO lmn_care_item (id, plan_id, item_code, status) VALUES ('I4', 'P1', 'OTHER', 1)")
        jdbc.update("INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES ('T1', 'I1', 1)")
        jdbc.update("INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES ('T2', 'I1', -1)")
        jdbc.update("INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES ('T3', 'I2', -1)")
        jdbc.update("INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES ('TC', 'I2', 2)")
        jdbc.update("INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES ('TX', 'I3', 1)")
        jdbc.update("INSERT INTO lmn_nurse_task (id, care_item_id, status) VALUES ('TY', 'I4', 1)")

        val counts = writer.countGeneratedByItems(listOf(rollItem("I1"), rollItem("I2")))

        assertEquals(mapOf("I1" to 3, "I2" to 3), counts)
    }

    private fun rollItem(id: String) = CareRollJdbcRepository.RollItem(
        id = id,
        cureNo = "C1",
        tplCode = "FALL_CARE",
        patientId = "P1",
        visitId = "V1",
        itemCode = "PATROL",
        title = "巡视",
        freq = "q2h",
        nextPlanTime = now,
        stopTime = null,
        sourceRuleCode = "RULE1",
        sourceSheetCode = null,
        sourceRecordId = null,
        execLimit = null,
        evidenceReqs = null,
        beforeComplete = null,
    )

    private fun task(planTime: Instant) = NurseTaskRollWriter.RollTaskInsert(
        careItemId = "I1",
        title = "巡视",
        freq = "q2h",
        patientId = "P1",
        visitId = "V1",
        cureNo = "ZY1",
        sourceRecordId = null,
        sourceRuleCode = "RULE1",
        sourceSheetCode = null,
        planTime = planTime,
        dueTime = planTime.plus(2, ChronoUnit.HOURS),
        evidenceReqs = null,
        beforeComplete = null,
        originPayload = null,
    )
}
