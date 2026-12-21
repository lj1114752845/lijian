package com.ljq.nursing.modules.nursetask.infra

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.care.application.CareBeforeComplete
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository
import com.ljq.nursing.modules.nursetask.application.NURSE_TASK_SOURCE_EVENT_ROLL
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/** 护理任务滚动写路径：次数统计、来源载荷预取与幂等批量插入。 */
@Repository
class NurseTaskRollWriter(
    private val jdbc: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) {
    data class RollTaskInsert(
        val careItemId: String,
        val title: String,
        val freq: String?,
        val patientId: String,
        val visitId: String?,
        val cureNo: String,
        val sourceRecordId: String?,
        val sourceRuleCode: String?,
        val sourceSheetCode: String?,
        val planTime: Instant,
        val dueTime: Instant,
        val evidenceReqs: String?,
        val beforeComplete: String?,
        val originPayload: String?,
    )

    /** 按就诊 + 模板 + 措施累计未取消任务数，复评换实例不重置额度。 */
    fun countGeneratedByItems(items: Collection<CareRollJdbcRepository.RollItem>): Map<String, Int> {
        if (items.isEmpty()) return emptyMap()
        val keys = items.distinctBy { Triple(it.cureNo, it.tplCode, it.itemCode) }
        val conditions = keys.joinToString(" OR ") { "(p.cure_no = ? AND p.tpl_code = ? AND i.item_code = ?)" }
        val args = keys.flatMap { listOf(it.cureNo, it.tplCode, it.itemCode) }.toTypedArray()
        val counts = HashMap<String, Int>()
        jdbc.query(
            """
            SELECT p.cure_no, p.tpl_code, i.item_code, COUNT(1) AS generated_cnt
            FROM lmn_nurse_task t
            INNER JOIN lmn_care_item i ON i.id = t.care_item_id
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            WHERE ($conditions) AND t.status IN (${NurseTaskStatus.GENERATED_NOT_CANCELLED_SQL_IN})
            GROUP BY p.cure_no, p.tpl_code, i.item_code
            """.trimIndent(),
            { rs, _ ->
                counts["${rs.getString(1)}::${rs.getString(2)}::${rs.getString(3)}"] = rs.getInt(4)
            },
            *args,
        )
        return items.associate { item ->
            item.id to (counts["${item.cureNo}::${item.tplCode}::${item.itemCode}"] ?: 0)
        }
    }

    /** 每措施取最近一条带 qcOrigin/surgeryName 的任务，一次 IN 查询避免逐措施查。 */
    fun findOriginPayloads(ids: Collection<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val placeholders = ids.joinToString(",") { "?" }
        val out = LinkedHashMap<String, String>()
        jdbc.query(
            """
            SELECT care_item_id, payload FROM lmn_nurse_task
            WHERE care_item_id IN ($placeholders) AND payload IS NOT NULL
                AND (payload LIKE '%qcOrigin%' OR payload LIKE '%surgeryName%')
            ORDER BY create_time DESC
            """.trimIndent(),
            { rs, _ -> out.putIfAbsent(rs.getString(1), rs.getString(2)) },
            *ids.toTypedArray(),
        )
        return out
    }

    fun insertAll(tasks: Collection<RollTaskInsert>, now: Instant): Int {
        if (tasks.isEmpty()) return 0
        val nowTs = Timestamp.from(now)
        val batchArgs = tasks.map { task ->
            val payload = encodePayload(
                evidenceReqs = task.evidenceReqs,
                beforeComplete = task.beforeComplete,
                originPayload = task.originPayload,
            )
            arrayOf<Any?>(
                TimeOrderedUuid.next(),
                task.careItemId,
                NurseTaskTypes.PATROL,
                task.title,
                task.title,
                task.freq,
                NurseTaskStatus.PENDING,
                NurseTaskStatus.listOpenFlag(NurseTaskStatus.PENDING),
                Timestamp.from(task.planTime),
                task.patientId,
                task.visitId,
                task.cureNo,
                Timestamp.from(task.planTime),
                Timestamp.from(task.dueTime),
                task.sourceRecordId,
                task.sourceRuleCode,
                task.sourceSheetCode,
                payload,
                nowTs,
                task.careItemId,
            )
        }
        return jdbc.batchUpdate(
            """
            INSERT IGNORE INTO lmn_nurse_task (
                id, care_item_id, task_type, title, content, usage_text, freq, status,
                list_open, list_rank_time,
                patient_id, visit_id, cure_no, plan_time, due_time,
                source_type, source_ref_id,
                source_event, source_record_id, source_sub_code, sheet_code, payload,
                create_time, create_by, create_name
            )
            SELECT ?, ?, ?, ?, ?, '床旁巡视', ?, ?, ?, ?, ?, ?, ?, ?, ?,
                '${NurseTaskSourceTypes.CARE_RULE}', NULL, '$NURSE_TASK_SOURCE_EVENT_ROLL', ?, ?, ?, ?, ?, 'SYSTEM', '任务滚动'
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            WHERE i.id = ? AND i.status = 1 AND p.status = 1
            """.trimIndent(),
            batchArgs,
        ).sum()
    }

    /** 基础证据/前置扫码快照继承首任务的质控高危或手术来源上下文。 */
    private fun encodePayload(
        evidenceReqs: String?,
        beforeComplete: String?,
        originPayload: String?,
    ): String {
        val basePayload = CareBeforeComplete.encodeTaskPayload(
            evidenceReqs,
            beforeComplete,
            objectMapper,
        )
        val sample = originPayload ?: return basePayload
        return try {
            val origin = objectMapper.readTree(sample)
            val root = objectMapper.readTree(basePayload)
            if (!origin.isObject || !root.isObject) return basePayload
            for (key in ORIGIN_KEYS) {
                if (origin.has(key)) {
                    (root as ObjectNode).set<JsonNode>(key, origin.get(key))
                }
            }
            objectMapper.writeValueAsString(root)
        } catch (_: Exception) {
            basePayload
        }
    }

    private companion object {
        val ORIGIN_KEYS = listOf(
            "qcOrigin", "riskCaseId", "caseNo", "riskCode", "riskName", "measureId",
            "surgeryName", "surgeryId",
        )
    }
}
