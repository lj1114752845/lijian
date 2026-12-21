package com.ljq.his.api.integration

import com.ljq.his.api.Direction
import kotlin.reflect.KClass

/**
 * 固定出站动作与床旁/输血开放 action 类别契约。
 *
 * 包含一个固定动作 ORDER / REVIEW_SUBMITTED，以及 BLOOD、MED_ORAL、MED_INJECT、
 * INFUSION、SKIN、SPECIMEN、CARE_OP、CARE_OP_SCAN 八个开放出站类别。
 * 所有定义均为 ACK_FIRST 策略。
 *
 * @return 生产可用出站契约列表，由 IntegrationActionDefaults 在初始化时注册。
 */
fun integrationOutboundDefinitions(): List<IntegrationActionDefinition<*, *>> = listOf(
	out(OrderActions.REVIEW_SUBMITTED, IntegrationCategories.ORDER, OrderReviewSubmitData::class, OrderReviewReceipt::class),
	openCategory(IntegrationCategories.BLOOD, BloodEventReportData::class, BloodEventReceipt::class),
	openCategory(IntegrationCategories.MED_ORAL, ExecutionReportData::class, ExecutionReceipt::class),
	openCategory(IntegrationCategories.MED_INJECT, ExecutionReportData::class, ExecutionReceipt::class),
	openCategory(IntegrationCategories.INFUSION, ExecutionReportData::class, ExecutionReceipt::class),
	openCategory(IntegrationCategories.SKIN, SkinTestResultData::class, ExecutionReceipt::class),
	openCategory(IntegrationCategories.SPECIMEN, ExecutionReportData::class, ExecutionReceipt::class),
	openCategory(IntegrationCategories.CARE_OP, ExecutionReportData::class, ExecutionReceipt::class),
	openCategory(IntegrationCategories.CARE_OP_SCAN, ExecutionReportData::class, ExecutionReceipt::class),
)

/**
 * 构造一个固定出站动作定义：direction = OUT、messageKind = EVENT、contractVersion = 1、
 * deliveryPolicy = ACK_FIRST。
 *
 * @param code 固定动作码。
 * @param category 业务类别。
 * @param payloadType 出站载荷类型。
 * @param receiptType 业务回执类型。
 */
private fun <P : IntegrationPayload, R : IntegrationReceipt> out(
	code: String,
	category: String,
	payloadType: KClass<P>,
	receiptType: KClass<R>,
): IntegrationActionDefinition<P, R> = IntegrationActionDefinition(
	category = category,
	code = code,
	direction = Direction.OUT,
	messageKind = MessageKind.EVENT,
	contractVersion = 1,
	payloadType = payloadType,
	receiptType = receiptType,
	deliveryPolicy = DeliveryPolicy.ACK_FIRST,
	description = code,
)

/**
 * 构造开放出站类别定义：code = *、openAction = true、deliveryPolicy = ACK_FIRST。
 *
 * 医院自定义步骤由流程配置提供 action 字符串，Registry 命中后回填实际 code，
 * 不为医院流程新增封闭枚举。
 *
 * @param category 开放出站类别。
 * @param payloadType 出站载荷类型。
 * @param receiptType 业务回执类型。
 */
private fun <P : IntegrationPayload, R : IntegrationReceipt> openCategory(
	category: String,
	payloadType: KClass<P>,
	receiptType: KClass<R>,
): IntegrationActionDefinition<P, R> = IntegrationActionDefinition(
	category = category,
	code = "*",
	direction = Direction.OUT,
	messageKind = MessageKind.EVENT,
	contractVersion = 1,
	payloadType = payloadType,
	receiptType = receiptType,
	deliveryPolicy = DeliveryPolicy.ACK_FIRST,
	description = "$category 开放步骤动作",
	openAction = true,
)
