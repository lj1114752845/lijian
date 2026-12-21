package com.ljq.nursing.modules.care.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/** 同一触发事件对同一模板只处理一次，防止重放旧评估关掉更新批次。 */
@Repository
class CareOpenEventJdbcRepository(
    private val jdbc: JdbcTemplate,
) {
    enum class Kind(val code: String) { AUTO("AUTO"), SELECT("SELECT") }

    data class Row(
        val openEventId: String,
        val kind: String,
        val tplCode: String,
        val cureNo: String,
        val planId: String?,
    )

    data class Claim(val created: Boolean, val row: Row)

    fun claim(openEventId: String, kind: Kind, cureNo: String, tplCode: String, at: Instant): Claim {
        val event = openEventId.trim()
        require(event.length <= MAX_OPEN_EVENT_ID_LENGTH) {
            "开立事件 ID 过长：${event.length} > $MAX_OPEN_EVENT_ID_LENGTH"
        }
        val cure = cureNo.trim()
        val tpl = tplCode.trim()
        val inserted = jdbc.update(
            """
                INSERT IGNORE INTO lmn_care_open_event
                    (open_event_id, event_kind, cure_no, tpl_code, create_time)
                VALUES (?, ?, ?, ?, ?)
            """.trimIndent(),
            event,
            kind.code,
            cure,
            tpl,
            Timestamp.from(at),
        ) > 0
        val row = checkNotNull(findForUpdate(event, kind, cure, tpl))
        return Claim(inserted, row)
    }

    fun find(openEventId: String, kind: Kind, cureNo: String, tplCode: String): Row? =
        jdbc.query(
            """
                SELECT open_event_id, event_kind, tpl_code, cure_no, plan_id
                FROM lmn_care_open_event
                WHERE open_event_id = ? AND event_kind = ? AND cure_no = ? AND tpl_code = ?
            """.trimIndent(),
            { rs, _ ->
                Row(
                    openEventId = rs.getString("open_event_id"),
                    kind = rs.getString("event_kind"),
                    tplCode = rs.getString("tpl_code"),
                    cureNo = rs.getString("cure_no"),
                    planId = rs.getString("plan_id"),
                )
            },
            openEventId.trim(),
            kind.code,
            cureNo.trim(),
            tplCode.trim(),
        ).firstOrNull()

    fun findForUpdate(openEventId: String, kind: Kind, cureNo: String, tplCode: String): Row? =
        jdbc.query(
            """
                SELECT open_event_id, event_kind, tpl_code, cure_no, plan_id
                FROM lmn_care_open_event
                WHERE open_event_id = ? AND event_kind = ? AND cure_no = ? AND tpl_code = ?
                FOR UPDATE
            """.trimIndent(),
            { rs, _ ->
                Row(
                    openEventId = rs.getString("open_event_id"),
                    kind = rs.getString("event_kind"),
                    tplCode = rs.getString("tpl_code"),
                    cureNo = rs.getString("cure_no"),
                    planId = rs.getString("plan_id"),
                )
            },
            openEventId.trim(),
            kind.code,
            cureNo.trim(),
            tplCode.trim(),
        ).firstOrNull()

    fun bindPlan(openEventId: String, kind: Kind, tplCode: String, planId: String) {
        jdbc.update(
            """
                UPDATE lmn_care_open_event SET plan_id = ?
                WHERE open_event_id = ? AND event_kind = ? AND tpl_code = ? AND plan_id IS NULL
            """.trimIndent(),
            planId,
            openEventId.trim(),
            kind.code,
            tplCode.trim(),
        )
    }

    companion object {
        const val MAX_OPEN_EVENT_ID_LENGTH = 128
    }
}
