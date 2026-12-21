package com.ljq.nursing.modules.care.infra.roll

import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CareRollJdbcRepositoryTest {

    @Mock
    lateinit var jdbc: JdbcTemplate

    private val now = Instant.parse("2026-10-02T14:28:00Z")

    @Test
    fun `due query joins active plan and enabled template item`() {
        whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any(), any(), any()))
            .thenReturn(emptyList())

        CareRollJdbcRepository(jdbc).findDueItems(now, null, 200)

        val invocation = Mockito.mockingDetails(jdbc).invocations.single()
        val sql = invocation.arguments[0] as String
        assertTrue(sql.contains("FROM lmn_care_item i"), sql)
        assertTrue(sql.contains("INNER JOIN lmn_care_plan p ON p.id = i.plan_id"), sql)
        assertTrue(sql.contains("LEFT JOIN lmn_care_tpl_item t"), sql)
        assertTrue(sql.contains("p.tpl_code"), sql)
        assertTrue(sql.contains("t.enabled = 1\nWHERE i.status = 1"), sql)
        assertTrue(sql.contains("i.status = 1"), sql)
        assertTrue(sql.contains("p.status = 1"), sql)
        assertTrue(sql.contains("i.next_plan_time <= ?"), sql)
        assertTrue(sql.contains("ORDER BY i.id LIMIT ?"), sql)
        assertEquals(
            listOf(Timestamp.from(now), Timestamp.from(now), 200),
            invocation.arguments.drop(2),
        )
    }

    @Test
    fun `due query trims cursor and binds it before limit`() {
        whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any(), any(), any(), any()))
            .thenReturn(emptyList())

        CareRollJdbcRepository(jdbc).findDueItems(now, "  I100  ", 200)

        val invocation = Mockito.mockingDetails(jdbc).invocations.single()
        val sql = invocation.arguments[0] as String
        assertTrue(sql.contains("AND i.id > ?"), sql)
        assertEquals(
            listOf(Timestamp.from(now), Timestamp.from(now), "I100", 200),
            invocation.arguments.drop(2),
        )
    }

    @Test
    fun `due row maps plan source and template snapshot`() {
        whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any(), any(), any()))
            .thenReturn(emptyList())
        CareRollJdbcRepository(jdbc).findDueItems(now, null, 200)
        @Suppress("UNCHECKED_CAST")
        val mapper = Mockito.mockingDetails(jdbc).invocations.single().arguments[1] as RowMapper<CareRollJdbcRepository.RollItem>
        val rs = mock<ResultSet>()
        whenever(rs.getString("id")).thenReturn("I1")
        whenever(rs.getString("cure_no")).thenReturn("C1")
        whenever(rs.getString("tpl_code")).thenReturn("FALL_CARE")
        whenever(rs.getString("patient_id")).thenReturn("P1")
        whenever(rs.getString("visit_id")).thenReturn("V1")
        whenever(rs.getString("item_code")).thenReturn("PATROL")
        whenever(rs.getString("item_name")).thenReturn("巡视")
        whenever(rs.getString("freq")).thenReturn("q2h")
        whenever(rs.getTimestamp("next_plan_time")).thenReturn(Timestamp.from(now))
        whenever(rs.getTimestamp("stop_time")).thenReturn(null)
        whenever(rs.getString("source_rule_code")).thenReturn("RULE1")
        whenever(rs.getString("source_sheet_code")).thenReturn("SHEET1")
        whenever(rs.getString("source_record_id")).thenReturn("REC1")
        whenever(rs.getObject("exec_limit")).thenReturn(3)
        whenever(rs.getString("evidence_reqs")).thenReturn("[]")
        whenever(rs.getString("before_complete")).thenReturn("[]")

        val row = mapper.mapRow(rs, 0)

        assertEquals("I1", row.id)
        assertEquals("C1", row.cureNo)
        assertEquals("FALL_CARE", row.tplCode)
        assertEquals("P1", row.patientId)
        assertEquals("V1", row.visitId)
        assertEquals("PATROL", row.itemCode)
        assertEquals("巡视", row.title)
        assertEquals("q2h", row.freq)
        assertEquals(now, row.nextPlanTime)
        assertNull(row.stopTime)
        assertEquals("RULE1", row.sourceRuleCode)
        assertEquals("SHEET1", row.sourceSheetCode)
        assertEquals("REC1", row.sourceRecordId)
        assertEquals(3, row.execLimit)
        assertEquals("[]", row.evidenceReqs)
        assertEquals("[]", row.beforeComplete)
    }

    @Test
    fun `due row rejects missing next plan time`() {
        whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any(), any(), any()))
            .thenReturn(emptyList())
        CareRollJdbcRepository(jdbc).findDueItems(now, null, 200)
        @Suppress("UNCHECKED_CAST")
        val mapper = Mockito.mockingDetails(jdbc).invocations.single().arguments[1] as RowMapper<CareRollJdbcRepository.RollItem>
        val rs = mock<ResultSet>()
        whenever(rs.getString("id")).thenReturn("I1")
        whenever(rs.getString("cure_no")).thenReturn("C1")
        whenever(rs.getString("tpl_code")).thenReturn("FALL_CARE")
        whenever(rs.getString("patient_id")).thenReturn("P1")
        whenever(rs.getString("item_code")).thenReturn("PATROL")
        whenever(rs.getString("item_name")).thenReturn("巡视")
        whenever(rs.getTimestamp("next_plan_time")).thenReturn(null)

        assertThrows(BizException::class.java) { mapper.mapRow(rs, 0) }
    }

    @Test
    fun `watermark update binds nullable next time and system audit fields`() {
        val repo = CareRollJdbcRepository(jdbc)

        repo.updateNextPlanTime("I1", null, now)

        val invocation = Mockito.mockingDetails(jdbc).invocations.single()
        val sql = invocation.arguments[0] as String
        assertTrue(sql.contains("UPDATE lmn_care_item SET next_plan_time = ?"), sql)
        assertTrue(sql.contains("WHERE id = ? AND status = 1"), sql)
        assertTrue(sql.contains("plan_id IN (SELECT id FROM lmn_care_plan WHERE status = 1)"), sql)
        assertTrue(sql.contains("update_by = 'SYSTEM'"), sql)
        assertNull(invocation.arguments[1])
        assertEquals(Timestamp.from(now), invocation.arguments[2])
        assertEquals("I1", invocation.arguments[3])
    }
}
