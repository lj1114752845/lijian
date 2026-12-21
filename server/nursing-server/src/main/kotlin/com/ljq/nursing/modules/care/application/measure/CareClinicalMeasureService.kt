package com.ljq.nursing.modules.care.application.measure

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** 临床措施取消：锁住就诊、计划、措施与任务，拒绝并发完成的已有执行记录。 */
@Service
class CareClinicalMeasureService(
    private val items: CarePlanItemJdbcRepository,
    private val tasks: NurseTaskJdbcRepository,
) {
    @Transactional(propagation = Propagation.REQUIRED)
    fun cancelUnexecuted(itemId: String, actor: AuditActor) {
        val id = itemId.trim()
        if (id.isEmpty()) throw BizException.badRequest("措施 id 无效")
        if (items.lockVisitAndPlan(id) == null) throw BizException.badRequest("措施不存在")
        tasks.lockByCareItemId(id)
        if ((tasks.countExecutedByCareItemIds(listOf(id))[id] ?: 0) > 0) {
            throw BizException.conflict("措施已有执行记录，不可取消")
        }
        if (!items.stopItemLocked(id, actor)) {
            throw BizException.conflict("措施状态已变化，请刷新")
        }
        tasks.cancelPendingByCareItemIds(listOf(id), actor)
    }
}
