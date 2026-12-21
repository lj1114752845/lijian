package com.ljq.nursing.modules.nursetask.infra

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository.RollItem
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NurseTaskRollWriterTest {

    @Mock
    lateinit var jdbc: JdbcTemplate

    private val mapper = jacksonObjectMapper()
    private val now = Instant.parse("2026-10-02T14:28:00Z")

    @Test
    fun `count query aggregates pending and done by encounter template and measure`() {
        whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any(), any(), any()))
            .thenReturn(emptyList())
        val first = rollItem("I1")
        val second = rollItem("I2")

        val counts = NurseTaskRollWriter(jdbc, mapper).countGeneratedByItems(listOf(first, second))

        assertEquals(mapOf("I1" to 0, "I2" to 0), counts)
        val invocation = Mockito.mockingDetails(jdbc).invocations.single()
        val sql = invocation.arguments[0] as String
        assertTrue(sql.contains("COUNT(1) AS generated_cnt"), sql)
        assertTrue(sql.contains("INNER JOIN lmn_care_item i ON i.id = t.care_item_id"), sql)
        assertTrue(sql.contains("INNER JOIN lmn_care_plan p ON p.id = i.plan_id"), sql)
        assertTrue(sql.contains("p.cure_no = ? AND p.tpl_code = ? AND i.item_code = ?"), sql)
        assertTrue(sql.contains("t.status IN (-1, 1, 4, 5, 6)"), sql)
        assertTrue(sql.contains("GROUP BY p.cure_no, p.tpl_code, i.item_code"), sql)
        assertEquals(
            listOf("C1", "FALL_CARE", "PATROL"),
            invocation.arguments.drop(2),
        )
    }

    @Test
    fun `origin query prefetches matching payloads newest first`() {
        whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any(), any()))
            .thenReturn(emptyList())

        NurseTaskRollWriter(jdbc, mapper).findOriginPayloads(listOf("I1", "I2"))

        val invocation = Mockito.mockingDetails(jdbc).invocations.single()
        val sql = invocation.arguments[0] as String
        assertTrue(sql.contains("payload LIKE '%qcOrigin%'"), sql)
        assertTrue(sql.contains("payload LIKE '%surgeryName%'"), sql)
        assertTrue(sql.contains("ORDER BY create_time DESC"), sql)
        assertTrue(sql.contains("WHERE care_item_id IN (?,?)"), sql)
        assertEquals(listOf("I1", "I2"), invocation.arguments.drop(2))
    }

    @Test
    fun `empty ids skip count and origin queries`() {
        val writer = NurseTaskRollWriter(jdbc, mapper)

        assertTrue(writer.countGeneratedByItems(emptyList()).isEmpty())
        assertTrue(writer.findOriginPayloads(emptyList()).isEmpty())
        verifyNoInteractions(jdbc)
    }

    @Test
    fun `empty tasks skip batch insert`() {
        val writer = NurseTaskRollWriter(jdbc, mapper)

        assertEquals(0, writer.insertAll(emptyList(), now))
        verifyNoInteractions(jdbc)
    }

    @Test
    fun `batch insert ignores duplicates and inherits only origin context keys`() {
        whenever(jdbc.batchUpdate(any<String>(), any<List<Array<Any?>>>()))
            .thenReturn(intArrayOf(1, 0))
        val writer = NurseTaskRollWriter(jdbc, mapper)
        val first = task(
            careItemId = "I1",
            originPayload = """{"qcOrigin":"QC1","surgeryName":"手术甲","surgeryId":9,"unrelated":"drop"}""",
        )
        val second = task(careItemId = "I2", originPayload = "not-json")

        val inserted = writer.insertAll(listOf(first, second), now)

        assertEquals(1, inserted)
        val sqlCaptor = argumentCaptor<String>()
        val batchCaptor = argumentCaptor<List<Array<Any?>>>()
        verify(jdbc).batchUpdate(sqlCaptor.capture(), batchCaptor.capture())
        val sql = sqlCaptor.firstValue
        assertTrue(sql.contains("INSERT IGNORE INTO lmn_nurse_task"), sql)
        assertTrue(sql.contains("FROM lmn_care_item i"), sql)
        assertTrue(sql.contains("INNER JOIN lmn_care_plan p ON p.id = i.plan_id"), sql)
        assertTrue(sql.contains("WHERE i.id = ? AND i.status = 1 AND p.status = 1"), sql)
        assertTrue(sql.contains("'CARE_RULE'"), sql)
        assertTrue(sql.contains("'TASK_ROLL'"), sql)
        assertFalse(sql.contains("SHEET_ARCHIVED"), sql)
        val batch = batchCaptor.firstValue
        assertEquals(2, batch.size)
        val args = batch.first()
        assertEquals("I1", args[1])
        assertEquals(NurseTaskTypes.PATROL, args[2])
        assertEquals("巡视", args[3])
        assertEquals("巡视", args[4])
        assertEquals("q2h", args[5])
        assertEquals(NurseTaskStatus.PENDING, args[6])
        assertEquals(1, args[7])
        assertEquals(Timestamp.from(now), args[8])
        assertEquals("P1", args[9])
        assertEquals("V1", args[10])
        assertEquals("C1", args[11])
        assertEquals(Timestamp.from(first.planTime), args[12])
        assertEquals(Timestamp.from(first.dueTime), args[13])
        assertEquals("REC1", args[14])
        assertEquals("RULE1", args[15])
        assertEquals("SHEET1", args[16])
        assertEquals(Timestamp.from(now), args[18])
        assertEquals("I1", args[19])

        val payload = mapper.readTree(args[17] as String)
        assertEquals("QC1", payload.path("qcOrigin").asText())
        assertEquals("手术甲", payload.path("surgeryName").asText())
        assertEquals(9, payload.path("surgeryId").asInt())
        assertFalse(payload.has("unrelated"))
        assertTrue(payload.path("evidenceForms").isArray)
        assertTrue(payload.path("beforeComplete").isArray)

        val fallback = mapper.readTree(batch[1][17] as String)
        assertFalse(fallback.has("qcOrigin"))
        assertTrue(fallback.path("beforeComplete").isArray)
    }

    private fun rollItem(id: String) = RollItem(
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
        sourceSheetCode = "SHEET1",
        sourceRecordId = "REC1",
        execLimit = null,
        evidenceReqs = null,
        beforeComplete = null,
    )

    private fun task(careItemId: String, originPayload: String?) = NurseTaskRollWriter.RollTaskInsert(
        careItemId = careItemId,
        title = "巡视",
        freq = "q2h",
        patientId = "P1",
        visitId = "V1",
        cureNo = "C1",
        sourceRecordId = "REC1",
        sourceRuleCode = "RULE1",
        sourceSheetCode = "SHEET1",
        planTime = now,
        dueTime = now.plus(2, ChronoUnit.HOURS),
        evidenceReqs = """[{"name":"观察","requirePhoto":true}]""",
        beforeComplete = """[{"op":"scan","label":"腕带","expect":"pat.patientId"}]""",
        originPayload = originPayload,
    )
}
