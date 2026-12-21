package com.ljq.nursing.modules.care.infra.template

import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareTplItemDef
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository

/** 规则运行所需的启用模板与模板措施查询；模板维护 CRUD 仍由 CareTplJdbcRepository 负责。 */
@Repository
class CareRuleTemplateJdbcRepository(
    private val jdbc: JdbcTemplate,
) {
    fun findTplName(tplCode: String): String? =
        jdbc.query(
            "SELECT name FROM lmn_care_tpl WHERE code=? AND enabled=1",
            { rs, _ -> rs.getString("name") },
            tplCode,
        ).firstOrNull()

    /** 批量查启用模板名；键为入参原样（trim 后），无匹配则不含该键。 */
    fun findTplNames(tplCodes: Collection<String>): Map<String, String> {
        val codes = tplCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (codes.isEmpty()) return emptyMap()
        val placeholders = codes.joinToString(",") { "?" }
        val byUpper = HashMap<String, String>()
        jdbc.query(
            "SELECT code, name FROM lmn_care_tpl WHERE enabled=1 AND code IN ($placeholders)",
            { rs, _ ->
                val code = rs.getString("code")?.trim().orEmpty()
                val name = rs.getString("name")?.trim().orEmpty()
                if (code.isNotEmpty()) byUpper[code.uppercase()] = name
            },
            *codes.toTypedArray(),
        )
        return codes.mapNotNull { c -> byUpper[c.uppercase()]?.let { c to it } }.toMap()
    }

    fun listTplItems(tplCode: String): List<CareTplItemDef> =
        jdbc.query(
            """
                SELECT item_code, item_name, freq, sort_no, exec_type, exec_ref, exec_action, auto_exec,
                    exec_limit, evidence_reqs, before_complete
                FROM lmn_care_tpl_item WHERE tpl_code=? AND enabled=1 ORDER BY sort_no, item_code
            """.trimIndent(),
            { rs, _ -> mapTplItem(rs) },
            tplCode,
        )

    /** 批量拉启用措施；键为 tpl_code 大写。 */
    fun listTplItemsByCodes(tplCodes: Collection<String>): Map<String, List<CareTplItemDef>> {
        val codes = tplCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (codes.isEmpty()) return emptyMap()
        val placeholders = codes.joinToString(",") { "?" }
        val out = LinkedHashMap<String, MutableList<CareTplItemDef>>()
        jdbc.query(
            """
                SELECT tpl_code, item_code, item_name, freq, sort_no, exec_type, exec_ref, exec_action, auto_exec,
                    exec_limit, evidence_reqs, before_complete
                FROM lmn_care_tpl_item
                WHERE enabled=1 AND tpl_code IN ($placeholders)
                ORDER BY tpl_code, sort_no, item_code
            """.trimIndent(),
            { rs, _ ->
                val tpl = rs.getString("tpl_code")?.trim()?.uppercase().orEmpty()
                if (tpl.isNotEmpty()) {
                    out.getOrPut(tpl) { ArrayList() }.add(mapTplItem(rs))
                }
            },
            *codes.toTypedArray(),
        )
        return out
    }

    fun listTplLookups(): List<Pair<String, String>> =
        jdbc.query("SELECT code, name FROM lmn_care_tpl WHERE enabled=1 ORDER BY sort_no, code") { rs, _ ->
            rs.getString("code") to rs.getString("name")
        }

    private fun mapTplItem(rs: java.sql.ResultSet): CareTplItemDef {
        val limitObj = rs.getObject("exec_limit")
        return CareTplItemDef(
            itemCode = rs.getString("item_code"),
            itemName = rs.getString("item_name"),
            freq = rs.getString("freq"),
            sortNo = rs.getInt("sort_no"),
            execType = CareMeasureExecTypes.normalize(rs.getString("exec_type")),
            execRef = rs.getString("exec_ref")?.trim()?.ifBlank { null },
            execAction = rs.getString("exec_action")?.trim()?.ifBlank { null },
            autoExec = rs.getInt("auto_exec") == 1,
            execLimit = (limitObj as? Number)?.toInt(),
            evidenceReqs = rs.getString("evidence_reqs")?.trim()?.ifBlank { null },
            beforeComplete = rs.getString("before_complete")?.trim()?.ifBlank { null },
        )
    }
}
