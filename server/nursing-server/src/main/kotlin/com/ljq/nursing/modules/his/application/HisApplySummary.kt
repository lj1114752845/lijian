package com.ljq.nursing.modules.his.application

/** 入站 apply 汇总（主数据 / 就诊等共用）。 */
data class HisApplySummary(
	val created: Int = 0,
	val updated: Int = 0,
	val disabled: Int = 0,
	val skipped: Int = 0,
	/**
	 * 落库成功后交给护理规则引擎的触发（可空）。
	 * 入站本身不打护理衍生标/开模板；由 [com.ljq.nursing.modules.care.application.CareRuleEngine] 消费。
	 */
	val ruleTrigger: HisRuleTrigger? = null,
	/** 一批多就诊时附加触发（与 [ruleTrigger] 一并发布）。 */
	val ruleTriggers: List<HisRuleTrigger> = emptyList(),
) {
	fun allRuleTriggers(): List<HisRuleTrigger> {
		if (ruleTrigger == null && ruleTriggers.isEmpty()) return emptyList()
		val out = ArrayList<HisRuleTrigger>(1 + ruleTriggers.size)
		if (ruleTrigger != null) out += ruleTrigger
		out += ruleTriggers
		return out
	}

	fun withTrigger(trigger: HisRuleTrigger?): HisApplySummary =
		if (trigger == null) this else copy(ruleTrigger = trigger)

	fun withTriggers(triggers: List<HisRuleTrigger>): HisApplySummary =
		if (triggers.isEmpty()) this else copy(ruleTriggers = ruleTriggers + triggers)
}

/**
 * HIS 入站 → 规则引擎上下文。
 * [payload] 供 JSONata when 使用（如 isolationFlag、hasOpenSurgery、dangerKind）。
 */
data class HisRuleTrigger(
	val eventCode: String,
	val patientId: String,
	val visitId: String? = null,
	val cureNo: String,
	val payload: Map<String, Any?> = emptyMap(),
)
