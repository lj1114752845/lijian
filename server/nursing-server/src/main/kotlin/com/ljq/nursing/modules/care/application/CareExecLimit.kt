package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.exception.BizException

/** 仅间隔措施按本就诊累计生成任务数限流；ST 不使用次数上限。 */
object CareExecLimit {
	/** null/-1=不限；N≥1=上限；其它值在配置边界拒绝。 */
	fun effective(freq: String?, raw: Int?): Int? {
		if (CareFreq.kind(freq) == CareFreq.Kind.ONCE) return null
		if (raw == null || raw == -1) return null
		if (raw < 1) throw BizException.badRequest("执行次数须为 -1 或大于等于 1")
		return raw
	}

	fun effective(item: CareTplItemDef): Int? = effective(item.freq, item.execLimit)

	fun reached(freq: String?, raw: Int?, generatedCount: Int): Boolean {
		val limit = effective(freq, raw) ?: return false
		return generatedCount >= limit
	}

	fun reached(item: CareTplItemDef, generatedCount: Int): Boolean = reached(item.freq, item.execLimit, generatedCount)
}
