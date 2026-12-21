package com.ljq.nursing.modules.care.application.context

import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CarePatientVisitSnapshot
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import org.springframework.stereotype.Component

/** 统一补齐事件所需患者/就诊快照与病区，避免各入口重复查库。 */
@Component
class CareEventContextFactory(
    private val patientVisitSnap: CarePatientVisitSnapshot,
    private val riskRepo: PatVisitRiskJdbcRepository,
) {
    /** publish 入口已注入快照时直接复用；dispatch 直调时按需补齐。 */
    fun ensure(ctx: CareEventContext): CareEventContext =
        if (ctx.patient.isNotEmpty() || ctx.visit.isNotEmpty()) ctx else enrich(ctx)

    /** 加载快照并回填 patientId / visitId / wardCode；数据库异常保持可见。 */
    fun enrich(ctx: CareEventContext): CareEventContext {
        val snap = patientVisitSnap.load(ctx.cureNo) ?: return ctx.copy(
            wardCode = ctx.wardCode ?: try {
                riskRepo.findWardCodeByCureNo(ctx.cureNo)
            } catch (_: Exception) {
                null
            },
        )
        return ctx.copy(
            patientId = ctx.patientId.ifBlank { snap.patientId },
            visitId = ctx.visitId ?: snap.visitId,
            wardCode = ctx.wardCode ?: snap.wardCode,
            patient = snap.patient,
            visit = snap.visit,
        )
    }
}
