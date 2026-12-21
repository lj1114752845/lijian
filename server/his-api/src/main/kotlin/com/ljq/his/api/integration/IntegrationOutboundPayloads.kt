package com.ljq.his.api.integration

import java.time.Instant

/**
 * 床旁执行结果通用出站载荷，用于 MED_ORAL、MED_INJECT、INFUSION、SPECIMEN、
 * CARE_OP、CARE_OP_SCAN 等开放类别的 step action。
 *
 * @param execPlanId 执行计划号。
 * @param orderId 医嘱号。
 * @param actionName 动作名称（护理流程配置中的步骤名）。
 * @param execTimes 执行次数，默认 1。
 * @param executor 执行人。
 * @param occurredAt 执行发生时间。
 * @param remark 备注，可为空。
 * @param details 附加明细，默认空。
 */
data class ExecutionReportData(
	val execPlanId: String,
	val orderId: String,
	val actionName: String,
	val execTimes: Int = 1,
	val executor: Actor,
	val occurredAt: Instant,
	val remark: String? = null,
	val details: Map<String, Any?> = emptyMap(),
) : IntegrationPayload

/**
 * 皮试结果出站载荷，用于 SKIN 开放类别。
 *
 * 除结果外还携带试验时间、读取时间、部位、观察时长、反应、方法与药品名等。
 */
data class SkinTestResultData(
	val execPlanId: String?,
	val orderId: String?,
	val actionName: String,
	val result: String,
	val recordId: String?,
	val recorder: Actor,
	val recordedAt: Instant,
	val testTime: String? = null,
	val readTime: String? = null,
	val site: String? = null,
	val siteName: String? = null,
	val observeMin: String? = null,
	val reaction: String? = null,
	val remark: String? = null,
	val method: String? = null,
	val drugName: String? = null,
) : IntegrationPayload

/**
 * 输血事件出站载荷，用于 BLOOD 开放类别的血袋流程步骤。
 *
 * @param transfusionId 输血记录号。
 * @param bagId 血袋主键，可为空。
 * @param bagNo 血袋号，可为空。
 * @param actionName 动作名称。
 * @param eventAt 事件发生时间。
 * @param operator 操作人。
 * @param otherOperator 双人核对的第二操作人，可为空。
 * @param details 附加明细，默认空。
 */
data class BloodEventReportData(
	val transfusionId: String,
	val bagId: String?,
	val bagNo: String?,
	val actionName: String,
	val eventAt: Instant,
	val operator: Actor,
	val remark: String? = null,
	val requestNo: String? = null,
	val donationCode: String? = null,
	val issueNo: String? = null,
	val outStoreNo: String? = null,
	val otherOperator: Actor? = null,
	val details: Map<String, Any?> = emptyMap(),
) : IntegrationPayload

/** 输血事件业务回执：HIS 接受时间，可为空。 */
data class BloodEventReceipt(
	val acceptedAt: Instant? = null,
) : IntegrationReceipt
