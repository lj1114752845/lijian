package com.ljq.nursing.modules.nursetask.application

/**
 * 任务/计划优先级码（写入 payload.priorityCode；仍属 TEMP/LONG 之外的展示维度，不新增长临码）。
 * 立即/ST 类用于列表角标与置顶。
 */
object PriorityCodes {
	private val URGENT = setOf("ST", "STAT", "IMMEDIATE", "URGENT", "立即")

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
		return v
	}

	fun isUrgent(raw: String?): Boolean {
		val v = raw?.trim().orEmpty()
		if (v.isEmpty()) return false
		return URGENT.any { it.equals(v, ignoreCase = true) }
	}

	fun displayName(raw: String?): String? {
		val v = normalize(raw) ?: return null
		return when {
			isUrgent(v) -> "立即"
			else -> v
		}
	}
}
