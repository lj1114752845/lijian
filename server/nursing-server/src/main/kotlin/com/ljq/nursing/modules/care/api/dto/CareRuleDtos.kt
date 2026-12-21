package com.ljq.nursing.modules.care.api.dto

data class CareRuleRowVo(
	val code: String,
	val name: String,
	val sourceType: String,
	val sourceCode: String,
	val enabled: Int,
	val priority: Int,
	val wardScope: String,
	val branchesJson: String,
)

data class CareRulePayload(
	val code: String? = null,
	val name: String,
	val sourceType: String,
	val sourceCode: String,
	val enabled: Int = 1,
	val priority: Int = 100,
	val wardScope: String = "*",
	val branchesJson: String,
)

data class CareRuleStatusPayload(
	val enabled: Int,
)

data class CareTplLookupVo(
	val code: String,
	val name: String,
)

/** 规则执行失败摘要（归档响应 toast；持久化见独立日志 care.rule.fail） */
data class CareRuleRunFailVo(
	val ruleCode: String?,
	val message: String,
)
