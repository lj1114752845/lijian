package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureResultVo
import com.ljq.nursing.modules.qc.api.dto.ClearQcRiskCaseRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.QcRiskCaseVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureCompleteVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskTplItemVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.application.risk.QcRiskCaseService
import com.ljq.nursing.modules.qc.application.risk.QcRiskLifecycleService
import com.ljq.nursing.modules.qc.application.risk.QcRiskMeasureService
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.time.Instant

/** 高危风险门面：按个案、临床措施与生命周期委托独立事务服务。 */
@Service
class QcRiskService(
    private val cases: QcRiskCaseService,
    private val measures: QcRiskMeasureService,
    private val lifecycle: QcRiskLifecycleService,
) {
    fun list(user: LoginUser, status: String?, riskCode: String?): List<QcRiskCaseVo> = cases.list(user, status, riskCode)

    fun get(user: LoginUser, id: Long): QcRiskCaseVo = cases.get(user, id)

    fun cancelClinicalMeasure(user: LoginUser, caseId: Long, itemId: String) =
        measures.cancelClinicalMeasure(user, caseId, itemId)

    fun ensureActiveFromTag(
        cureNo: String,
        riskCode: String,
        source: QcRiskSource,
        actor: AuditActor,
        riskLevel: QcRiskLevel? = null,
        sourceRecordId: String? = null,
        assessedAt: Instant? = null,
        submittedAt: Instant? = null,
    ): Long? = lifecycle.ensureActiveFromTag(
        cureNo, riskCode, source, actor, riskLevel, sourceRecordId, assessedAt, submittedAt,
    )

    fun lockActiveForDischarge(cureNo: String) = lifecycle.lockActiveForDischarge(cureNo)

    fun clearActiveOnDischarge(cureNo: String, actor: AuditActor): Int = lifecycle.clearActiveOnDischarge(cureNo, actor)

    fun clear(user: LoginUser, id: Long, request: ClearQcRiskCaseRequest) = cases.clear(user, id, request)

    fun onPatientTransfer(cureNo: String, actor: AuditActor): Int = lifecycle.onPatientTransfer(cureNo, actor)

    fun cancel(user: LoginUser, id: Long) = cases.cancel(user, id)

    fun listAppendableTplItems(user: LoginUser, caseId: Long): List<QcRiskTplItemVo> =
        measures.listAppendableTplItems(user, caseId)

    fun appendFromTpl(
        user: LoginUser,
        caseId: Long,
        request: AppendQcRiskTplMeasureRequest,
    ): AppendQcRiskTplMeasureResultVo = measures.appendFromTpl(user, caseId, request)

    fun addMeasure(user: LoginUser, caseId: Long, request: SaveQcRiskMeasureRequest): Long =
        measures.addMeasure(user, caseId, request)

    fun updateMeasure(user: LoginUser, caseId: Long, measureId: Long, request: SaveQcRiskMeasureRequest) =
        measures.updateMeasure(user, caseId, measureId, request)

    fun deleteMeasure(user: LoginUser, caseId: Long, measureId: Long) = measures.deleteMeasure(user, caseId, measureId)

    fun listMyOpenMeasures(user: LoginUser): List<QcRiskMeasureTodoVo> = measures.listMyOpenMeasures(user)

    fun listPendingOpenMeasures(user: LoginUser): List<QcRiskMeasureTodoVo> = measures.listPendingOpenMeasures(user)

    fun completeMyMeasure(
        user: LoginUser,
        measureId: Long,
        request: CompleteQcRiskMeasureRequest,
    ): QcRiskMeasureCompleteVo = measures.completeMyMeasure(user, measureId, request)
}
