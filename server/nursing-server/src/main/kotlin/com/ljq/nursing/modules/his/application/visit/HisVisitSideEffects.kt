package com.ljq.nursing.modules.his.application.visit

import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component

/** 就诊事件的领域副作用、SSE 通知与规则触发上下文。 */
@Component
class HisVisitSideEffects(
    private val realtime: RealtimePublisher,
    @Lazy private val qcRisk: QcRiskService,
    @Lazy private val discharge: PatientDischargeCoordinator,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
    private val actor: AuditActor
        get() = AuditActor(empNo = "HIS", name = "HIS同步")

    /** 域副作用与就诊写入同事务；失败回滚入站，可按原 messageId 重放。 */
    private val eventEffects: Map<String, (String) -> Unit> = mapOf(
        VisitActions.TRANSFERRED to { cureNo ->
            val count = qcRisk.onPatientTransfer(cureNo, actor)
            if (count > 0) log.info("转科同步高危在监+清空任务指派 cureNo={} cases={}", cureNo, count)
        },
        VisitActions.DISCHARGED to { cureNo -> discharge.onDischarge(cureNo, actor) },
        VisitActions.NO_FEE_DISCHARGED to { cureNo -> discharge.onDischarge(cureNo, actor) },
    )

    internal fun applyEventEffects(eventCode: String, cureNo: String) {
        eventEffects[eventCode]?.invoke(cureNo)
    }

    /** 标准动作只决定本地实时通知/规则数据的 op 标签，不回写旧事件码。 */
    internal fun realtimeOp(action: String): String = when (action) {
        VisitActions.ADMITTED -> "ADMIT"
        VisitActions.TRANSFER_OUT_NOTIFIED -> "TRANSFER_OUT"
        VisitActions.TRANSFERRED -> "TRANSFER"
        VisitActions.TRANSFER_CANCELLED -> "TRANSFER_CANCEL"
        VisitActions.DISCHARGED, VisitActions.NO_FEE_DISCHARGED -> "DISCHARGE"
        VisitActions.DISCHARGE_CANCELLED -> "DISCHARGE_CANCEL"
        VisitActions.ADMISSION_CANCELLED -> "ADMIT_CANCEL"
        else -> "UPDATE"
    }

    internal fun notifyWardChange(cureNo: String, wardBefore: String?, wardAfter: String?, op: String) {
        if (!wardBefore.isNullOrBlank() &&
            !wardAfter.isNullOrBlank() &&
            !wardBefore.equals(wardAfter, ignoreCase = true)
        ) {
            notifyPatient(cureNo, wardBefore, op)
        }
        notifyPatient(cureNo, wardAfter, op)
    }

    internal fun notificationTrigger(
        eventCode: String,
        patientId: String,
        visitId: Long,
        cureNo: String,
        fromWard: String?,
        toWard: String?,
    ): HisRuleTrigger = HisRuleTrigger(
        eventCode = eventCode,
        patientId = patientId,
        visitId = visitId.toString(),
        cureNo = cureNo,
        payload = mapOf("op" to realtimeOp(eventCode), "fromWard" to fromWard, "toWard" to toWard),
    )

    internal fun writtenTrigger(
        eventCode: String,
        patientId: String,
        visitId: Long,
        cureNo: String,
        wardBefore: String?,
        wardAfter: String?,
        dangerLevel: String?,
        dangerKind: String?,
    ): HisRuleTrigger = HisRuleTrigger(
        eventCode = eventCode,
        patientId = patientId,
        visitId = visitId.toString(),
        cureNo = cureNo,
        payload = mapOf(
            "op" to realtimeOp(eventCode),
            "fromWard" to wardBefore,
            "toWard" to wardAfter,
            "dangerLevel" to dangerLevel,
            "dangerKind" to dangerKind,
        ),
    )

    /** HIS 无登录会话，不 exclude；ward 须显式传入（出院后库内 ward 可能已空）。 */
    private fun notifyPatient(cureNo: String, wardCode: String?, op: String) {
        val ward = wardCode?.trim()?.takeIf { it.isNotEmpty() } ?: return
        try {
            realtime.patientChanged(cureNo = cureNo, op = op, wardCode = ward)
        } catch (ex: Exception) {
            log.warn("HIS realtime PATIENT_CHANGED failed cureNo={} op={}: {}", cureNo, op, ex.message)
        }
    }
}
