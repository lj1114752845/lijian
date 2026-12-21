package com.ljq.nursing.modules.care.infra.roll

import com.ljq.nursing.common.exception.BizException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/** 护理措施到点滚动：读取生效计划与模板快照，推进措施水位。 */
@Repository
class CareRollJdbcRepository(
    private val jdbc: JdbcTemplate,
) {
    data class RollItem(
        val id: String,
        val cureNo: String,
        val tplCode: String,
        val patientId: String,
        val visitId: String?,
        val itemCode: String,
        val title: String,
        val freq: String?,
        val nextPlanTime: Instant,
        val stopTime: Instant?,
        val sourceRuleCode: String?,
        val sourceSheetCode: String?,
        val sourceRecordId: String?,
        val execLimit: Int?,
        val evidenceReqs: String?,
        val beforeComplete: String?,
    )

    private val rollSelect = """
        SELECT i.id, p.cure_no, p.tpl_code, p.patient_id, p.visit_id, i.item_code, i.item_name,
            IFNULL(i.freq, 'q2h') AS freq,
            i.next_plan_time, i.stop_time,
            i.source_rule_code, p.source_sheet_code, i.source_record_id,
            i.exec_limit, t.evidence_reqs, t.before_complete
        FROM lmn_care_item i
        INNER JOIN lmn_care_plan p ON p.id = i.plan_id
        LEFT JOIN lmn_care_tpl_item t ON t.tpl_code = p.tpl_code AND t.item_code = i.item_code AND t.enabled = 1
    """.trimIndent()

    fun findDueItems(now: Instant, afterId: String?, limit: Int): List<RollItem> {
        val sql = StringBuilder(rollSelect).append('\n').append(
            """
            WHERE i.status = 1
                AND p.status = 1
                AND i.next_plan_time IS NOT NULL
                AND (i.stop_time IS NULL OR i.stop_time > ?)
                AND i.next_plan_time <= ?
            """.trimIndent(),
        )
        val args = mutableListOf<Any>(Timestamp.from(now), Timestamp.from(now))
        val cursor = afterId?.trim()?.takeIf { it.isNotEmpty() }
        if (cursor != null) {
            sql.append(" AND i.id > ?")
            args.add(cursor)
        }
        sql.append(" ORDER BY i.id LIMIT ?")
        args.add(limit)
        return jdbc.query(sql.toString(), { rs, _ -> mapRoll(rs) }, *args.toTypedArray())
    }

    /** 先锁计划再锁措施，重读到最新快照；已被复评/出院停用的旧措施直接跳过。 */
    fun lockDueItemById(itemId: String, now: Instant): RollItem? {
        val planId = jdbc.queryForObject(
            "SELECT plan_id FROM lmn_care_item WHERE id=?",
            String::class.java,
            itemId.trim(),
        ) ?: return null
        jdbc.query(
            "SELECT id FROM lmn_care_plan WHERE id=? FOR UPDATE",
            { rs, _ -> rs.getString("id") },
            planId,
        )
        return jdbc.query(
            """
            $rollSelect
            WHERE i.id=? AND i.status=1 AND p.status=1
                AND i.next_plan_time IS NOT NULL
                AND (i.stop_time IS NULL OR i.stop_time > ?)
                AND i.next_plan_time <= ?
            FOR UPDATE
            """.trimIndent(),
            { rs, _ -> mapRoll(rs) },
            itemId.trim(),
            Timestamp.from(now),
            Timestamp.from(now),
        ).firstOrNull()
    }

    private fun mapRoll(rs: java.sql.ResultSet): RollItem =
        RollItem(
            id = rs.getString("id"),
            cureNo = rs.getString("cure_no"),
            tplCode = rs.getString("tpl_code"),
            patientId = rs.getString("patient_id"),
            visitId = rs.getString("visit_id"),
            itemCode = rs.getString("item_code"),
            title = rs.getString("item_name"),
            freq = rs.getString("freq"),
            nextPlanTime = rs.getTimestamp("next_plan_time")?.toInstant()
                ?: throw BizException.conflict("任务缺少下次计划时间：id=${rs.getString("id")}"),
            stopTime = rs.getTimestamp("stop_time")?.toInstant(),
            sourceRuleCode = rs.getString("source_rule_code"),
            sourceSheetCode = rs.getString("source_sheet_code"),
            sourceRecordId = rs.getString("source_record_id"),
            execLimit = (rs.getObject("exec_limit") as? Number)?.toInt(),
            evidenceReqs = rs.getString("evidence_reqs"),
            beforeComplete = rs.getString("before_complete"),
        )

    fun updateNextPlanTime(itemId: String, nextPlanTime: Instant?, at: Instant): Int =
        jdbc.update(
            """
            UPDATE lmn_care_item SET next_plan_time = ?,
                update_time = ?, update_by = 'SYSTEM', update_name = '任务滚动'
            WHERE id = ? AND status = 1
                AND plan_id IN (SELECT id FROM lmn_care_plan WHERE status = 1)
            """.trimIndent(),
            nextPlanTime?.let { Timestamp.from(it) },
            Timestamp.from(at),
            itemId,
        )
}
