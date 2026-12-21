package com.ljq.nursing.modules.care.application.measure

import com.ljq.nursing.modules.care.application.CareExecLimit
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareMeasureSelection
import com.ljq.nursing.modules.care.application.CareRuleDef
import com.ljq.nursing.modules.care.application.CareSourceTypes
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.application.CareWardScope

internal data class NormalizedMeasureSelection(
    val codes: Set<String>,
    val freqOverrides: Map<String, String>,
    val limitOverrides: Map<String, Int>,
)

/** 勾选参数的纯归一化与模板范围计算；不持有 Spring 依赖或可变状态。 */
internal object CareMeasureSelectionSupport {
    fun normalize(selections: Map<String, CareMeasureSelection>): NormalizedMeasureSelection {
        val codes = selections.keys.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
        val freqOverrides = LinkedHashMap<String, String>()
        val limitOverrides = LinkedHashMap<String, Int>()
        for ((code, selection) in selections) {
            val c = code.trim().uppercase()
            if (c.isEmpty()) continue
            selection.freq?.trim()?.takeIf { it.isNotEmpty() }?.let {
                freqOverrides[c] = CareFreq.normalize(it)
            }
            selection.generateCount?.let { limitOverrides[c] = it }
        }
        return NormalizedMeasureSelection(codes, freqOverrides, limitOverrides)
    }

    fun manualRule(ruleCode: String?, sheetCode: String?): CareRuleDef {
        val code = ruleCode?.trim()?.ifBlank { null }
        return CareRuleDef(
            code = code ?: "MANUAL_SELECT",
            name = code ?: "手动勾选措施",
            sourceType = CareSourceTypes.SHEET,
            sourceCode = sheetCode?.trim().orEmpty(),
            enabled = 1,
            priority = 0,
            wardScope = CareWardScope.ALL,
            branchesJson = "[]",
        )
    }

    fun applyOverrides(
        chosen: List<CareTplItemDef>,
        freqOverrides: Map<String, String>,
        limitOverrides: Map<String, Int>,
    ): List<CareTplItemDef> = chosen.map { item ->
        if (item.execType != CareMeasureExecTypes.PATROL) return@map item
        val code = item.itemCode.trim().uppercase()
        val freq = freqOverrides[code] ?: item.freq
        val normalizedFreq = CareFreq.normalize(freq)
        val limit = if (CareFreq.kind(normalizedFreq) == CareFreq.Kind.ONCE) {
            null
        } else {
            CareExecLimit.effective(normalizedFreq, limitOverrides[code] ?: item.execLimit) ?: -1
        }
        item.copy(freq = normalizedFreq, execLimit = limit)
    }
}
