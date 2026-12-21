package com.ljq.his.adapter.neusoftmock

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.CustomActions
import com.ljq.his.api.integration.CustomEventData
import com.ljq.his.api.integration.IntegrationActionDefinition
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.ProcessingReceipt

/**
 * 本 adapter 私有的 CUSTOM 长尾事件动作（厂家事件随 jar 走，启动自注册）。
 *
 * CUSTOM 通道契约见 his-api README / CustomIntentPolicy：
 * code 必须 CUSTOM_ 前缀、仅入站、必填 visitNo；护理业务模型不变，仅规则监听（RULE_ONLY）。
 * 固定契约不可覆盖；重复启动注册保持幂等。
 */
object NeusoftMockCustomActions {
	/** 康复计划通知（NI0002 createRehabNotice）：HIS 报事实，护理规则决策开包/任务。 */
	const val REHAB_NOTICE = CustomActions.REHAB_NOTICE

	fun registerAll() {
		val definition = IntegrationActionDefinition(
			code = REHAB_NOTICE,
			category = IntegrationCategories.CUSTOM,
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			contractVersion = 1,
			payloadType = CustomEventData::class,
			receiptType = ProcessingReceipt::class,
			description = "康复计划通知（厂家 NI0002）：仅护理规则监听，不落业务表",
			requiredFields = setOf("visitNo"),
		)
		val existing = IntegrationRegistry.find(definition.category, definition.code, definition.direction)
		if (existing == null) {
			IntegrationRegistry.register(definition)
		} else {
			require(existing.payloadType == definition.payloadType && existing.direction == definition.direction) {
				"CUSTOM action 注册冲突: ${definition.category}/${definition.code}"
			}
		}
	}
}
