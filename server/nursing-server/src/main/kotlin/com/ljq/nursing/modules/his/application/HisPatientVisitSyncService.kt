package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.modules.his.application.visit.HisVisitEventApplier
import com.ljq.nursing.modules.his.application.visit.HisVisitPayloadCodec
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

/**
 * 就诊域入站统一更新入口（HIS 标准事件模型）：
 * 入院 / 更新 / 转科（转入+换床）/ 转科通知 / 出院及各类取消 → lmn_patient + lmn_visit。
 *
 * 事务只挂 Spring 注入的公开入口，内部 Bean 负责编排、写库与副作用，避免自调用丢失事务。
 * 使用 RC 保证锁等待后的护理关闭/高危转归读取最新状态。
 * 本服务不调用 HIS 远程 adapter；ACK-first 出站链路保持独立。
 */
@Service
class HisPatientVisitSyncService(
    private val mapper: ObjectMapper,
    private val applier: HisVisitEventApplier,
) {
    /** 就诊域标准动作；未知动作返回 null 交由其它域处理。 */
    private val visitEventCodes = setOf(
        VisitActions.ADMITTED, VisitActions.INFO_UPDATED, VisitActions.TRANSFER_OUT_NOTIFIED,
        VisitActions.TRANSFERRED, VisitActions.TRANSFER_CANCELLED, VisitActions.BED_CHANGED,
        VisitActions.DISCHARGED, VisitActions.NO_FEE_DISCHARGED, VisitActions.DISCHARGE_CANCELLED,
        VisitActions.ADMISSION_CANCELLED, VisitActions.DANGER_LEVEL_CHANGED,
        VisitActions.NURSE_LEVEL_CHANGED, VisitActions.DIET_CHANGED, VisitActions.DUTY_STAFF_CHANGED,
    )

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun apply(category: String, action: String, businessBody: Any?): HisApplySummary? {
        val node = HisVisitPayloadCodec.toObjectNode(mapper, businessBody) ?: return null
        val code = action.trim().uppercase()
        if (category.trim().uppercase() != IntegrationCategories.VISIT || code !in visitEventCodes) return null
        return applier.apply(code, node)
    }

    /** 已解析就诊事件入口；保留独立事务边界，供 Spring 代理调用。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun applyVisitEvent(eventCode: String, body: JsonNode): HisApplySummary = applier.apply(eventCode, body)
}
