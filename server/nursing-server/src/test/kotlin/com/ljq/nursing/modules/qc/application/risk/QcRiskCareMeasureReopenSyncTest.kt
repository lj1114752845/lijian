package com.ljq.nursing.modules.qc.application.risk

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.care.application.measure.CareMeasureReplacement
import com.ljq.nursing.modules.qc.application.QcRiskTaskSync
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant
import java.time.LocalDate

class QcRiskCareMeasureReopenSyncTest {
    private val cases: QcRiskCaseJdbcRepository = mock()
    private val measures: QcRiskMeasureJdbcRepository = mock()
    private val taskSync: QcRiskTaskSync = mock()
    private val sync = QcRiskCareMeasureReopenSync(cases, measures, taskSync)
    private val actor = AuditActor(empNo = "N1", name = "护士", at = Instant.parse("2026-11-29T12:00:00Z"))

    @Test
    fun `reopened high risk one shot cancels old ledger and creates linked pending ledger`() {
        val old = measure(
            id = 8,
            status = WorkStatus.PENDING,
            freq = "ST",
            evidenceForms = "[]",
        )
        val created = old.copy(id = 9, careItemId = "NEW", sourceRecordId = "REC_NEW", status = WorkStatus.PENDING)
        whenever(cases.findById(11L)).thenReturn(caseRow())
        whenever(measures.listByCareItemIds(listOf("OLD"))).thenReturn(listOf(old))
        whenever(measures.insert(any(), any(), any(), any(), anyOrNull(), any(), any(), any(), any(), any(), any(), anyOrNull(), any(), any())).thenReturn(9L)
        whenever(measures.findById(9L)).thenReturn(created)

        sync.afterReplaced(
            cureNo = "C1",
            tplCode = "FALL_CARE",
            sourceRecordId = "REC_NEW",
            replacements = listOf(replacement("OLD", "NEW", "PATROL", "跌倒巡视", "ST")),
            actor = actor,
        )

        verify(measures).cancelPendingByIds(listOf(8L), "护理措施已重开", actor)
        verify(measures).insert(
            eq(11L), any(), any(), any(), isNull(), eq(old.sortOrder), eq(actor), eq("CARE_TPL"),
            eq("FALL_CARE"), eq("PATROL"), eq("ST"), eq("[]"), eq("REC_NEW"), eq("NEW"),
        )
        verify(taskSync).syncOpen(any(), eq(created), eq(actor), anyOrNull(), eq("NEW"), eq(true))
    }

    @Test
    fun `reopened interval measure creates done ledger and keeps care rule task semantics`() {
        val old = measure(id = 8, status = WorkStatus.DONE, freq = "q2h", evidenceForms = "[]")
        val created = old.copy(
            id = 9,
            careItemId = "NEW",
            sourceRecordId = "REC_NEW",
            freq = "q2h",
            status = WorkStatus.DONE,
        )
        whenever(cases.findById(11L)).thenReturn(caseRow())
        whenever(measures.listByCareItemIds(listOf("OLD"))).thenReturn(listOf(old))
        whenever(measures.insert(any(), any(), any(), any(), anyOrNull(), any(), any(), any(), any(), any(), any(), anyOrNull(), any(), any())).thenReturn(9L)
        whenever(measures.findById(9L)).thenReturn(created)

        sync.afterReplaced(
            cureNo = "C1",
            tplCode = "FALL_CARE",
            sourceRecordId = "REC_NEW",
            replacements = listOf(replacement("OLD", "NEW", "PATROL", "跌倒巡视", "q2h")),
            actor = actor,
        )

        verify(measures).cancelPendingByIds(listOf(8L), "护理措施已重开", actor)
        verify(measures).markDone(eq(9L), any(), eq(actor))
        verify(taskSync).syncOpen(any(), eq(created), eq(actor), anyOrNull(), eq("NEW"), eq(false))
    }

    private fun replacement(
        oldId: String,
        newId: String,
        itemCode: String,
        itemName: String,
        freq: String,
    ) = CareMeasureReplacement(
        previousItemIds = listOf(oldId),
        newItemId = newId,
        itemCode = itemCode,
        itemName = itemName,
        freq = freq,
        execLimit = -1,
    )

    private fun caseRow() = QcRiskCaseJdbcRepository.Row(
        id = 11L,
        caseNo = "RK1",
        riskCode = "FALL",
        riskName = "跌倒",
        riskLevel = "HIGH",
        status = "ACTIVE",
        source = "RULE",
        cureNo = "C1",
        visitId = 9L,
        wardCode = "W1",
        deptCode = "D1",
        patientName = "张三",
        bedNo = "01",
        ownerEmpNo = "N1",
        ownerName = "护士",
        enrolledAt = Instant.parse("2026-11-29T08:00:00Z"),
        latestAssessRecordId = "REC_NEW",
        latestAssessAt = Instant.parse("2026-11-29T11:00:00Z"),
        latestAssessSubmittedAt = Instant.parse("2026-11-29T11:01:00Z"),
        clearedAt = null,
        clearReason = null,
        clearNote = null,
        remark = null,
        reopenCount = 0,
        lastReopenedAt = null,
        createTime = Instant.parse("2026-11-29T08:00:00Z"),
        updateTime = null,
    )

    private fun measure(
        id: Long,
        status: Int,
        freq: String,
        evidenceForms: String?,
    ) = QcRiskMeasureJdbcRepository.Row(
        id = id,
        caseId = 11L,
        content = "跌倒巡视（$freq）",
        source = "CARE_TPL",
        tplCode = "FALL_CARE",
        itemCode = "PATROL",
        freq = freq,
        ownerEmpNo = "N1",
        ownerName = "护士",
        dueDate = LocalDate.parse("2026-11-30"),
        status = status,
        doneNote = null,
        evidenceForms = evidenceForms,
        doneAt = null,
        doneBy = null,
        doneName = null,
        sortOrder = 10,
        createTime = Instant.parse("2026-11-29T10:00:00Z"),
        updateTime = null,
        sourceRecordId = "REC_OLD",
        careItemId = "OLD",
    )
}
