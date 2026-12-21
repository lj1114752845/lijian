package com.ljq.nursing.modules.care.infra.clinical

import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.Instant

/** 面向临床详情/质控的护理措施聚合查询，不承担计划项状态变更。 */
@Repository
class CareClinicalMeasureJdbcRepository(
    private val jdbc: JdbcTemplate,
    private val tasks: NurseTaskJdbcRepository,
) {
    data class CareItemWithDone(
        val itemId: String,
        val planId: String,
        val status: Int,
        val doneCount: Int,
        val pendingCount: Int = 0,
    )

    /**
     * 一次拉齐就诊下指定模板的 care_item（含任务完成数），供列表内存组装 blockReason。
     * 同 tpl+item 多行时：优先 status=1，否则 status=2；同状态取时间最新。
     * 键：`TPL::ITEM`（大写）。
     */
    fun listLatestItemsWithDoneByCure(
        cureNo: String,
        tplCodes: List<String>,
    ): Map<String, CareItemWithDone> {
        val codes = tplCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (codes.isEmpty()) return emptyMap()
        val placeholders = codes.joinToString(",") { "?" }
        val sql = """
            SELECT p.tpl_code, i.item_code, i.id, i.plan_id, i.status,
                COALESCE(i.update_time, i.create_time) AS active_sort,
                COALESCE(i.stop_time, i.update_time, i.create_time) AS stopped_sort
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            WHERE p.cure_no = ?
                AND p.tpl_code IN ($placeholders)
                AND i.status IN (1, 2)
        """.trimIndent()
        val args = ArrayList<Any>(1 + codes.size)
        args += cureNo.trim()
        args.addAll(codes)
        data class Raw(
            val key: String,
            val ref: CareItemWithDone,
            val status: Int,
            val sortMs: Long,
        )
        val candidates = ArrayList<Raw>()
        jdbc.query(sql, { rs, _ ->
            val tpl = rs.getString("tpl_code")?.trim()?.uppercase().orEmpty()
            val item = rs.getString("item_code")?.trim()?.uppercase().orEmpty()
            if (tpl.isEmpty() || item.isEmpty()) return@query
            val status = rs.getInt("status")
            val sortTs = if (status == 1) rs.getTimestamp("active_sort") else rs.getTimestamp("stopped_sort")
            val sortMs = sortTs?.time ?: 0L
            candidates += Raw(
                key = "$tpl::$item",
                ref = CareItemWithDone(
                    itemId = rs.getString("id"),
                    planId = rs.getString("plan_id"),
                    status = status,
                    doneCount = 0,
                ),
                status = status,
                sortMs = sortMs,
            )
        }, *args.toTypedArray())
        val best = LinkedHashMap<String, Raw>()
        for (c in candidates) {
            val prev = best[c.key]
            if (prev == null ||
                c.status < prev.status ||
                (c.status == prev.status && c.sortMs > prev.sortMs) ||
                (c.status == prev.status && c.sortMs == prev.sortMs && c.ref.itemId > prev.ref.itemId)
            ) {
                best[c.key] = c
            }
        }
        val taskCounts = tasks.countDoneAndPendingByCareItemIds(best.values.map { it.ref.itemId })
        return best.mapValues { (_, row) ->
            val counts = taskCounts[row.ref.itemId]
            row.ref.copy(doneCount = counts?.done ?: 0, pendingCount = counts?.pending ?: 0)
        }
    }

    data class CareMeasureState(
        val exists: Boolean,
        val executed: Boolean,
        val active: Boolean,
        val activeFreq: String?,
        val activeExecLimit: Int?,
    )

    /** 弹窗历史提示与重开确认状态：任一实例存在、任一任务完成，以及当前生效实例快照。 */
    fun listMeasureStatesByCure(cureNo: String, tplCodes: List<String>): Map<String, CareMeasureState> {
        val codes = tplCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (codes.isEmpty()) return emptyMap()
        val placeholders = codes.joinToString(",") { "?" }
        val sql = """
            SELECT p.tpl_code, i.item_code,
                MAX(1) AS item_exists,
                MAX(CASE WHEN t.complete_time IS NOT NULL THEN 1 ELSE 0 END) AS executed,
                MAX(CASE WHEN i.status = 1 THEN 1 ELSE 0 END) AS active,
                MAX(CASE WHEN i.status = 1 THEN i.freq END) AS active_freq,
                MAX(CASE WHEN i.status = 1 THEN i.exec_limit END) AS active_exec_limit
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            LEFT JOIN lmn_nurse_task t ON t.care_item_id = i.id
            WHERE p.cure_no = ? AND p.tpl_code IN ($placeholders)
            GROUP BY p.tpl_code, i.item_code
        """.trimIndent()
        val args = ArrayList<Any>(1 + codes.size)
        args += cureNo.trim()
        args.addAll(codes)
        val out = LinkedHashMap<String, CareMeasureState>()
        jdbc.query(sql, { rs, _ ->
            val tpl = rs.getString("tpl_code")?.trim()?.uppercase().orEmpty()
            val item = rs.getString("item_code")?.trim()?.uppercase().orEmpty()
            if (tpl.isNotEmpty() && item.isNotEmpty()) {
                out["$tpl::$item"] = CareMeasureState(
                    exists = rs.getInt("item_exists") == 1,
                    executed = rs.getInt("executed") == 1,
                    active = rs.getInt("active") == 1,
                    activeFreq = rs.getString("active_freq"),
                    activeExecLimit = rs.getObject("active_exec_limit") as Int?,
                )
            }
        }, *args.toTypedArray())
        return out
    }

    /** 高危详情：某就诊下指定模板的护理措施实例（含默认标、完成任务数）。 */
    data class ClinicalPlanItemRow(
        val itemId: String,
        val planId: String,
        val cureNo: String,
        val tplCode: String,
        val tplName: String,
        val itemCode: String,
        val itemName: String,
        val freq: String?,
        val itemStatus: Int,
        val autoExec: Boolean,
        val execType: String?,
        val sourceRuleCode: String?,
        val sourceRecordId: String?,
        val startTime: Instant,
        val stopTime: Instant?,
        val doneTaskCount: Int,
    )

    fun listClinicalPlanItems(cureNo: String, tplCodes: List<String>): List<ClinicalPlanItemRow> {
        val codes = tplCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (codes.isEmpty()) return emptyList()
        val placeholders = codes.joinToString(",") { "?" }
        val sql = """
            SELECT
                i.id AS item_id,
                p.id AS plan_id,
                p.cure_no,
                p.tpl_code,
                p.tpl_name,
                i.item_code,
                i.item_name,
                i.freq,
                i.status AS item_status,
                i.source_rule_code,
                i.source_record_id,
                i.start_time,
                i.stop_time,
                COALESCE(t.auto_exec, 0) AS auto_exec,
                t.exec_type
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            LEFT JOIN lmn_care_tpl_item t
                ON t.tpl_code = p.tpl_code AND t.item_code = i.item_code
            WHERE p.cure_no = ?
                AND p.tpl_code IN ($placeholders)
                AND i.status IN (1, 2)
                AND (t.exec_type IS NULL OR t.exec_type <> ?)
            ORDER BY p.tpl_code ASC, i.create_time ASC, i.id ASC
        """.trimIndent()
        val args = ArrayList<Any>(2 + codes.size)
        args += cureNo.trim()
        args.addAll(codes)
        args += CareMeasureExecTypes.RISK_TAG
        val rows = jdbc.query(sql, { rs, _ -> mapClinicalPlanItem(rs) }, *args.toTypedArray())
        return withDoneCounts(rows)
    }

    fun findClinicalPlanItem(itemId: String): ClinicalPlanItemRow? {
        val id = itemId.trim()
        if (id.isEmpty()) return null
        val sql = """
            SELECT
                i.id AS item_id,
                p.id AS plan_id,
                p.cure_no,
                p.tpl_code,
                p.tpl_name,
                i.item_code,
                i.item_name,
                i.freq,
                i.status AS item_status,
                i.source_rule_code,
                i.source_record_id,
                i.start_time,
                i.stop_time,
                COALESCE(t.auto_exec, 0) AS auto_exec,
                t.exec_type
            FROM lmn_care_item i
            INNER JOIN lmn_care_plan p ON p.id = i.plan_id
            LEFT JOIN lmn_care_tpl_item t
                ON t.tpl_code = p.tpl_code AND t.item_code = i.item_code
            WHERE i.id = ?
            LIMIT 1
        """.trimIndent()
        val row = jdbc.query(sql, { rs, _ -> mapClinicalPlanItem(rs) }, id).firstOrNull() ?: return null
        val doneCount = tasks.countDoneByCareItemIds(listOf(row.itemId))[row.itemId] ?: 0
        return row.copy(doneTaskCount = doneCount)
    }

    private fun withDoneCounts(rows: List<ClinicalPlanItemRow>): List<ClinicalPlanItemRow> {
        if (rows.isEmpty()) return rows
        val doneCounts = tasks.countDoneByCareItemIds(rows.map { it.itemId })
        return rows.map { it.copy(doneTaskCount = doneCounts[it.itemId] ?: 0) }
    }

    private fun mapClinicalPlanItem(rs: java.sql.ResultSet): ClinicalPlanItemRow =
        ClinicalPlanItemRow(
            itemId = rs.getString("item_id"),
            planId = rs.getString("plan_id"),
            cureNo = rs.getString("cure_no"),
            tplCode = rs.getString("tpl_code"),
            tplName = rs.getString("tpl_name"),
            itemCode = rs.getString("item_code"),
            itemName = rs.getString("item_name"),
            freq = rs.getString("freq"),
            itemStatus = rs.getInt("item_status"),
            autoExec = rs.getInt("auto_exec") == 1,
            execType = rs.getString("exec_type"),
            sourceRuleCode = rs.getString("source_rule_code"),
            sourceRecordId = rs.getString("source_record_id"),
            startTime = rs.getTimestamp("start_time").toInstant(),
            stopTime = rs.getTimestamp("stop_time")?.toInstant(),
            doneTaskCount = 0,
        )
}
