package com.ljq.nursing.modules.care.application.context

/** 质控类文书在规则脚本 Data.qc 中的纯投影，不访问数据库。 */
object CareQcContext {
    fun forSheet(sheetCode: String, recordId: String): Map<String, Any?> {
        val code = sheetCode.trim().uppercase()
        if (code.isEmpty()) return emptyMap()
        val qcLike = code.startsWith("QC_") ||
            code.contains("ADVERSE") ||
            code.contains("EVIDENCE")
        if (!qcLike) return emptyMap()
        val kind = when {
            code.contains("EVIDENCE") -> "evidence"
            code.contains("ADVERSE") -> "adverse"
            else -> "qc_sheet"
        }
        return linkedMapOf(
            "kind" to kind,
            "sheetCode" to sheetCode.trim(),
            "recordId" to recordId.trim(),
        )
    }
}
