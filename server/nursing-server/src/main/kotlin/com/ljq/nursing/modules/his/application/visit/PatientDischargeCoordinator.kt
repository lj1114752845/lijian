package com.ljq.nursing.modules.his.application.visit

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CarePlanClosureService
import com.ljq.nursing.modules.qc.application.QcRiskService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** 出院业务统一入口：护理计划关闭与高危个案转归在此编排。 */
@Service
class PatientDischargeCoordinator(
    private val carePlans: CarePlanClosureService,
    private val qcRisk: QcRiskService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(propagation = Propagation.REQUIRED)
    fun onDischarge(cureNo: String, actor: AuditActor) {
        val cure = cureNo.trim()
        qcRisk.lockActiveForDischarge(cure)
        val care = carePlans.closeForDischarge(cure, actor)
        val cases = qcRisk.clearActiveOnDischarge(cure, actor)
        if (care.cancelledTasks > 0 || care.stoppedItems > 0 || care.stoppedPlans > 0 || cases > 0) {
            log.info(
                "出院自动关闭护理与高危 cureNo={} tasks={} items={} plans={} cases={}",
                cure,
                care.cancelledTasks,
                care.stoppedItems,
                care.stoppedPlans,
                cases,
            )
        }
    }
}
