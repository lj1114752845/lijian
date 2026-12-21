package com.ljq.nursing.modules.qc.application.risk

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.care.application.measure.CareMeasureReplacement
import com.ljq.nursing.modules.care.application.measure.CareMeasureReplacementHook
import com.ljq.nursing.modules.qc.application.QcRiskTaskSync
import com.ljq.nursing.modules.qc.domain.QcRiskCaseStatus
import com.ljq.nursing.modules.qc.domain.QcRiskMeasureSource
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import org.springframework.stereotype.Component

/** 高危来源护理措施复评重开后，延续 CARE_TPL 台账与任务质控角标。 */
@Component
class QcRiskCareMeasureReopenSync(
    private val cases: QcRiskCaseJdbcRepository,
    private val measures: QcRiskMeasureJdbcRepository,
    private val taskSync: QcRiskTaskSync,
) : CareMeasureReplacementHook {
    override fun afterReplaced(
        cureNo: String,
        tplCode: String,
        sourceRecordId: String?,
        replacements: List<CareMeasureReplacement>,
        actor: AuditActor,
    ) {
        val recordId = sourceRecordId?.trim()?.ifBlank { null } ?: return
        if (replacements.isEmpty()) return
        val oldRows = measures.listByCareItemIds(replacements.flatMap { it.previousItemIds })
            .filter { it.source == QcRiskMeasureSource.CARE_TPL.code }
            .groupBy { it.careItemId }
            .mapValues { (_, rows) -> rows.last() }
        for (replacement in replacements) {
            val old = replacement.previousItemIds
                .asSequence()
                .mapNotNull { oldRows[it] }
                .firstOrNull()
                ?: continue
            val caseRow = cases.findById(old.caseId) ?: continue
            if (caseRow.status != QcRiskCaseStatus.ACTIVE.code) continue
            val oneShot = CareFreq.kind(replacement.freq) == CareFreq.Kind.ONCE
            val freq = replacement.freq?.trim()?.ifBlank { null } ?: if (oneShot) CareFreq.ONCE else old.freq
            val content = if (oneShot || freq.isNullOrBlank()) {
                replacement.itemName
            } else {
                "${replacement.itemName}（$freq）"
            }
            val oldLedgerIds = replacement.previousItemIds.mapNotNull { oldRows[it]?.id }
            measures.cancelPendingByIds(oldLedgerIds, "护理措施已重开", actor)
            val newId = measures.insert(
                caseId = old.caseId,
                content = content,
                ownerEmpNo = old.ownerEmpNo,
                ownerName = old.ownerName,
                dueDate = null,
                sortOrder = old.sortOrder,
                actor = actor,
                source = QcRiskMeasureSource.CARE_TPL.code,
                tplCode = tplCode,
                itemCode = replacement.itemCode,
                freq = freq,
                evidenceForms = if (oneShot) old.evidenceForms else null,
                sourceRecordId = recordId,
                careItemId = replacement.newItemId,
            )
            if (!oneShot) {
                measures.markDone(newId, "已开护理计划；定时关停随计划/转归/出院", actor)
            }
            val created = measures.findById(newId) ?: continue
            taskSync.syncOpen(
                caseRow = caseRow,
                measure = created,
                actor = actor,
                careItemId = replacement.newItemId,
                oneshot = oneShot,
            )
        }
    }
}
