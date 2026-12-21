package com.ljq.nursing.modules.care.application.measure

import com.ljq.nursing.common.audit.AuditActor

data class CareMeasureReplacement(
    val previousItemIds: List<String>,
    val newItemId: String,
    val itemCode: String,
    val itemName: String,
    val freq: String?,
    val execLimit: Int?,
)

/** 复评重开后的跨模块副作用（高危来源台账/任务角标）。 */
interface CareMeasureReplacementHook {
    fun afterReplaced(
        cureNo: String,
        tplCode: String,
        sourceRecordId: String?,
        replacements: List<CareMeasureReplacement>,
        actor: AuditActor,
    )
}
