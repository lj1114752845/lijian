package com.ljq.nursing.modules.care.infra.rule

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareRuleDef
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/** 护理规则定义读写；不承载模板、计划或临床措施查询。 */
@Repository
class CareRuleDefinitionJdbcRepository(
    private val jdbc: JdbcTemplate,
) {
    fun findEnabledBySource(sourceType: String, sourceCode: String): List<CareRuleDef> {
        val sql = """
            SELECT code, name, source_type, source_code, enabled, priority, ward_scope, branches_json
            FROM lmn_care_rule
            WHERE enabled = 1 AND source_type = ? AND source_code = ?
            ORDER BY priority DESC, code ASC
        """.trimIndent()
        return jdbc.query(sql, { rs, _ -> mapRule(rs) }, sourceType, sourceCode)
    }

    fun listAll(sourceType: String? = null): List<CareRuleDef> {
        val t = sourceType?.trim()?.ifBlank { null }
        val sql = if (t == null) {
            """
                SELECT code, name, source_type, source_code, enabled, priority, ward_scope, branches_json
                FROM lmn_care_rule ORDER BY source_code, priority DESC, code
            """.trimIndent()
        } else {
            """
                SELECT code, name, source_type, source_code, enabled, priority, ward_scope, branches_json
                FROM lmn_care_rule WHERE source_type = ? ORDER BY source_code, priority DESC, code
            """.trimIndent()
        }
        val args: Array<Any> = if (t == null) emptyArray() else arrayOf(t)
        return jdbc.query(sql, { rs, _ -> mapRule(rs) }, *args)
    }

    fun findByCode(code: String): CareRuleDef? =
        jdbc.query(
            """
                SELECT code, name, source_type, source_code, enabled, priority, ward_scope, branches_json
                FROM lmn_care_rule WHERE code = ?
            """.trimIndent(),
            { rs, _ -> mapRule(rs) },
            code,
        ).firstOrNull()

    fun insert(row: CareRuleDef, actor: AuditActor) {
        jdbc.update(
            """
                INSERT INTO lmn_care_rule (
                    code, name, source_type, source_code, enabled, priority, ward_scope,
                    branches_json, create_time, create_by, create_name
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            row.code, row.name, row.sourceType, row.sourceCode, row.enabled, row.priority,
            row.wardScope, row.branchesJson,
            Timestamp.from(actor.at), actor.empNo, actor.name,
        )
    }

    fun update(row: CareRuleDef, actor: AuditActor) {
        jdbc.update(
            """
                UPDATE lmn_care_rule SET name=?, source_type=?, source_code=?, enabled=?, priority=?,
                    ward_scope=?, branches_json=?, update_time=?, update_by=?, update_name=?
                WHERE code=?
            """.trimIndent(),
            row.name, row.sourceType, row.sourceCode, row.enabled, row.priority,
            row.wardScope, row.branchesJson,
            Timestamp.from(actor.at), actor.empNo, actor.name, row.code,
        )
    }

    fun updateStatus(code: String, enabled: Int, actor: AuditActor) {
        jdbc.update(
            "UPDATE lmn_care_rule SET enabled=?, update_time=?, update_by=?, update_name=? WHERE code=?",
            enabled, Timestamp.from(actor.at), actor.empNo, actor.name, code,
        )
    }

    fun delete(code: String) {
        jdbc.update("DELETE FROM lmn_care_rule WHERE code=?", code)
    }

    private fun mapRule(rs: java.sql.ResultSet) = CareRuleDef(
        code = rs.getString("code"),
        name = rs.getString("name"),
        sourceType = rs.getString("source_type"),
        sourceCode = rs.getString("source_code"),
        enabled = rs.getInt("enabled"),
        priority = rs.getInt("priority"),
        wardScope = rs.getString("ward_scope") ?: "*",
        branchesJson = rs.getString("branches_json") ?: "[]",
    )
}
