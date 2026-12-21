package com.ljq.nursing.modules.care.infra.item

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/** 护理计划措施实例的查询、激活、插入与停用。 */
@Repository
class CarePlanItemJdbcRepository(
    private val jdbc: JdbcTemplate,
    private val tasks: NurseTaskJdbcRepository,
    private val plans: CarePlanJdbcRepository,
) {
    fun stopItemsByPlan(planId: String, actor: AuditActor) {
        lockPlan(planId)
        val now = Timestamp.from(actor.at)
        jdbc.update(
            """
                UPDATE lmn_care_item SET status=2, stop_time=?, next_plan_time=NULL,
                    update_time=?, update_by=?, update_name=?
                WHERE plan_id=? AND status=1
            """.trimIndent(),
            now, now, actor.empNo, actor.name, planId,
        )
    }

    fun listActiveItemIdsByCureNo(cureNo: String): List<String> =
        jdbc.query(
            """
                SELECT i.id
                FROM lmn_care_item i
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE p.cure_no = ? AND i.status = 1
                ORDER BY i.id
                FOR UPDATE
            """.trimIndent(),
            { rs, _ -> rs.getString("id") },
            cureNo.trim(),
        )

    fun stopActiveItemsByCureNo(cureNo: String, actor: AuditActor): Int {
        val now = Timestamp.from(actor.at)
        return jdbc.update(
            """
                UPDATE lmn_care_item SET status=2, stop_time=?, next_plan_time=NULL,
                    update_time=?, update_by=?, update_name=?
                WHERE status=1 AND plan_id IN (
                    SELECT id FROM lmn_care_plan WHERE cure_no=?
                )
            """.trimIndent(),
            now, now, actor.empNo, actor.name, cureNo.trim(),
        )
    }

    fun listActiveItemIds(planId: String): List<String> =
        jdbc.query("SELECT id FROM lmn_care_item WHERE plan_id=? AND status=1", { rs, _ ->
            rs.getString("id")
        }, planId)

    data class ActiveItemRef(
        val itemId: String,
        val itemCode: String,
        val sourceRecordId: String?,
        val sourceRecordTime: Instant?,
        val sourceSubmitTime: Instant?,
    )

    /** 本就诊某模板下全部生效中的措施（跨计划）。 */
    fun listActiveItemsForTpl(cureNo: String, tplCode: String): List<ActiveItemRef> =
        jdbc.query(
            """
                SELECT i.id, i.item_code, i.source_record_id, i.source_record_time, i.source_submit_time
                FROM lmn_care_item i
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE p.cure_no = ? AND p.tpl_code = ? AND i.status = 1
                ORDER BY i.id
            """.trimIndent(),
            { rs, _ ->
                ActiveItemRef(
                    itemId = rs.getString("id"),
                    itemCode = rs.getString("item_code"),
                    sourceRecordId = rs.getString("source_record_id"),
                    sourceRecordTime = rs.getTimestamp("source_record_time")?.toInstant(),
                    sourceSubmitTime = rs.getTimestamp("source_submit_time")?.toInstant(),
                )
            },
            cureNo.trim(),
            tplCode.trim(),
        )

    fun findActiveItemId(planId: String, itemCode: String): String? =
        jdbc.query(
            "SELECT id FROM lmn_care_item WHERE plan_id=? AND item_code=? AND status=1 LIMIT 1",
            { rs, _ -> rs.getString("id") },
            planId,
            itemCode,
        ).firstOrNull()

    data class CareItemRef(
        val itemId: String,
        val planId: String,
        val status: Int,
    )

    /**
     * 同就诊同模板同措施码：优先生效中，否则最近已停（跨计划；复评激活用）。
     * 避免「已有新生效行」时仍去碰旧停用行，或误把旧停用当最新。
     */
    fun findLatestItem(cureNo: String, tplCode: String, itemCode: String): CareItemRef? {
        val cure = cureNo.trim()
        val tpl = tplCode.trim()
        val code = itemCode.trim()
        val active = jdbc.query(
            """
                SELECT i.id, i.plan_id, i.status
                FROM lmn_care_item i
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE p.cure_no = ? AND p.tpl_code = ? AND i.item_code = ? AND i.status = 1
                ORDER BY COALESCE(i.update_time, i.create_time) DESC, i.id DESC
                LIMIT 1
            """.trimIndent(),
            { rs, _ ->
                CareItemRef(
                    itemId = rs.getString("id"),
                    planId = rs.getString("plan_id"),
                    status = rs.getInt("status"),
                )
            },
            cure, tpl, code,
        ).firstOrNull()
        if (active != null) return active
        return jdbc.query(
            """
                SELECT i.id, i.plan_id, i.status
                FROM lmn_care_item i
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE p.cure_no = ? AND p.tpl_code = ? AND i.item_code = ? AND i.status = 2
                ORDER BY COALESCE(i.stop_time, i.update_time, i.create_time) DESC, i.id DESC
                LIMIT 1
            """.trimIndent(),
            { rs, _ ->
                CareItemRef(
                    itemId = rs.getString("id"),
                    planId = rs.getString("plan_id"),
                    status = rs.getInt("status"),
                )
            },
            cure, tpl, code,
        ).firstOrNull()
    }

    /** 本就诊该模板下已停止的巡视措施码。 */
    fun listStoppedItemCodes(cureNo: String, tplCode: String): Set<String> {
        val out = LinkedHashSet<String>()
        jdbc.query(
            """
                SELECT DISTINCT i.item_code
                FROM lmn_care_item i
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE p.cure_no = ? AND p.tpl_code = ? AND i.status = 2
            """.trimIndent(),
            { rs, _ ->
                val c = rs.getString("item_code")?.trim().orEmpty()
                if (c.isNotEmpty()) out += c
            },
            cureNo.trim(),
            tplCode.trim(),
        )
        return out
    }

    fun countDoneTasks(itemId: String): Int =
        tasks.countDoneByCareItemIds(listOf(itemId))[itemId.trim()] ?: 0

    /** 本就诊同模板同措施累计生成且未取消的任务数；仅未执行取消释放额度。 */
    fun countGeneratedTasks(cureNo: String, tplCode: String, itemCode: String): Int =
        jdbc.queryForObject(
            """
                SELECT COUNT(1)
                FROM lmn_nurse_task t
                INNER JOIN lmn_care_item i ON i.id = t.care_item_id
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE p.cure_no = ? AND p.tpl_code = ? AND i.item_code = ?
                    AND t.status IN (${NurseTaskStatus.GENERATED_NOT_CANCELLED_SQL_IN})
            """.trimIndent(),
            Int::class.javaObjectType,
            cureNo.trim(),
            tplCode.trim(),
            itemCode.trim(),
        ) ?: 0

    fun findByOpenEvent(openEventId: String, tplCode: String, itemCode: String): CareItemRef? =
        jdbc.query(
            """
                SELECT i.id, i.plan_id, i.status
                FROM lmn_care_item i
                INNER JOIN lmn_care_plan p ON p.id = i.plan_id
                WHERE i.open_event_id = ? AND p.tpl_code = ? AND i.item_code = ?
                LIMIT 1
            """.trimIndent(),
            { rs, _ ->
                CareItemRef(
                    itemId = rs.getString("id"),
                    planId = rs.getString("plan_id"),
                    status = rs.getInt("status"),
                )
            },
            openEventId.trim(),
            tplCode.trim(),
            itemCode.trim(),
        ).firstOrNull()

    /** 就诊下指定模板中仍生效的措施码（tplCode → itemCodes）。 */
    fun listActiveItemCodesByTpl(cureNo: String, tplCodes: List<String>): Map<String, Set<String>> {
        val codes = tplCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (codes.isEmpty()) return emptyMap()
        val placeholders = codes.joinToString(",") { "?" }
        val sql = """
            SELECT p.tpl_code, i.item_code
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            WHERE p.cure_no = ?
                AND p.tpl_code IN ($placeholders)
                AND i.status = 1
        """.trimIndent()
        val args = ArrayList<Any>(1 + codes.size)
        args += cureNo.trim()
        args.addAll(codes)
        val out = LinkedHashMap<String, MutableSet<String>>()
        jdbc.query(sql, { rs, _ ->
            val tpl = rs.getString("tpl_code")?.trim()?.uppercase().orEmpty()
            val item = rs.getString("item_code")?.trim()?.uppercase().orEmpty()
            if (tpl.isNotEmpty() && item.isNotEmpty()) {
                out.getOrPut(tpl) { LinkedHashSet() }.add(item)
            }
        }, *args.toTypedArray())
        return out
    }

    fun insertItem(
        id: String,
        planId: String,
        item: CareTplItemDef,
        ruleCode: String,
        nextPlanTime: Instant?,
        openEventId: String,
        sourceRecordId: String?,
        sourceRecordTime: Instant?,
        sourceSubmitTime: Instant?,
        actor: AuditActor,
    ) {
        val now = Timestamp.from(actor.at)
        jdbc.update(
            """
                INSERT INTO lmn_care_item (
                    id, plan_id, status, item_code, item_name, freq, exec_limit,
                    open_event_id, source_record_id, source_record_time, source_submit_time,
                    next_plan_time, horizon_hours, start_time, stop_time, source_rule_code,
                    create_time, create_by, create_name
                ) VALUES (?, ?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, 24, ?, NULL, ?, ?, ?, ?)
            """.trimIndent(),
            id, planId, item.itemCode, item.itemName, item.freq, item.execLimit,
            openEventId, sourceRecordId,
            sourceRecordTime?.let { Timestamp.from(it) },
            sourceSubmitTime?.let { Timestamp.from(it) },
            nextPlanTime?.let { Timestamp.from(it) }, now, ruleCode, now, actor.empNo, actor.name,
        )
    }

    data class ItemPlanRef(val planId: String, val cureNo: String)

    fun findItemPlanRef(itemId: String): ItemPlanRef? = jdbc.query(
        """
            SELECT i.plan_id, p.cure_no
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            WHERE i.id = ?
        """.trimIndent(),
        { rs, _ -> ItemPlanRef(rs.getString("plan_id"), rs.getString("cure_no")) },
        itemId.trim(),
    ).firstOrNull()

    /** 统一锁序：就诊 → 计划 → 措施；临床取消随后再锁任务。 */
    fun lockVisitAndPlan(itemId: String): ItemPlanRef? {
        val ref = findItemPlanRef(itemId) ?: return null
        plans.lockVisitStatus(ref.cureNo)
        lockPlan(ref.planId)
        return ref
    }

    /** 停单条措施实例（status 1→2）。 */
    fun stopItem(itemId: String, actor: AuditActor): Boolean {
        if (lockVisitAndPlan(itemId) == null) return false
        return stopItemLocked(itemId, actor)
    }

    fun stopItemLocked(itemId: String, actor: AuditActor): Boolean {
        val now = Timestamp.from(actor.at)
        val n = jdbc.update(
            """
                UPDATE lmn_care_item SET status=2, stop_time=?, next_plan_time=NULL,
                    update_time=?, update_by=?, update_name=?
                WHERE id=? AND status=1
            """.trimIndent(),
            now, now, actor.empNo, actor.name, itemId,
        )
        return n > 0
    }

    private fun lockPlan(planId: String) {
        jdbc.query(
            "SELECT id FROM lmn_care_plan WHERE id=? FOR UPDATE",
            { rs, _ -> rs.getString("id") },
            planId,
        )
    }
}
