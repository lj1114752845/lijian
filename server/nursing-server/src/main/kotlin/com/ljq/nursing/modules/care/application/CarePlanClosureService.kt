package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

data class CarePlanClosureResult(
    val cancelledTasks: Int,
    val stoppedItems: Int,
    val stoppedPlans: Int,
)

/** 出院时按诊疗号关闭护理计划、措施及其待办，保留已完成任务历史。 */
@Service
class CarePlanClosureService(
    private val plans: CarePlanJdbcRepository,
    private val items: CarePlanItemJdbcRepository,
    private val tasks: NurseTaskJdbcRepository,
    private val realtime: RealtimePublisher,
) {
    @Transactional(propagation = Propagation.REQUIRED)
    fun closeForDischarge(cureNo: String, actor: AuditActor): CarePlanClosureResult {
        val cure = cureNo.trim()
        if (cure.isEmpty()) return CarePlanClosureResult(0, 0, 0)

        plans.lockVisitStatus(cure)
        plans.lockAllByCureNo(cure)
        val itemIds = items.listActiveItemIdsByCureNo(cure)
        val stoppedItems = items.stopActiveItemsByCureNo(cure, actor)
        val cancelledTasks = tasks.cancelPendingByCareItemIds(itemIds, actor) +
            tasks.cancelUnexecutedSheetTasksByCureNo(cure, actor)
        val stoppedPlans = plans.stopActivePlansByCureNo(cure, actor)
        if (cancelledTasks > 0) {
            realtime.taskChangedBroadcast(op = "DISCHARGE_CLOSE")
        }
        return CarePlanClosureResult(cancelledTasks, stoppedItems, stoppedPlans)
    }
}
