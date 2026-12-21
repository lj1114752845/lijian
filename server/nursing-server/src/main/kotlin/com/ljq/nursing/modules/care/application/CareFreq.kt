package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.exception.BizException

/**
 * 护理措施频次（护理计划滚动用；HIS 医嘱频次码另说）。
 *
 * 对齐卫生健康信息数据元值域 **CV06.00.228**（WS/T 364.12）值含义，并保留临床上常用的 **TID**、**QN**
 *（国标表未列，但院内 HIS / 护理系统普遍使用）。
 *
 * - ST：生成一条待办，护士执行一次，不滚动
 * - 国标命名码：QD / BID / QID / HS / QOD / QW / BIW；扩展 TID / QN
 * - 间隔写法：q1h / q2h / q3h / q6h / q8h / q12h / q30m / 纯分钟数（巡视常用）
 *
 * 命名码滚动间隔（一日 N 次按等分近似）：
 * QD/QN/HS = 24h，BID = 12h，TID = 8h，QID = 6h，QOD = 48h，QW = 7d，BIW ≈ 3.5d
 */
object CareFreq {
	const val ONCE = "ST"

	enum class Kind { ONCE, INTERVAL }

	/** 国标值含义（大写）→ 滚动间隔分钟；TID/QN 为临床扩展。 */
	private val NAMED_INTERVAL_MIN: Map<String, Int> = mapOf(
		"QD" to 24 * 60,
		"QN" to 24 * 60,
		"HS" to 24 * 60,
		"BID" to 12 * 60,
		"TID" to 8 * 60,
		"QID" to 6 * 60,
		"QOD" to 48 * 60,
		"QW" to 7 * 24 * 60,
		"BIW" to (7 * 24 * 60) / 2,
	)

	fun kind(freq: String?): Kind {
		val v = freq?.trim()?.lowercase().orEmpty()
		if (v == "st") return Kind.ONCE
		return Kind.INTERVAL
	}

	/** 保存时规范化；空或无法识别拒绝。 */
	fun normalize(freq: String?): String {
		val raw = freq?.trim().orEmpty()
		if (raw.isEmpty()) throw BizException.badRequest("请填写频次")
		return when (kind(raw)) {
			Kind.ONCE -> ONCE
			Kind.INTERVAL -> {
				namedCanonical(raw)?.let { return it }
				if (intervalMinutes(raw) == null) {
					throw BizException.badRequest(
						"频次无法识别。单次填 ST；国标如 QD/BID/TID/QID/HS；间隔如 q2h、q12h、q30m 或分钟数",
					)
				}
				canonicalInterval(raw)
			}
		}
	}

	/** 间隔分钟。单次、无法识别返回 null（不滚动）。 */
	fun intervalMinutes(freq: String?): Int? {
		if (kind(freq) == Kind.ONCE) return null
		val raw = freq?.trim().orEmpty()
		if (raw.isEmpty()) return null
		namedCanonical(raw)?.let { return NAMED_INTERVAL_MIN[it] }
		return parseInterval(raw.trim().lowercase())
	}

	private fun namedCanonical(raw: String): String? {
		val key = raw.trim().uppercase()
		return if (NAMED_INTERVAL_MIN.containsKey(key)) key else null
	}

	private fun canonicalInterval(raw: String): String {
		val v = raw.trim().lowercase()
		Regex("^q([0-9]+)h$").matchEntire(v)?.let { return "q${it.groupValues[1]}h" }
		Regex("^q([0-9]+)m$").matchEntire(v)?.let { return "q${it.groupValues[1]}m" }
		v.toIntOrNull()?.takeIf { it >= 1 }?.let { return it.toString() }
		return v
	}

	private fun parseInterval(v: String): Int? {
		Regex("^q([0-9]+)m$").matchEntire(v)?.let { m ->
			return m.groupValues[1].toIntOrNull()?.takeIf { it >= 1 }
		}
		Regex("^q([0-9]+)h$").matchEntire(v)?.let { m ->
			return m.groupValues[1].toIntOrNull()?.takeIf { it >= 1 }?.times(60)
		}
		return v.toIntOrNull()?.takeIf { it >= 1 }
	}
}
