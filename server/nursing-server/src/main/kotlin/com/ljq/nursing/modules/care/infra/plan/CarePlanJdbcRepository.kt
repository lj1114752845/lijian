package com.ljq.nursing.modules.care.infra.plan

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/** 护理计划生命周期与来源信息读写。 */
@Repository
class CarePlanJdbcRepository(
    private val jdbc: JdbcTemplate,
) {
    data class PlanRef(val id: String, val status: Int)

    /** 与 HIS 就诊写入门禁串行化；无就诊行时交由调用方按既有规则处理。 */
    fun lockVisitStatus(cureNo: String): String? =
        jdbc.query(
            "SELECT status FROM lmn_visit WHERE cure_no=? LIMIT 1 FOR UPDATE",
            { rs, _ -> rs.getString("status") },
            cureNo.trim(),
        ).firstOrNull()

    fun findActivePlanId(cureNo: String, tplCode: String): String? =
        jdbc.query(
            "SELECT id FROM lmn_care_plan WHERE cure_no=? AND tpl_code=? AND status=1 LIMIT 1",
            { rs, _ -> rs.getString("id") },
            cureNo,
            tplCode,
        ).firstOrNull()

    /** 锁住同就诊同模板的唯一计划行，串行化开立、复评、滚动与停用。 */
    fun lockByCureAndTpl(cureNo: String, tplCode: String): PlanRef? =
        jdbc.query(
            "SELECT id, status FROM lmn_care_plan WHERE cure_no=? AND tpl_code=? LIMIT 1 FOR UPDATE",
            { rs, _ -> PlanRef(rs.getString("id"), rs.getInt("status")) },
            cureNo.trim(),
            tplCode.trim(),
        ).firstOrNull()

    /** 出院关闭先按稳定顺序锁住该就诊全部计划，避免与开立/滚动交错。 */
    fun lockAllByCureNo(cureNo: String): List<String> =
        jdbc.query(
            "SELECT id FROM lmn_care_plan WHERE cure_no=? ORDER BY id FOR UPDATE",
            { rs, _ -> rs.getString("id") },
            cureNo.trim(),
        )

    fun reactivatePlan(planId: String, actor: AuditActor): Boolean {
        val n = jdbc.update(
            """
                UPDATE lmn_care_plan SET status=1, stop_time=NULL,
                    update_time=?, update_by=?, update_name=?
                WHERE id=? AND status=2
            """.trimIndent(),
            Timestamp.from(actor.at), actor.empNo, actor.name, planId,
        )
        return n > 0
    }

    fun insertPlanIfAbsent(
        id: String,
        patientId: String,
        visitId: String?,
        cureNo: String,
        wardCode: String?,
        tplCode: String,
        tplName: String,
        ruleCode: String,
        reason: String?,
        recordId: String?,
        sheetCode: String?,
        actor: AuditActor,
    ): Int {
        val now = Timestamp.from(actor.at)
        return jdbc.update(
            """
                INSERT IGNORE INTO lmn_care_plan (
                    id, status, patient_id, visit_id, cure_no, ward_code, tpl_code, tpl_name,
                    source_rule_code, source_reason, source_record_id, source_sheet_code,
                    start_time, stop_time, create_time, create_by, create_name
                ) VALUES (?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?)
            """.trimIndent(),
            id, patientId, visitId, cureNo, wardCode?.trim()?.takeIf { it.isNotEmpty() },
            tplCode, tplName,
            ruleCode, reason, recordId, sheetCode, now, now, actor.empNo, actor.name,
        )
    }

    fun touchPlan(planId: String, ruleCode: String, reason: String?, recordId: String?, actor: AuditActor) {
        jdbc.update(
            """
                UPDATE lmn_care_plan SET source_rule_code=?, source_reason=?, source_record_id=?,
                    update_time=?, update_by=?, update_name=?
                WHERE id=?
            """.trimIndent(),
            ruleCode, reason, recordId, Timestamp.from(actor.at), actor.empNo, actor.name, planId,
        )
    }

    fun stopPlan(planId: String, actor: AuditActor) {
        val now = Timestamp.from(actor.at)
        jdbc.update(
            """
                UPDATE lmn_care_plan SET status=2, stop_time=?, update_time=?, update_by=?, update_name=?
                WHERE id=? AND status=1
            """.trimIndent(),
            now, now, actor.empNo, actor.name, planId,
        )
    }

    fun stopActivePlansByCureNo(cureNo: String, actor: AuditActor): Int {
        val now = Timestamp.from(actor.at)
        return jdbc.update(
            """
                UPDATE lmn_care_plan SET status=2, stop_time=?, update_time=?, update_by=?, update_name=?
                WHERE cure_no=? AND status=1
            """.trimIndent(),
            now, now, actor.empNo, actor.name, cureNo.trim(),
        )
    }

    fun countActiveItems(planId: String): Int =
        jdbc.queryForObject(
            "SELECT COUNT(1) FROM lmn_care_item WHERE plan_id=? AND status=1",
            Int::class.javaObjectType,
            planId,
        ) ?: 0
}
